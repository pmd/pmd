/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.apex.rule.security;

import static net.sourceforge.pmd.properties.PropertyFactory.intProperty;
import static net.sourceforge.pmd.properties.PropertyFactory.stringProperty;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;

import net.sourceforge.pmd.lang.apex.ast.ASTArrayLoadExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTBlockStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTDmlDeleteStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTDmlInsertStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTDmlMergeStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTDmlUndeleteStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTDmlUpdateStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTDmlUpsertStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTField;
import net.sourceforge.pmd.lang.apex.ast.ASTFieldDeclaration;
import net.sourceforge.pmd.lang.apex.ast.ASTFieldDeclarationStatements;
import net.sourceforge.pmd.lang.apex.ast.ASTForEachStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTIfElseBlockStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTMethod;
import net.sourceforge.pmd.lang.apex.ast.ASTMethodCallExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTNewKeyValueObjectExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTNewListInitExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTNewListLiteralExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTNewObjectExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTParameter;
import net.sourceforge.pmd.lang.apex.ast.ASTProperty;
import net.sourceforge.pmd.lang.apex.ast.ASTReferenceExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTReturnStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTSoqlExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTUserClass;
import net.sourceforge.pmd.lang.apex.ast.ASTVariableDeclaration;
import net.sourceforge.pmd.lang.apex.ast.ASTVariableExpression;
import net.sourceforge.pmd.lang.apex.ast.AbstractDmlStatement;
import net.sourceforge.pmd.lang.apex.ast.ApexNode;
import net.sourceforge.pmd.lang.apex.rule.AbstractApexRule;
import net.sourceforge.pmd.lang.apex.rule.internal.Helper;
import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.reporting.RuleContext;

import com.google.common.base.Objects;
import com.google.common.collect.Multimaps;
import com.google.common.collect.SetMultimap;

/**
 * Finding missed CRUD checks for SOQL and DML operations.
 *
 * @author sergey.gorbaty
 *
 */
public class ApexCRUDViolationRule extends AbstractApexRule {
    private static final Pattern SELECT_FROM_PATTERN = Pattern.compile("[\\S|\\s]+?FROM[\\s]+?(\\w+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern EXTRACT_SIMPLE_TYPE_PATTERN = Pattern.compile("^(?:list<)?list<(\\S+?)>>?$",
            Pattern.CASE_INSENSITIVE);

    private static final String IS_CREATEABLE = "isCreateable";
    private static final String IS_DELETABLE = "isDeletable";
    private static final String IS_UNDELETABLE = "isUndeletable";
    private static final String IS_UPDATEABLE = "isUpdateable";
    private static final String IS_MERGEABLE = "isMergeable";
    private static final String IS_ACCESSIBLE = "isAccessible";
    private static final String ANY = "ANY";
    private static final String S_OBJECT_TYPE = "sObjectType";
    private static final String GET_DESCRIBE = "getDescribe";
    private static final String GET_S_OBJECT_TYPE = "getSObjectType";

    private static final String ACCESS_LEVEL = "AccessLevel";

    // ESAPI.accessController().isAuthorizedToView(Lead.sObject, fields)
    private static final String[] ESAPI_ISAUTHORIZED_TO_VIEW = new String[] { "ESAPI", "accessController",
        "isAuthorizedToView", };
    private static final String[] ESAPI_ISAUTHORIZED_TO_CREATE = new String[] { "ESAPI", "accessController",
        "isAuthorizedToCreate", };
    private static final String[] ESAPI_ISAUTHORIZED_TO_UPDATE = new String[] { "ESAPI", "accessController",
        "isAuthorizedToUpdate", };
    private static final String[] ESAPI_ISAUTHORIZED_TO_DELETE = new String[] { "ESAPI", "accessController",
        "isAuthorizedToDelete", };
    // ESAPI doesn't provide support for undelete or merge

    private static final String[] RESERVED_KEYS_FLS = new String[] { "Schema", S_OBJECT_TYPE, };

    private static final Pattern WITH_SECURITY_ENFORCED = Pattern.compile("(?is).*[^']\\s*WITH\\s+SECURITY_ENFORCED\\s*[^']*");

    //Added For USER MODE
    private static final Pattern WITH_USER_MODE = Pattern.compile("(?is).*[^']\\s*WITH\\s+USER_MODE\\s*[^']*");
    //Added For SYSTEM MODE
    private static final Pattern WITH_SYSTEM_MODE = Pattern.compile("(?is).*[^']\\s*WITH\\s+SYSTEM_MODE\\s*[^']*");

    // <operation>AuthMethodPattern config properties; these are string properties instead of regex properties to help
    // ensure that the compiled patterns are case-insensitive vs. requiring the pattern author to use "(?i)"
    private static final PropertyDescriptor<String> CREATE_AUTH_METHOD_PATTERN_DESCRIPTOR = authMethodPatternProperty("create");
    private static final PropertyDescriptor<String> READ_AUTH_METHOD_PATTERN_DESCRIPTOR = authMethodPatternProperty("read");
    private static final PropertyDescriptor<String> UPDATE_AUTH_METHOD_PATTERN_DESCRIPTOR = authMethodPatternProperty("update");
    private static final PropertyDescriptor<String> DELETE_AUTH_METHOD_PATTERN_DESCRIPTOR = authMethodPatternProperty("delete");
    private static final PropertyDescriptor<String> UNDELETE_AUTH_METHOD_PATTERN_DESCRIPTOR = authMethodPatternProperty("undelete");
    private static final PropertyDescriptor<String> MERGE_AUTH_METHOD_PATTERN_DESCRIPTOR = authMethodPatternProperty("merge");

