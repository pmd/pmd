/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.apex.rule.security;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.checkerframework.checker.nullness.qual.NonNull;

import net.sourceforge.pmd.lang.apex.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTBinaryExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTFieldDeclaration;
import net.sourceforge.pmd.lang.apex.ast.ASTLiteralExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTMethod;
import net.sourceforge.pmd.lang.apex.ast.ASTMethodCallExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTParameter;
import net.sourceforge.pmd.lang.apex.ast.ASTReferenceExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTStandardCondition;
import net.sourceforge.pmd.lang.apex.ast.ASTUserClass;
import net.sourceforge.pmd.lang.apex.ast.ASTVariableDeclaration;
import net.sourceforge.pmd.lang.apex.ast.ASTVariableExpression;
import net.sourceforge.pmd.lang.apex.ast.ApexNode;
import net.sourceforge.pmd.lang.apex.ast.BinaryOperator;
import net.sourceforge.pmd.lang.apex.rule.AbstractApexRule;
import net.sourceforge.pmd.lang.apex.rule.internal.Helper;
import net.sourceforge.pmd.lang.rule.RuleTargetSelector;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * Detects if variables in Database.query(variable) or Database.countQuery is escaped with
 * String.escapeSingleQuotes
 *
 * @author sergey.gorbaty
 *
 */
public class ApexSOQLInjectionRule extends AbstractApexRule {
    private static final Set<String> SAFE_VARIABLE_TYPES = 
        Collections.unmodifiableSet(Stream.of(
            "double", "long", "decimal", "boolean", "id", "integer",
            "sobjecttype", "schema.sobjecttype", "sobjectfield", "schema.sobjectfield"
        ).collect(Collectors.toSet()));
    
    private static final Set<String> REPLACE_METHODS =
        Collections.unmodifiableSet(Stream.of("replace", "replaceall", "replacefirst").collect(Collectors.toSet()));

    private static final String JOIN = "join";
    private static final String ESCAPE_SINGLE_QUOTES = "escapeSingleQuotes";
    private static final String STRING = "String";
    private static final String DATABASE = "Database";
    private static final String QUERY = "query";
    private static final String COUNT_QUERY = "countQuery";
    private static final Pattern SELECT_PATTERN = Pattern.compile("^select[\\s]+?.*?$", Pattern.CASE_INSENSITIVE);
    private final Set<String> safeVariables = new HashSet<>();
    private final Map<String, Boolean> selectContainingVariables = new HashMap<>();

    @Override
    protected @NonNull RuleTargetSelector buildTargetSelector() {
        return RuleTargetSelector.forTypes(ASTUserClass.class);
    }

    @Override
    public Object visit(ASTUserClass node, Object data) {

        RuleContext ctx = (RuleContext) data;

        if (Helper.isTestMethodOrClass(node) || Helper.isSystemLevelClass(node)) {
            return null; // stops all the rules
        }

        for (ASTMethod m : node.descendants(ASTMethod.class)) {
            findSafeVariablesInSignature(m);
        }

        for (ASTFieldDeclaration a : node.descendants(ASTFieldDeclaration.class)) {
            findSanitizedVariables(a);
            findSelectContainingVariables(a);
        }

        // Process variable declarations and assignments in source order so
        // reassignments (e.g. via String.replace) are visible to later statements
        for (ApexNode<?> a : node.descendants()) {
            if (a instanceof ASTVariableDeclaration || a instanceof ASTAssignmentExpression) {
                findSanitizedVariables(a);
                findSelectContainingVariables(a);
            }
        }

        // Database.query(...) check
        for (ASTMethodCallExpression m : node.descendants(ASTMethodCallExpression.class)) {
            if (!Helper.isTestMethodOrClass(m) && isQueryMethodCall(m)) {
                reportStrings(m, ctx);
                reportVariables(m, ctx);
                reportReplaceCalls(m, ctx);
            }
        }

        safeVariables.clear();
        selectContainingVariables.clear();

        return null;
    }

