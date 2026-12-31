/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.errorprone;

import static net.sourceforge.pmd.properties.PropertyFactory.booleanProperty;

import java.io.Externalizable;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.checkerframework.checker.nullness.qual.Nullable;

import net.sourceforge.pmd.lang.java.ast.ASTBodyDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTClassDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTEnumDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTFieldDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTFormalParameter;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTRecordDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTStringLiteral;
import net.sourceforge.pmd.lang.java.ast.ASTType;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTVariableAccess;
import net.sourceforge.pmd.lang.java.ast.ASTVariableDeclarator;
import net.sourceforge.pmd.lang.java.ast.ASTVariableId;
import net.sourceforge.pmd.lang.java.ast.JModifier;
import net.sourceforge.pmd.lang.java.ast.ModifierOwner;
import net.sourceforge.pmd.lang.java.ast.TypeNode;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.symbols.JClassSymbol;
import net.sourceforge.pmd.lang.java.symbols.JExecutableSymbol;
import net.sourceforge.pmd.lang.java.symbols.JTypeDeclSymbol;
import net.sourceforge.pmd.lang.java.types.JClassType;
import net.sourceforge.pmd.lang.java.types.JTypeMirror;
import net.sourceforge.pmd.lang.java.types.JTypeVar;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.reporting.RuleContext;

// Note: This rule has been formerly known as "BeanMembersShouldSerialize".
public class NonSerializableClassRule extends AbstractJavaRulechainRule {

    private static final PropertyDescriptor<Boolean> CHECK_ABSTRACT_TYPES = booleanProperty("checkAbstractTypes")
            .desc("Enable to verify fields with abstract types like abstract classes, interfaces, generic types "
                + "or java.lang.Object. Enabling this might lead to more false positives, since the concrete "
                + "runtime type can actually be serializable.")
            .defaultValue(false)
            .build();

    private static final String SERIAL_PERSISTENT_FIELDS_TYPE = "java.io.ObjectStreamField[]";
    private static final String SERIAL_PERSISTENT_FIELDS_NAME = "serialPersistentFields";

    private Map<ASTTypeDeclaration, Set<String>> cachedPersistentFieldNames;

    public NonSerializableClassRule() {
        super(ASTVariableId.class, ASTClassDeclaration.class, ASTEnumDeclaration.class,
                ASTRecordDeclaration.class);
        definePropertyDescriptor(CHECK_ABSTRACT_TYPES);
    }

    @Override
    public void start(RuleContext ctx) {
        cachedPersistentFieldNames = new HashMap<>();
    }

    @Override
    public Object visit(ASTClassDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;
        checkDeserializationConstructor(node, ctx);
        checkSerialPersistentFieldsField(node, ctx);
        return null;
    }

    private static void checkDeserializationConstructor(ASTClassDeclaration node, RuleContext ctx) {
        if (node.isAbstract() || !TypeTestUtil.isA(Serializable.class, node)) {
            return;
        }

        boolean externalizable = TypeTestUtil.isA(Externalizable.class, node);
        JClassType owner = node.getTypeMirror();
        if (!externalizable) {
            // Deserialization skips the constructors of all serializable classes.
            Set<JClassSymbol> seen = new HashSet<>();
            do {
                owner = owner.getSuperClass();
                if (owner == null || TypeTestUtil.isExactlyA(Object.class, owner)
                        || owner.getSymbol().isUnresolved() || !seen.add(owner.getSymbol())) {
                    return;
                }
            } while (TypeTestUtil.isA(Serializable.class, owner));
        }

        // Local classes may capture variables that are not reflected in the source signature.
        if (owner.getSymbol().isLocalClass()) {
            return;
        }
        boolean hasConstructor = owner.getSymbol().getConstructors().stream()
            .anyMatch(ctor -> ctor.getArity() == 0 && !ctor.hasReceiver()
                && (externalizable ? Modifier.isPublic(ctor.getModifiers()) : isAccessible(ctor, node.getSymbol())));
        if (hasConstructor || hasWriteReplace(node)) {
            return;
        }

        if (externalizable) {
            ctx.addViolationWithMessage(node, "Externalizable class ''{0}'' needs a public no-arg constructor.",
                                        node.getSimpleName());
        } else {
            ctx.addViolationWithMessage(node, "Non-serializable superclass ''{0}'' needs a no-arg constructor accessible to ''{1}''.",
                                        owner.getSymbol().getSimpleName(), node.getSimpleName());
        }
    }