    // <operation>AuthMethodTypeParamIndex config properties
    private static final PropertyDescriptor<Integer> CREATE_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR = authMethodTypeParamIndexProperty("create");
    private static final PropertyDescriptor<Integer> READ_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR = authMethodTypeParamIndexProperty("read");
    private static final PropertyDescriptor<Integer> UPDATE_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR = authMethodTypeParamIndexProperty("update");
    private static final PropertyDescriptor<Integer> DELETE_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR = authMethodTypeParamIndexProperty("delete");
    private static final PropertyDescriptor<Integer> UNDELETE_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR = authMethodTypeParamIndexProperty("undelete");
    private static final PropertyDescriptor<Integer> MERGE_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR = authMethodTypeParamIndexProperty("merge");

    // Auth method config property correlation information
    private static final Map<PropertyDescriptor<String>, PropertyDescriptor<Integer>> AUTH_METHOD_TO_TYPE_PARAM_INDEX_MAP = new HashMap<PropertyDescriptor<String>, PropertyDescriptor<Integer>>() {
        {
            put(CREATE_AUTH_METHOD_PATTERN_DESCRIPTOR, CREATE_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR);
            put(READ_AUTH_METHOD_PATTERN_DESCRIPTOR, READ_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR);
            put(UPDATE_AUTH_METHOD_PATTERN_DESCRIPTOR, UPDATE_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR);
            put(DELETE_AUTH_METHOD_PATTERN_DESCRIPTOR, DELETE_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR);
            put(UNDELETE_AUTH_METHOD_PATTERN_DESCRIPTOR, UNDELETE_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR);
            put(MERGE_AUTH_METHOD_PATTERN_DESCRIPTOR, MERGE_AUTH_METHOD_TYPE_PARAM_INDEX_DESCRIPTOR);
        }
    };
    private static final Map<PropertyDescriptor<String>, String> AUTH_METHOD_TO_DML_OPERATION_MAP = new HashMap<PropertyDescriptor<String>, String>() {
        {
            put(CREATE_AUTH_METHOD_PATTERN_DESCRIPTOR, IS_CREATEABLE);
            put(READ_AUTH_METHOD_PATTERN_DESCRIPTOR, IS_ACCESSIBLE);
            put(UPDATE_AUTH_METHOD_PATTERN_DESCRIPTOR, IS_UPDATEABLE);
            put(DELETE_AUTH_METHOD_PATTERN_DESCRIPTOR, IS_DELETABLE);
            put(UNDELETE_AUTH_METHOD_PATTERN_DESCRIPTOR, IS_UNDELETABLE);
            put(MERGE_AUTH_METHOD_PATTERN_DESCRIPTOR, IS_MERGEABLE);
        }
    };

    // Compiled pattern cache for configured method name patterns
    private final Map<String, Pattern> compiledAuthMethodPatternCache = new HashMap<>();

    private Map<String, String> varToTypeMapping;
    private SetMultimap<String, String> typeToDMLOperationMapping;
    private Map<String, String> checkedTypeToDMLOperationViaESAPI;
    private SetMultimap<String, String> checkedTypeToDMLOperationsViaAuthPattern;
    private Map<String, ASTMethod> classMethods;

    public ApexCRUDViolationRule() {
        // Register auth method config properties
        for (Map.Entry<PropertyDescriptor<String>, PropertyDescriptor<Integer>> entry : AUTH_METHOD_TO_TYPE_PARAM_INDEX_MAP.entrySet()) {
            PropertyDescriptor<String> authMethodPatternDescriptor = entry.getKey();
            PropertyDescriptor<Integer> authMethodTypeParamIndexDescriptor = entry.getValue();
            definePropertyDescriptor(authMethodPatternDescriptor);
            definePropertyDescriptor(authMethodTypeParamIndexDescriptor);
        }
    }

    @Override
    public void start(RuleContext ctx) {
        // At the start of each rule execution, these member variables need to be fresh. So they're initialized in the
        // .start() method instead of the constructor, since .start() is called before every execution.
        varToTypeMapping = new HashMap<>();
        // Apex is case-insensitive, so type names are compared ignoring case
        typeToDMLOperationMapping = caseInsensitiveSetMultimap();
        checkedTypeToDMLOperationViaESAPI = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        checkedTypeToDMLOperationsViaAuthPattern = caseInsensitiveSetMultimap();
        classMethods = new WeakHashMap<>();
        super.start(ctx);
    }

    private static SetMultimap<String, String> caseInsensitiveSetMultimap() {
        return Multimaps.newSetMultimap(new TreeMap<>(String.CASE_INSENSITIVE_ORDER), HashSet::new);
    }

    @Override
    public Object visit(ASTUserClass node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (Helper.isTestMethodOrClass(node) || Helper.isSystemLevelClass(node)) {
            return null; // stops all the rules
        }

        for (ASTMethod n : node.descendants(ASTMethod.class)) {
            StringBuilder sb = new StringBuilder().append(n.getDefiningType()).append(":")
                    .append(n.getCanonicalName()).append(":")
                    .append(n.getArity());
            classMethods.put(sb.toString(), n);
        }

        return super.visit(node, ctx);
    }