    private boolean isQueryMethodCall(ASTMethodCallExpression m) {
        return Helper.isMethodName(m, DATABASE, QUERY) || Helper.isMethodName(m, DATABASE, COUNT_QUERY);
    }

    private boolean isSafeVariableType(String typeName) {
        return SAFE_VARIABLE_TYPES.contains(typeName.toLowerCase(Locale.ROOT));
    }

    private void findSafeVariablesInSignature(ASTMethod m) {
        for (ASTParameter p : m.children(ASTParameter.class)) {
            if (isSafeVariableType(p.getType())) {
                safeVariables.add(Helper.getFQVariableName(p));
            }
        }
    }

    private void findSanitizedVariables(ApexNode<?> node) {
        final ASTVariableExpression left = node.firstChild(ASTVariableExpression.class);
        final ASTLiteralExpression literal = node.firstChild(ASTLiteralExpression.class);
        final ASTMethodCallExpression right = node.firstChild(ASTMethodCallExpression.class);

        // look for String a = 'b';
        if (literal != null) {
            if (left != null) {
                if (literal.isInteger() || literal.isBoolean() || literal.isDouble()) {
                    safeVariables.add(Helper.getFQVariableName(left));
                }

                if (literal.isString()) {
                    if (SELECT_PATTERN.matcher(literal.getImage()).matches()) {
                        selectContainingVariables.put(Helper.getFQVariableName(left), Boolean.TRUE);
                    } else {
                        safeVariables.add(Helper.getFQVariableName(left));
                    }
                }
            }
        }

        // look for String a = String.escapeSingleQuotes(foo);
        if (right != null) {
            if (Helper.isMethodName(right, STRING, ESCAPE_SINGLE_QUOTES)) {
                if (left != null) {
                    safeVariables.add(Helper.getFQVariableName(left));
                }
            }
        }

        if (node instanceof ASTVariableDeclaration) {
            if (isSafeVariableType(((ASTVariableDeclaration) node).getType())) {
                safeVariables.add(Helper.getFQVariableName(left));
            }
        }
    }

    private void findSelectContainingVariables(ApexNode<?> node) {
        final ASTVariableExpression left = node.firstChild(ASTVariableExpression.class);
        if (left == null) {
            return;
        }
        final ASTBinaryExpression rightBinary = node.firstChild(ASTBinaryExpression.class);
        if (rightBinary != null) {
            recursivelyCheckForSelect(left, rightBinary);
            return;
        }
        final ASTMethodCallExpression rightCall = node.firstChild(ASTMethodCallExpression.class);
        if (rightCall != null && isStringReplaceCall(rightCall)) {
            checkStringReplace(left, rightCall);
        }
    }

    private void recursivelyCheckForSelect(final ASTVariableExpression var, final ASTBinaryExpression node) {
        final ASTBinaryExpression right = node.firstChild(ASTBinaryExpression.class);
        if (right != null) {
            recursivelyCheckForSelect(var, right);
        }

        final ASTVariableExpression concatenatedVar = node.firstChild(ASTVariableExpression.class);
        boolean isSafeVariable = false;

        if (concatenatedVar != null) {
            if (safeVariables.contains(Helper.getFQVariableName(concatenatedVar))) {
                isSafeVariable = true;
            }
        }

        final ASTMethodCallExpression methodCall = node.firstChild(ASTMethodCallExpression.class);
        if (methodCall != null) {
            if (Helper.isMethodName(methodCall, STRING, ESCAPE_SINGLE_QUOTES)) {
                isSafeVariable = true;
            }
        }

        // if the var is just a concatenation of literals, it's also safe
        if (node.getOp() == BinaryOperator.ADDITION && node.descendants().all(ASTLiteralExpression.class::isInstance)) {
            isSafeVariable = true;
        }

        final String fqVar = Helper.getFQVariableName(var);
        final ASTLiteralExpression literal = node.firstChild(ASTLiteralExpression.class);
        if (literal != null) {
            if (literal.isString()) {
                if (SELECT_PATTERN.matcher(literal.getImage()).matches()) {
                    if (!isSafeVariable) {
                        // select literal + other unsafe vars
                        selectContainingVariables.put(fqVar, Boolean.FALSE);
                        safeVariables.remove(fqVar);
                    } else {
                        safeVariables.add(fqVar);
                        selectContainingVariables.put(fqVar, Boolean.TRUE);
                    }
                }
            }
        } else {
            if (!isSafeVariable) {
                selectContainingVariables.put(fqVar, Boolean.FALSE);
                safeVariables.remove(fqVar);
            }
        }

    }