    private static boolean isAccessible(JExecutableSymbol member, JClassSymbol from) {
        int modifiers = member.getModifiers();
        return Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers)
            || !Modifier.isPrivate(modifiers) && member.getPackageName().equals(from.getPackageName());
    }

    // A serialization proxy can replace the instance before it is written to the stream.
    private static boolean hasWriteReplace(ASTClassDeclaration node) {
        return node.getTypeMirror().streamMethods(m -> "writeReplace".equals(m.getSimpleName())
            && m.getArity() == 0 && !m.isStatic() && !m.getEnclosingClass().isInterface()
            && (m.getEnclosingClass().equals(node.getSymbol()) || isAccessible(m, node.getSymbol())))
            .anyMatch(m -> TypeTestUtil.isExactlyA(Object.class, m.getReturnType()));
    }

    @Override
    public Object visit(ASTEnumDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;
        checkSerialPersistentFieldsField(node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTRecordDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;
        checkSerialPersistentFieldsField(node, ctx);
        return null;
    }

    private void checkSerialPersistentFieldsField(ASTTypeDeclaration typeDeclaration, RuleContext ctx) {
        for (ASTFieldDeclaration field : typeDeclaration.descendants(ASTFieldDeclaration.class)) {
            for (ASTVariableId varId : field) {
                if (SERIAL_PERSISTENT_FIELDS_NAME.equals(varId.getName())) {
                    if (!TypeTestUtil.isA(SERIAL_PERSISTENT_FIELDS_TYPE, varId)
                            || field.getVisibility() != ModifierOwner.Visibility.V_PRIVATE
                            || !field.hasModifiers(JModifier.STATIC)
                            || !field.hasModifiers(JModifier.FINAL)) {
                        ctx.addViolationWithMessage(varId, "The field ''{0}'' should be private static final with type ''{1}''.",
                                varId.getName(), SERIAL_PERSISTENT_FIELDS_TYPE);
                    }
                }
            }
        }
    }

    @Override
    public Object visit(ASTVariableId node, Object data) {
        RuleContext ctx = (RuleContext) data;

        ASTTypeDeclaration typeDeclaration = node.ancestors(ASTTypeDeclaration.class).first();

        if (typeDeclaration == null
                // ignore non-serializable classes
                || !TypeTestUtil.isA(Serializable.class, typeDeclaration)
                // ignore Externalizable classes explicitly
                || TypeTestUtil.isA(Externalizable.class, typeDeclaration)
                // ignore manual serialization
                || hasManualSerializationMethod(typeDeclaration)) {
            return null;
        }

        if (isPersistentField(typeDeclaration, node) && isNotSerializable(node)) {
            ctx.addViolation(node, node.getName(), typeDeclaration.getBinaryName(), node.getTypeMirror());
        }
        return null;
    }

    private boolean hasManualSerializationMethod(ASTTypeDeclaration node) {
        boolean hasWriteObject = false;
        boolean hasReadObject = false;
        boolean hasWriteReplace = false;
        boolean hasReadResolve = false;
        for (ASTBodyDeclaration decl : node.getDeclarations().toList()) {
            if (decl instanceof ASTMethodDeclaration) {
                ASTMethodDeclaration methodDeclaration = (ASTMethodDeclaration) decl;
                String methodName = methodDeclaration.getName();
                int parameterCount = methodDeclaration.getFormalParameters().size();
                ASTFormalParameter firstParameter = parameterCount > 0 ? methodDeclaration.getFormalParameters().get(0) : null;
                ASTType resultType = methodDeclaration.getResultTypeNode();

                hasWriteObject |= "writeObject".equals(methodName) && parameterCount == 1
                        && TypeTestUtil.isA(ObjectOutputStream.class, firstParameter)
                        && resultType.isVoid();
                hasReadObject |= "readObject".equals(methodName) && parameterCount == 1
                        && TypeTestUtil.isA(ObjectInputStream.class, firstParameter)
                        && resultType.isVoid();
                hasWriteReplace |= "writeReplace".equals(methodName) && parameterCount == 0
                        && TypeTestUtil.isExactlyA(Object.class, resultType);
                hasReadResolve |= "readResolve".equals(methodName) && parameterCount == 0
                        && TypeTestUtil.isExactlyA(Object.class, resultType);
            }
        }

        return hasWriteObject && hasReadObject || hasWriteReplace && hasReadResolve;
    }

    private boolean isNotSerializable(TypeNode node) {
        JTypeMirror typeMirror = node.getTypeMirror();
        return isNotSerializableType(typeMirror) || hasNonSerializableElementType(typeMirror);
    }

    private boolean isNotSerializableType(JTypeMirror typeMirror) {
        JTypeDeclSymbol typeSymbol = typeMirror.getSymbol();
        JClassSymbol classSymbol = null;
        if (typeSymbol instanceof JClassSymbol) {
            classSymbol = (JClassSymbol) typeSymbol;
        }
        boolean notSerializable = !TypeTestUtil.isA(Serializable.class, typeMirror)
                && !typeMirror.isPrimitive();
        if (!getProperty(CHECK_ABSTRACT_TYPES) && classSymbol != null) {
            // exclude java.lang.Object, interfaces, abstract classes
            notSerializable &= !TypeTestUtil.isExactlyA(Object.class, typeMirror)
                    && !classSymbol.isInterface()
                    && !classSymbol.isAbstract();
        }
        // exclude generic types
        if (!getProperty(CHECK_ABSTRACT_TYPES) && typeMirror instanceof JTypeVar) {
            notSerializable = false;
        }
        // Incomplete auxclasspath: exclude unresolved types in general
        if (typeSymbol != null && typeSymbol.isUnresolved()) {
            notSerializable = false;
        }
        return notSerializable;
    }

    /**
     * If the given type is a parameterized {@link java.util.Collection Collection} or
     * {@link java.util.Map Map}, checks whether any of its concrete class
     * type arguments is non-serializable. The container type itself might be
     * serializable (e.g. {@link java.util.ArrayList ArrayList}), while its elements/values are not,
     * which would still make the field non-serializable in practice.
     *
     * <p>Type arguments that cannot be determined statically (type variables,
     * wildcards, arrays, intersection types, ...) are ignored to avoid false
     * positives.
     */
    private boolean hasNonSerializableElementType(JTypeMirror typeMirror) {
        if (!(typeMirror instanceof JClassType)) {
            return false;
        }
        JClassType classType = (JClassType) typeMirror;
        if (!TypeTestUtil.isA(Collection.class, classType) && !TypeTestUtil.isA(Map.class, classType)) {
            return false;
        }
        for (JTypeMirror typeArg : classType.getTypeArgs()) {
            // only check concrete class type arguments; skip type variables,
            // wildcards, arrays, intersection types, etc.
            if (!(typeArg instanceof JClassType)) {
                continue;
            }
            if (isNotSerializableType(typeArg) || hasNonSerializableElementType(typeArg)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("PMD.ReturnEmptyCollectionRatherThanNull") // null means no serialPersistentFields declaration
    private @Nullable Set<String> determinePersistentFields(ASTTypeDeclaration typeDeclaration) {
        if (cachedPersistentFieldNames.containsKey(typeDeclaration)) {
            return cachedPersistentFieldNames.get(typeDeclaration);
        }

        ASTVariableDeclarator persistentFieldsDecl = null;
        for (ASTFieldDeclaration field : typeDeclaration.descendants(ASTFieldDeclaration.class)) {
            if (field.getVisibility() == ModifierOwner.Visibility.V_PRIVATE
                && field.hasModifiers(JModifier.STATIC, JModifier.FINAL)) {
                for (ASTVariableId varId : field) {
                    if (TypeTestUtil.isA(SERIAL_PERSISTENT_FIELDS_TYPE, varId)
                        && SERIAL_PERSISTENT_FIELDS_NAME.equals(varId.getName())) {
                        persistentFieldsDecl = varId.ancestors(ASTVariableDeclarator.class).first();
                    }
                }
            }
        }
        Set<String> fields = null;
        if (persistentFieldsDecl != null) {
            fields = persistentFieldsDecl.descendants(ASTStringLiteral.class).toStream()
                        .map(ASTStringLiteral::getConstValue)
                        .collect(Collectors.toSet());
            if (fields.isEmpty()) {
                // field initializer might be a reference to a constant
                ASTExpression initializer = persistentFieldsDecl.getInitializer();
                if (initializer instanceof ASTVariableAccess) {
                    ASTVariableAccess variableAccess = (ASTVariableAccess) initializer;
                    ASTVariableId reference = variableAccess.getReferencedSym().tryGetNode();
                    fields = reference.getParent().descendants(ASTStringLiteral.class).toStream()
                            .map(ASTStringLiteral::getConstValue)
                            .collect(Collectors.toSet());
                }
            }
        }

        cachedPersistentFieldNames.put(typeDeclaration, fields);
        return fields;
    }

    private boolean isPersistentField(ASTTypeDeclaration typeDeclaration, ASTVariableId node) {
        Set<String> persistentFields = determinePersistentFields(typeDeclaration);

        if (node.isField() && (persistentFields == null || persistentFields.contains(node.getName()))) {
            ASTFieldDeclaration field = node.ancestors(ASTFieldDeclaration.class).first();
            return field != null && !field.hasModifiers(JModifier.STATIC) && !field.hasModifiers(JModifier.TRANSIENT);
        }
        return false;
    }
}