    @Override
    public Object visit(ASTMethodCallExpression node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (Helper.isAnyDatabaseMethodCall(node)) {

            if (hasAccessLevelArgument(node)) {
                return null;
            }

            switch (node.getMethodName().toLowerCase(Locale.ROOT)) {
            case "insert":
            case "insertasync":
            case "insertimmediate":
                checkForCRUD(node, ctx, IS_CREATEABLE);
                break;
            case "update":
            case "updateasync":
            case "updateimmediate":
                checkForCRUD(node, ctx, IS_UPDATEABLE);
                break;
            case "delete":
            case "deleteasync":
            case "deleteimmediate":
                checkForCRUD(node, ctx, IS_DELETABLE);
                break;
            case "undelete":
                checkForCRUD(node, ctx, IS_UNDELETABLE);
                break;
            case "upsert":
                checkForCRUD(node, ctx, IS_CREATEABLE);
                checkForCRUD(node, ctx, IS_UPDATEABLE);
                break;
            case "merge":
                checkForCRUD(node, ctx, IS_MERGEABLE);
                break;
            default:
                break;
            }

        } else {
            collectCRUDMethodLevelChecks(node);
        }

        return null;
    }

    /**
     * Checks whether any parameter is of type "AccessLevel". It doesn't check
     * whether it is "USER_MODE" or "SYSTEM_MODE", because this rule doesn't
     * report a violation for neither.
     *
     * @param node the Database DML method call
     */
    private boolean hasAccessLevelArgument(ASTMethodCallExpression node) {
        for (int i = 0; i < node.getNumChildren(); i++) {
            ApexNode<?> argument = node.getChild(i);
            if (argument instanceof ASTVariableExpression
                    && argument.firstChild(ASTReferenceExpression.class) != null) {
                ASTReferenceExpression ref = argument.firstChild(ASTReferenceExpression.class);
                List<String> names = ref.getNames();
                if (names.size() == 1 && ACCESS_LEVEL.equalsIgnoreCase(names.get(0))) {
                    return true;
                } else if (names.size() == 2 && "System".equalsIgnoreCase(names.get(0)) && ACCESS_LEVEL.equalsIgnoreCase(names.get(1))) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasRunAsMode(AbstractDmlStatement node) {
        return node.getAccessMode() != AbstractDmlStatement.AccessMode.IMPLICIT;
    }

    @Override
    public Object visit(ASTDmlInsertStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (hasRunAsMode(node)) {
            return null;
        }

        checkForCRUD(node, ctx, IS_CREATEABLE);
        return null;
    }

    @Override
    public Object visit(ASTDmlDeleteStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (hasRunAsMode(node)) {
            return null;
        }

        checkForCRUD(node, ctx, IS_DELETABLE);
        return null;
    }

    @Override
    public Object visit(ASTDmlUndeleteStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (hasRunAsMode(node)) {
            return null;
        }

        checkForCRUD(node, ctx, IS_UNDELETABLE);
        return null;
    }

    @Override
    public Object visit(ASTDmlUpdateStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (hasRunAsMode(node)) {
            return null;
        }

        checkForCRUD(node, ctx, IS_UPDATEABLE);
        return null;
    }

    @Override
    public Object visit(ASTDmlUpsertStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (hasRunAsMode(node)) {
            return null;
        }

        checkForCRUD(node, ctx, IS_CREATEABLE);
        checkForCRUD(node, ctx, IS_UPDATEABLE);
        return null;
    }

    @Override
    public Object visit(ASTDmlMergeStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (hasRunAsMode(node)) {
            return null;
        }

        checkForCRUD(node, ctx, IS_MERGEABLE);
        return null;
    }

    @Override
    public Object visit(final ASTAssignmentExpression node, Object data) {
        RuleContext ctx = (RuleContext) data;

        final ASTSoqlExpression soql = node.descendants(ASTSoqlExpression.class).first();
        if (soql != null) {
            checkForAccessibility(soql, ctx);
        }

        return null;
    }

    @Override
    public Object visit(final ASTVariableDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;

        String type = node.getType();
        addVariableToMapping(Helper.getFQVariableName(node), type);

        final ASTSoqlExpression soql = node.descendants(ASTSoqlExpression.class).first();
        if (soql != null) {
            checkForAccessibility(soql, ctx);
        }

        return null;

    }

    @Override
    public Object visit(ASTParameter node, Object data) {
        String type = node.getType();
        addVariableToMapping(Helper.getFQVariableName(node), type);
        return null;
    }

    @Override
    public Object visit(final ASTFieldDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;

        ASTFieldDeclarationStatements field = node.ancestors(ASTFieldDeclarationStatements.class).first();
        if (field != null) {
            String namesString = field.getTypeName();
            addVariableToMapping(Helper.getFQVariableName(node), namesString);
        }
        final ASTSoqlExpression soql = node.descendants(ASTSoqlExpression.class).first();
        if (soql != null) {
            checkForAccessibility(soql, ctx);
        }

        return null;
    }

    @Override
    public Object visit(final ASTReturnStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        final ASTSoqlExpression soql = node.descendants(ASTSoqlExpression.class).first();
        if (soql != null) {
            checkForAccessibility(soql, ctx);
        }

        return null;
    }

    @Override
    public Object visit(final ASTForEachStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        final ASTSoqlExpression soql = node.firstChild(ASTSoqlExpression.class);
        if (soql != null) {
            checkForAccessibility(soql, ctx);
        }

        return super.visit(node, ctx);
    }

    private void addVariableToMapping(final String variableName, final String type) {
        varToTypeMapping.put(variableName, getSimpleType(type));
    }

    /**
     * Extracts the type arguments from a type, e.g. given {@code List<String>} or {@code String[]}
     * it will return {@code String}.
     *
     * <p>Note: Maps are not supported
     */
    private String getSimpleType(final String type) {
        String typeToUse = type;
        while (typeToUse.endsWith("[]")) {
            typeToUse = typeToUse.substring(0, typeToUse.length() - 2);
        }

        Matcher matcher = EXTRACT_SIMPLE_TYPE_PATTERN.matcher(typeToUse);

        if (matcher.find()) {
            typeToUse = matcher.group(1);
        }
        return typeToUse;
    }

    @Override
    public Object visit(final ASTProperty node, Object data) {
        ASTField field = node.firstChild(ASTField.class);
        if (field != null) {
            String fieldType = field.getType();
            addVariableToMapping(Helper.getFQVariableName(field), fieldType);
        }

        return null;

    }

    private void collectCRUDMethodLevelChecks(final ASTMethodCallExpression node) {
        final String method = node.getMethodName();
        final ASTReferenceExpression ref = node.firstChild(ASTReferenceExpression.class);
        if (ref == null) {
            return;
        }

        List<String> a = ref.getNames();
        if (!a.isEmpty()) {
            extractObjectAndFields(a, method, node.getDefiningType());
        } else {
            // see if ESAPI
            if (Helper.isMethodCallChain(node, ESAPI_ISAUTHORIZED_TO_VIEW)) {
                extractObjectTypeFromESAPI(node, IS_ACCESSIBLE);
            }

            if (Helper.isMethodCallChain(node, ESAPI_ISAUTHORIZED_TO_CREATE)) {
                extractObjectTypeFromESAPI(node, IS_CREATEABLE);
            }

            if (Helper.isMethodCallChain(node, ESAPI_ISAUTHORIZED_TO_UPDATE)) {
                extractObjectTypeFromESAPI(node, IS_UPDATEABLE);
            }

            if (Helper.isMethodCallChain(node, ESAPI_ISAUTHORIZED_TO_DELETE)) {
                extractObjectTypeFromESAPI(node, IS_DELETABLE);
            }

            // ESAPI doesn't provide support for undelete or merge

            // see if getDescribe()
            final ASTMethodCallExpression nestedMethodCall = ref
                    .firstChild(ASTMethodCallExpression.class);
            if (nestedMethodCall != null) {
                if (isLastMethodName(nestedMethodCall, S_OBJECT_TYPE, GET_DESCRIBE)) {
                    String resolvedType = getType(nestedMethodCall);
                    if (!typeToDMLOperationMapping.get(resolvedType).contains(method)) {
                        typeToDMLOperationMapping.put(resolvedType, method);
                    }
                } else if (GET_DESCRIBE.equalsIgnoreCase(nestedMethodCall.getMethodName())) {
                    // CustomObject__c.getSObjectType().getDescribe().isXxx() pattern
                    // getDescribe()'s reference has no names (the receiver is
                    // also a method call), and getSObjectType() is a child of
                    // that reference, not of getDescribe() directly
                    ASTReferenceExpression refOfGetDescribe = nestedMethodCall
                            .firstChild(ASTReferenceExpression.class);
                    if (refOfGetDescribe != null) {
                        ASTMethodCallExpression getSObjectTypeCall = refOfGetDescribe
                                .firstChild(ASTMethodCallExpression.class);
                        if (getSObjectTypeCall != null
                                && GET_S_OBJECT_TYPE.equalsIgnoreCase(getSObjectTypeCall.getMethodName())) {
                            ASTReferenceExpression objectRef = getSObjectTypeCall
                                    .firstChild(ASTReferenceExpression.class);
                            if (objectRef != null && !objectRef.getNames().isEmpty()) {
                                String objectType = objectRef.getNames().get(0);
                                String resolvedType = new StringBuilder()
                                        .append(getSObjectTypeCall.getDefiningType())
                                        .append(":").append(objectType).toString();
                                if (!typeToDMLOperationMapping.get(resolvedType).contains(method)) {
                                    typeToDMLOperationMapping.put(resolvedType, method);
                                }
                            }
                        }
                    }
                }
            }
        }

        // Check any configured authorization class library patterns
        for (PropertyDescriptor<String> authMethodPatternDescriptor : AUTH_METHOD_TO_TYPE_PARAM_INDEX_MAP.keySet()) {
            extractObjectTypeFromConfiguredMethodPatternInvocation(node, authMethodPatternDescriptor);
        }
    }

    private boolean isLastMethodName(final ASTMethodCallExpression methodNode, final String className,
            final String methodName) {
        final ASTReferenceExpression reference = methodNode.firstChild(ASTReferenceExpression.class);
        if (reference != null && !reference.getNames().isEmpty()) {
            if (reference.getNames().get(reference.getNames().size() - 1)
                    .equalsIgnoreCase(className) && Helper.isMethodName(methodNode, methodName)) {
                return true;
            }
        }

        return false;
    }

    private boolean isWithSecurityEnforced(final ApexNode<?> node) {
        return node instanceof ASTSoqlExpression
                && WITH_SECURITY_ENFORCED.matcher(((ASTSoqlExpression) node).getQuery()).matches();
    }

    //For USER_MODE
    private boolean isWithUserMode(final ApexNode<?> node) {
        return node instanceof ASTSoqlExpression
            && WITH_USER_MODE.matcher(((ASTSoqlExpression) node).getQuery()).matches();
    }

    //For System Mode
    private boolean isWithSystemMode(final ApexNode<?> node) {
        return node instanceof ASTSoqlExpression
            && WITH_SYSTEM_MODE.matcher(((ASTSoqlExpression) node).getQuery()).matches();
    }

    private String getType(final ASTMethodCallExpression methodNode) {
        final ASTReferenceExpression reference = methodNode.firstChild(ASTReferenceExpression.class);
        if (!reference.getNames().isEmpty()) {
            return new StringBuilder().append(reference.getDefiningType()).append(":")
                    .append(reference.getNames().get(0)).toString();
        }
        return "";
    }

    private void extractObjectAndFields(final List<String> listIdentifiers, final String method,
            final String definingType) {

        int flsIndex = lastIndexOfReservedKeysFLS(listIdentifiers);
        if (flsIndex != -1 && flsIndex + RESERVED_KEYS_FLS.length < listIdentifiers.size()) {
            String objectTypeName = listIdentifiers.get(flsIndex + RESERVED_KEYS_FLS.length);
            if (!typeToDMLOperationMapping.get(definingType + ":" + objectTypeName).contains(method)) {
                typeToDMLOperationMapping.put(definingType + ":" + objectTypeName, method);
            }
        }
    }

    /**
     * Finds the last occurrence of "Schema.sObjectType" in the identifiers, ignoring case.
     */
    private static int lastIndexOfReservedKeysFLS(final List<String> identifiers) {
        for (int i = identifiers.size() - RESERVED_KEYS_FLS.length; i >= 0; i--) {
            boolean matches = true;
            for (int j = 0; j < RESERVED_KEYS_FLS.length; j++) {
                if (!RESERVED_KEYS_FLS[j].equalsIgnoreCase(identifiers.get(i + j))) {
                    matches = false;
                    break;
                }
            }
            if (matches) {
                return i;
            }
        }
        return -1;
    }

    private void checkForCRUD(final ApexNode<?> node, final RuleContext ctx, final String crudMethod) {
        final Set<ASTMethodCallExpression> prevCalls = getPreviousMethodCalls(node);
        for (ASTMethodCallExpression prevCall : prevCalls) {
            collectCRUDMethodLevelChecks(prevCall);
        }

        final ASTMethod wrappingMethod = node.ancestors(ASTMethod.class).first();
        final ASTUserClass wrappingClass = node.ancestors(ASTUserClass.class).first();

        if (wrappingClass != null && Helper.isTestMethodOrClass(wrappingClass)
                || wrappingMethod != null && Helper.isTestMethodOrClass(wrappingMethod)) {
            return;
        }

        checkInlineObject(node, ctx, crudMethod);
        checkInlineNonArgsObject(node, ctx, crudMethod);

        final ASTVariableExpression variable = getDmlTargetVariable(node);
        if (variable != null) {
            final String type = varToTypeMapping.get(Helper.getFQVariableName(variable));
            if (type != null) {
                StringBuilder typeCheck = new StringBuilder().append(node.getDefiningType())
                        .append(":").append(type);

                validateCRUDCheckPresent(node, ctx, crudMethod, typeCheck.toString());
            }
        }

        final ASTNewListLiteralExpression inlineListLiteral = node.firstChild(ASTNewListLiteralExpression.class);
        if (inlineListLiteral != null) {
            checkInlineObject(inlineListLiteral, ctx, crudMethod);
            checkInlineNonArgsObject(inlineListLiteral, ctx, crudMethod);
        }

        final ASTNewListInitExpression inlineListInit = node.firstChild(ASTNewListInitExpression.class);
        if (inlineListInit != null) {
            checkInlineObject(inlineListInit, ctx, crudMethod);
            checkInlineNonArgsObject(inlineListInit, ctx, crudMethod);
        }
    }

    /**
     * Returns the variable that is the target of the DML operation: {@code accounts} in
     * {@code update accounts;} and also in {@code update accounts[0];} (list element accessed by index).
     */
    private ASTVariableExpression getDmlTargetVariable(final ApexNode<?> node) {
        final ASTVariableExpression variable = node.firstChild(ASTVariableExpression.class);
        if (variable != null) {
            return variable;
        }
        final ASTArrayLoadExpression arrayLoad = node.firstChild(ASTArrayLoadExpression.class);
        if (arrayLoad != null) {
            return arrayLoad.firstChild(ASTVariableExpression.class);
        }
        return null;
    }

    private void checkInlineObject(final ApexNode<?> node, final RuleContext ctx, final String crudMethod) {

        final ASTNewKeyValueObjectExpression newObj = node.firstChild(ASTNewKeyValueObjectExpression.class);
        if (newObj != null) {
            final String type = Helper.getFQVariableName(newObj);
            validateCRUDCheckPresent(node, ctx, crudMethod, type);
        }
    }

    private void checkInlineNonArgsObject(final ApexNode<?> node, final RuleContext ctx, final String crudMethod) {

        final ASTNewObjectExpression newEmptyObj = node.firstChild(ASTNewObjectExpression.class);
        if (newEmptyObj != null) {
            final String type = Helper.getFQVariableName(newEmptyObj);
            validateCRUDCheckPresent(node, ctx, crudMethod, type);
        }
    }

    private Set<ASTMethodCallExpression> getPreviousMethodCalls(final ApexNode<?> self) {
        final Set<ASTMethodCallExpression> innerMethodCalls = new HashSet<>();
        final ASTMethod outerMethod = self.ancestors(ASTMethod.class).first();
        if (outerMethod != null) {
            final ASTBlockStatement blockStatement = outerMethod.firstChild(ASTBlockStatement.class);
            recursivelyEvaluateCRUDMethodCalls(self, innerMethodCalls, blockStatement);

            final List<ASTMethod> constructorMethods = findConstructorMethods();
            for (ASTMethod method : constructorMethods) {
                innerMethodCalls.addAll(method.descendants(ASTMethodCallExpression.class).toList());
            }

            // some methods might be within this class
            mapCallToMethodDecl(self, innerMethodCalls, new ArrayList<>(innerMethodCalls));
        }

        return innerMethodCalls;
    }

    private void recursivelyEvaluateCRUDMethodCalls(final ApexNode<?> self,
            final Set<ASTMethodCallExpression> innerMethodCalls, final ASTBlockStatement blockStatement) {
        if (blockStatement != null) {
            int numberOfStatements = blockStatement.getNumChildren();
            for (int i = 0; i < numberOfStatements; i++) {
                Node n = blockStatement.getChild(i);

                if (n instanceof ASTIfElseBlockStatement) {
                    List<ASTBlockStatement> innerBlocks = n.descendants(ASTBlockStatement.class).toList();
                    for (ASTBlockStatement innerBlock : innerBlocks) {
                        recursivelyEvaluateCRUDMethodCalls(self, innerMethodCalls, innerBlock);
                    }
                }

                ApexNode<?> match = n.descendants(self.getClass()).first();
                if (Objects.equal(match, self)) {
                    break;
                }
                ASTMethodCallExpression methodCall = n.descendants(ASTMethodCallExpression.class).first();
                if (methodCall != null) {
                    mapCallToMethodDecl(self, innerMethodCalls, Arrays.asList(methodCall));
                }
            }

        }
    }

    private void mapCallToMethodDecl(final ApexNode<?> self,
            final Set<ASTMethodCallExpression> innerMethodCalls, final List<ASTMethodCallExpression> nodes) {
        for (ASTMethodCallExpression node : nodes) {
            if (Objects.equal(node, self)) {
                break;
            }

            final ASTMethod methodBody = resolveMethodCalls(node);
            if (methodBody != null) {
                innerMethodCalls.addAll(methodBody.descendants(ASTMethodCallExpression.class).toList());
            } else {
                // If we couldn't resolve it locally, add any calls for configured authorization patterns
                if (isAuthMethodInvocation(node)) {
                    innerMethodCalls.add(node);
                }
            }
        }
    }

    private List<ASTMethod> findConstructorMethods() {
        return classMethods.values().stream().filter(m -> m.isConstructor() || m.isStaticInitializer()).collect(Collectors.toList());
    }

    private ASTMethod resolveMethodCalls(final ASTMethodCallExpression node) {
        StringBuilder sb = new StringBuilder().append(node.getDefiningType()).append(":")
                .append(node.getMethodName()).append(":").append(node.getInputParametersSize());
        return classMethods.get(sb.toString());
    }

    private boolean isProperESAPICheckForDML(final String typeToCheck, final String dmlOperation) {
        final boolean hasMapping = typeToCheck != null && checkedTypeToDMLOperationViaESAPI.containsKey(typeToCheck);
        if (hasMapping) {
            if (ANY.equals(dmlOperation)) {
                return true;
            }

            String dmlChecked = checkedTypeToDMLOperationViaESAPI.get(typeToCheck);
            return dmlChecked.equals(dmlOperation);
        }

        return false;
    }

    private void extractObjectTypeFromESAPI(final ASTMethodCallExpression node, final String dmlOperation) {
        final ASTVariableExpression var = node.firstChild(ASTVariableExpression.class);
        if (var != null) {
            final ASTReferenceExpression reference = var.firstChild(ASTReferenceExpression.class);
            if (reference != null) {
                List<String> identifiers = reference.getNames();
                if (identifiers.size() == 1) {
                    StringBuilder sb = new StringBuilder().append(node.getDefiningType())
                            .append(":").append(identifiers.get(0));
                    checkedTypeToDMLOperationViaESAPI.put(sb.toString(), dmlOperation);
                }

            }
        }

    }

    private boolean validateCRUDCheckPresent(final ApexNode<?> node, final RuleContext ctx, final String crudMethod,
            final String typeCheck) {
        boolean missingKey = typeCheck == null || !typeToDMLOperationMapping.containsKey(typeCheck);
        boolean isImproperDMLCheck = !isProperESAPICheckForDML(typeCheck, crudMethod)
                && !isProperAuthPatternBasedCheckForDML(typeCheck, crudMethod);
        boolean noSecurityEnforced = !isWithSecurityEnforced(node);
        boolean noUserMode = !isWithUserMode(node);
        boolean noSystemMode = !isWithSystemMode(node);
        if (missingKey) {
            if (isImproperDMLCheck) {
                if (noSecurityEnforced && noUserMode && noSystemMode) {
                    ctx.addViolation(node);
                    return true;
                }
            }
        } else {
            boolean properChecksHappened = false;

            Set<String> dmlOperationsChecked = typeToDMLOperationMapping.get(typeCheck);
            for (String dmlOp : dmlOperationsChecked) {
                if (dmlOp.equalsIgnoreCase(crudMethod)) {
                    properChecksHappened = true;
                    break;
                }
                if (ANY.equals(crudMethod)) {
                    properChecksHappened = true;
                    break;
                }
            }

            if (!properChecksHappened) {
                ctx.addViolation(node);
                return true;
            }
        }
        return false;
    }

    private void checkForAccessibility(final ASTSoqlExpression node, RuleContext ctx) {
        // TODO: This includes sub-relation queries which are incorrectly flagged because you authorize the type
        //  and not the sub-relation name. Should we (optionally) exclude sub-relations until/unless they can be
        //  resolved to the proper SObject type?
        final Set<String> typesFromSOQL = getTypesFromSOQLQuery(node);

        final Set<ASTMethodCallExpression> prevCalls = getPreviousMethodCalls(node);
        for (ASTMethodCallExpression prevCall : prevCalls) {
            collectCRUDMethodLevelChecks(prevCall);
        }

        String returnType = null;

        final ASTMethod wrappingMethod = node.ancestors(ASTMethod.class).first();
        final ASTUserClass wrappingClass = node.ancestors(ASTUserClass.class).first();

        if (wrappingClass != null && Helper.isTestMethodOrClass(wrappingClass)
            || wrappingMethod != null && Helper.isTestMethodOrClass(wrappingMethod)) {
            return;
        }

        if (wrappingMethod != null) {
            returnType = getReturnType(wrappingMethod);
        }
        boolean violationAdded = false;
        final ASTVariableDeclaration variableDecl = node.ancestors(ASTVariableDeclaration.class).first();
        if (variableDecl != null) {
            String type = variableDecl.getType();
            type = getSimpleType(type);
            StringBuilder typeCheck = new StringBuilder().append(variableDecl.getDefiningType())
                    .append(":").append(type);

            if (typesFromSOQL.isEmpty()) {
                violationAdded = validateCRUDCheckPresent(node, ctx, ANY, typeCheck.toString());
            } else {
                for (String typeFromSOQL : typesFromSOQL) {
                    violationAdded |= validateCRUDCheckPresent(node, ctx, ANY, typeFromSOQL);
                }
            }
        }

        // If the node's already in violation, we don't need to keep checking.
        if (violationAdded) {
            return;
        }

        final ASTAssignmentExpression assignment = node.ancestors(ASTAssignmentExpression.class).first();
        if (assignment != null) {
            final ASTVariableExpression variable = assignment.firstChild(ASTVariableExpression.class);
            if (variable != null) {
                String variableWithClass = Helper.getFQVariableName(variable);
                if (varToTypeMapping.containsKey(variableWithClass)) {
                    String type = varToTypeMapping.get(variableWithClass);
                    if (typesFromSOQL.isEmpty()) {
                        violationAdded = validateCRUDCheckPresent(node, ctx, ANY, type);
                    } else {
                        for (String typeFromSOQL : typesFromSOQL) {
                            violationAdded |= validateCRUDCheckPresent(node, ctx, ANY, typeFromSOQL);
                        }
                    }
                }
            }

        }

        // If the node's already in violation, we don't need to keep checking.
        if (violationAdded) {
            return;
        }

        final ASTReturnStatement returnStatement = node.ancestors(ASTReturnStatement.class).first();
        if (returnStatement != null) {
            if (typesFromSOQL.isEmpty()) {
                violationAdded = validateCRUDCheckPresent(node, ctx, ANY, returnType);
            } else {
                for (String typeFromSOQL : typesFromSOQL) {
                    violationAdded |= validateCRUDCheckPresent(node, ctx, ANY, typeFromSOQL);
                }
            }
        }

        // If the node's already in violation, we don't need to keep checking.
        if (violationAdded) {
            return;
        }

        final ASTForEachStatement forEachStatement = node.ancestors(ASTForEachStatement.class).first();
        if (forEachStatement != null) {
            if (typesFromSOQL.isEmpty()) {

                final ASTVariableDeclaration variableDeclFor = forEachStatement.ancestors(ASTVariableDeclaration.class).first();
                if (variableDeclFor != null) {
                    String type = variableDeclFor.getType();
                    type = getSimpleType(type);
                    StringBuilder typeCheck = new StringBuilder().append(variableDeclFor.getDefiningType())
                            .append(":").append(type);

                    violationAdded = validateCRUDCheckPresent(node, ctx, ANY, typeCheck.toString());
                }

            } else {
                for (String typeFromSOQL : typesFromSOQL) {
                    violationAdded |= validateCRUDCheckPresent(node, ctx, ANY, typeFromSOQL);
                }
            }
        }

        // If the node's already in violation, we don't need to keep checking.
        if (violationAdded) {
            return;
        }

        final ASTFieldDeclarationStatements fieldDeclarationStatements = node.ancestors(ASTFieldDeclarationStatements.class).first();
        if (fieldDeclarationStatements != null) {
            String type = fieldDeclarationStatements.getTypeName();
            type = getSimpleType(type);
            StringBuilder typeCheck = new StringBuilder().append(fieldDeclarationStatements.getDefiningType())
                    .append(":").append(type);

            if (typesFromSOQL.isEmpty()) {
                validateCRUDCheckPresent(node, ctx, ANY, typeCheck.toString());
            } else {
                for (String typeFromSOQL : typesFromSOQL) {
                    validateCRUDCheckPresent(node, ctx, ANY, typeFromSOQL);
                }
            }
        }
    }

    private Set<String> getTypesFromSOQLQuery(final ASTSoqlExpression node) {
        final Set<String> retVal = new HashSet<>();
        final String canonQuery = node.getCanonicalQuery();

        Matcher m = SELECT_FROM_PATTERN.matcher(canonQuery);
        while (m.find()) {
            retVal.add(new StringBuilder().append(node.getDefiningType()).append(":")
                    .append(m.group(1)).toString());
        }
        return retVal;
    }

    private String getReturnType(final ASTMethod method) {
        return new StringBuilder().append(method.getDefiningType()).append(":")
                .append(method.getReturnType()).toString();
    }

    // Configured authorization method pattern support

    private static PropertyDescriptor<String> authMethodPatternProperty(String operation) {
        final String propertyName = operation + "AuthMethodPattern";
        return stringProperty(propertyName)
                .desc("A regular expression for one or more custom " + operation + " authorization method name patterns.")
                .defaultValue("")
                .build();
    }

    private static PropertyDescriptor<Integer> authMethodTypeParamIndexProperty(String operation) {
        final String propertyName = operation + "AuthMethodTypeParamIndex";
        return intProperty(propertyName)
                .desc("The 0-based index of the " + S_OBJECT_TYPE + " parameter for the custom " + operation + " authorization method. Defaults to 0.")
                .defaultValue(0)
                .build();
    }

    private boolean isAuthMethodInvocation(final ASTMethodCallExpression methodNode) {
        for (PropertyDescriptor<String> authMethodPatternDescriptor : AUTH_METHOD_TO_TYPE_PARAM_INDEX_MAP.keySet()) {
            if (isAuthMethodInvocation(methodNode, authMethodPatternDescriptor)) {
                return true;
            }
        }
        return false;
    }

    private void extractObjectTypeFromConfiguredMethodPatternInvocation(final ASTMethodCallExpression methodNode, final PropertyDescriptor<String> authMethodPatternDescriptor) {
        if (isAuthMethodInvocation(methodNode, authMethodPatternDescriptor)) {
            // See which parameter index contains the object type expression and try to find that invocation argument
            final PropertyDescriptor<Integer> authMethodTypeParamIndexDescriptor = AUTH_METHOD_TO_TYPE_PARAM_INDEX_MAP.get(authMethodPatternDescriptor);
            final Integer authMethodTypeParamIndex = authMethodTypeParamIndexDescriptor != null ? getProperty(authMethodTypeParamIndexDescriptor) : 0;
            final int numParameters = methodNode.getInputParametersSize();
            if (numParameters > authMethodTypeParamIndex) {
                final List<ASTVariableExpression> parameters = new ArrayList<>(numParameters);
                for (int parameterIndex = 0, numChildren = methodNode.getNumChildren(); parameterIndex < numChildren; parameterIndex++) {
                    final ApexNode<?> childNode = methodNode.getChild(parameterIndex);
                    if (childNode instanceof ASTVariableExpression) {
                        parameters.add((ASTVariableExpression) childNode);
                    }
                }
                // Make sure that it looks like "sObjectType.<objectTypeName>" as VariableExpression > ReferenceExpression
                final ASTVariableExpression sobjectTypeParameterCandidate = parameters.size() > authMethodTypeParamIndex ? parameters.get(authMethodTypeParamIndex) : null;
                if (sobjectTypeParameterCandidate != null && S_OBJECT_TYPE.equalsIgnoreCase(sobjectTypeParameterCandidate.getImage())) {
                    final ASTReferenceExpression objectTypeCandidate = sobjectTypeParameterCandidate.firstChild(ASTReferenceExpression.class);
                    if (objectTypeCandidate != null) {
                        final String objectType = objectTypeCandidate.getImage();
                        if (StringUtils.isNotBlank(objectType)) {
                            // Create a (relatively) unique key for this that is prefixed by the current invocation's containing type name
                            final StringBuilder checkedTypeBuilder = new StringBuilder().append(methodNode.getDefiningType())
                                    .append(":").append(objectType);
                            final String checkedType = checkedTypeBuilder.toString();

                            // And get the appropriate DML operation based on this method pattern
                            final String dmlOperation = AUTH_METHOD_TO_DML_OPERATION_MAP.get(authMethodPatternDescriptor);
                            if (StringUtils.isNotBlank(dmlOperation)) {
                                checkedTypeToDMLOperationsViaAuthPattern.put(checkedType, dmlOperation);
                            }
                        }
                    }
                }
            }
        }
    }

    private boolean isAuthMethodInvocation(final ASTMethodCallExpression methodNode, final PropertyDescriptor<String> authMethodPatternDescriptor) {
        final String authMethodPattern = getProperty(authMethodPatternDescriptor);
        final Pattern compiledAuthMethodPattern = getCompiledAuthMethodPattern(authMethodPattern);
        if (compiledAuthMethodPattern != null) {
            final String fullMethodName = methodNode.getFullMethodName();
            final Matcher authMethodMatcher = compiledAuthMethodPattern.matcher(fullMethodName);
            if (authMethodMatcher.matches()) {
                return true;
            }
        }
        return false;
    }

    private Pattern getCompiledAuthMethodPattern(final String authMethodPattern) {
        Pattern compiledAuthMethodPattern = null;

        if (StringUtils.isNotBlank(authMethodPattern)) {
            // If we haven't previously tried to to compile this pattern, do so now
            if (!compiledAuthMethodPatternCache.containsKey(authMethodPattern)) {
                try {
                    compiledAuthMethodPattern = Pattern.compile(authMethodPattern, Pattern.CASE_INSENSITIVE);
                    compiledAuthMethodPatternCache.put(authMethodPattern, compiledAuthMethodPattern);
                } catch (IllegalArgumentException e) {
                    // Cache a null value so we don't try to compile this particular pattern again
                    compiledAuthMethodPatternCache.put(authMethodPattern, null);
                    throw e;
                }
            } else {
                // Otherwise use the cached value, either the successfully compiled pattern or null if pattern compilation failed
                compiledAuthMethodPattern = compiledAuthMethodPatternCache.get(authMethodPattern);
            }
        }

        return compiledAuthMethodPattern;
    }

    private boolean isProperAuthPatternBasedCheckForDML(final String typeToCheck, final String dmlOperation) {
        final boolean hasMapping = typeToCheck != null && checkedTypeToDMLOperationsViaAuthPattern.containsKey(typeToCheck);
        if (hasMapping) {
            if (ANY.equals(dmlOperation)) {
                return true;
            }

            final Set<String> dmlOperationsChecked = checkedTypeToDMLOperationsViaAuthPattern.get(typeToCheck);
            return dmlOperationsChecked.contains(dmlOperation);
        }

        return false;
    }
}