    private boolean isStringReplaceCall(ASTMethodCallExpression call) {
        return call.getInputParametersSize() == 2
                && call.getNumChildren() == 3
                && call.getChild(0) instanceof ASTReferenceExpression
                && REPLACE_METHODS.contains(call.getMethodName().toLowerCase(Locale.ROOT));
    }

    private ASTMethodCallExpression getChainedReplaceReceiver(ASTMethodCallExpression call) {
        final ASTReferenceExpression ref = (ASTReferenceExpression) call.getChild(0);
        if (ref.getNames().isEmpty() && ref.getNumChildren() == 1
                && ref.getChild(0) instanceof ASTMethodCallExpression) {
            final ASTMethodCallExpression inner = (ASTMethodCallExpression) ref.getChild(0);
            if (isStringReplaceCall(inner)) {
                return inner;
            }
        }
        return null;
    }

    private void checkStringReplace(ASTVariableExpression left, ASTMethodCallExpression replaceCall) {
        boolean allArgsSafe = true;
        ASTMethodCallExpression current = replaceCall;
        ASTMethodCallExpression base;
        do {
            if (!isSafeExpression(current.getChild(2))) {
                allArgsSafe = false;
            }
            base = current;
            current = getChainedReplaceReceiver(current);
        } while (current != null);

        final ASTReferenceExpression ref = (ASTReferenceExpression) base.getChild(0);
        boolean isSelect = false;
        boolean baseSafe = false;
        if (!ref.getNames().isEmpty() && ref.getNumChildren() == 0) {
            final String baseFQ = ref.getDefiningType() + ":" + ref.getName();
            isSelect = selectContainingVariables.containsKey(baseFQ);
            baseSafe = safeVariables.contains(baseFQ) || Boolean.TRUE.equals(selectContainingVariables.get(baseFQ));
        } else if (ref.getNumChildren() == 1 && ref.getChild(0) instanceof ASTLiteralExpression) {
            final ASTLiteralExpression literal = (ASTLiteralExpression) ref.getChild(0);
            isSelect = literal.isString() && SELECT_PATTERN.matcher(literal.getImage()).matches();
            baseSafe = true;
        }

        final String fqLeft = Helper.getFQVariableName(left);
        final boolean safe = allArgsSafe && baseSafe;
        if (isSelect) {
            selectContainingVariables.put(fqLeft, Boolean.valueOf(safe));
            if (!safe) {
                safeVariables.remove(fqLeft);
            }
        } else if (safe) {
            safeVariables.add(fqLeft);
        } else {
            safeVariables.remove(fqLeft);
        }
    }

    private boolean isSafeExpression(ApexNode<?> expr) {
        if (expr instanceof ASTLiteralExpression) {
            return true;
        }
        if (expr instanceof ASTVariableExpression) {
            final String fqName = Helper.getFQVariableName((ASTVariableExpression) expr);
            return safeVariables.contains(fqName) || Boolean.TRUE.equals(selectContainingVariables.get(fqName));
        }
        if (expr instanceof ASTMethodCallExpression) {
            return Helper.isMethodName((ASTMethodCallExpression) expr, STRING, ESCAPE_SINGLE_QUOTES);
        }
        if (expr instanceof ASTBinaryExpression) {
            final ASTBinaryExpression bin = (ASTBinaryExpression) expr;
            return bin.getOp() == BinaryOperator.ADDITION && bin.children().all(this::isSafeExpression);
        }
        return false;
    }

    private void reportStrings(ASTMethodCallExpression m, RuleContext ctx) {
        final Set<ASTVariableExpression> setOfSafeVars = new HashSet<>();
        for (ASTStandardCondition c : m.descendants(ASTStandardCondition.class)) {
            List<ASTVariableExpression> vars = c.descendants(ASTVariableExpression.class).toList();
            setOfSafeVars.addAll(vars);
        }

        for (ASTBinaryExpression b : m.children(ASTBinaryExpression.class)) {
            for (ASTVariableExpression v : b.descendants(ASTVariableExpression.class)) {
                String fqName = Helper.getFQVariableName(v);

                if (selectContainingVariables.containsKey(fqName)) {
                    boolean isLiteral = selectContainingVariables.get(fqName);
                    if (isLiteral) {
                        continue;
                    }
                }

                if (setOfSafeVars.contains(v) || safeVariables.contains(fqName)) {
                    continue;
                }

                final ASTMethodCallExpression parentCall = v.ancestors(ASTMethodCallExpression.class).first();
                boolean isSafeMethod = Helper.isMethodName(parentCall, STRING, ESCAPE_SINGLE_QUOTES)
                        || Helper.isMethodName(parentCall, STRING, JOIN);

                if (!isSafeMethod) {
                    ctx.addViolation(m, v.getImage());
                }
            }
        }
    }

    private void reportVariables(final ASTMethodCallExpression m, RuleContext ctx) {
        final ASTVariableExpression var = m.firstChild(ASTVariableExpression.class);
        if (var != null) {
            String nameFQ = Helper.getFQVariableName(var);
            if (selectContainingVariables.containsKey(nameFQ)) {
                boolean isLiteral = selectContainingVariables.get(nameFQ);
                if (!isLiteral) {
                    ctx.addViolation(m, var.getImage());
                }
            }
        }
    }

    private void reportReplaceCalls(ASTMethodCallExpression m, RuleContext ctx) {
        if (m.getNumChildren() <= 1 || !(m.getChild(1) instanceof ASTMethodCallExpression)) {
            return;
        }
        final ASTMethodCallExpression outer = (ASTMethodCallExpression) m.getChild(1);
        if (!isStringReplaceCall(outer)) {
            return;
        }
        ASTMethodCallExpression current = outer;
        ASTMethodCallExpression base;
        do {
            final ApexNode<?> replacement = current.getChild(2);
            if (!isSafeExpression(replacement)) {
                ctx.addViolation(m, getUnsafeExpressionName(replacement));
                return;
            }
            base = current;
            current = getChainedReplaceReceiver(current);
        } while (current != null);

        final ASTReferenceExpression ref = (ASTReferenceExpression) base.getChild(0);
        if (!ref.getNames().isEmpty() && ref.getNumChildren() == 0) {
            final String baseFQ = ref.getDefiningType() + ":" + ref.getName();
            if (Boolean.FALSE.equals(selectContainingVariables.get(baseFQ))) {
                ctx.addViolation(m, ref.getName());
            }
        }
    }

    private String getUnsafeExpressionName(ApexNode<?> expr) {
        if (expr instanceof ASTVariableExpression) {
            return expr.getImage();
        }
        if (expr instanceof ASTBinaryExpression) {
            for (ApexNode<?> child : expr.children()) {
                if (!isSafeExpression(child)) {
                    return getUnsafeExpressionName(child);
                }
            }
        }
        return expr.getAstInfo().getTextDocument().getText().slice(expr.getTextRegion()).toString();
    }
}
