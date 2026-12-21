/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.symbols.internal.ast;

import static net.sourceforge.pmd.util.CollectionUtil.setOf;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.pcollections.HashTreePSet;
import org.pcollections.PSet;

import net.sourceforge.pmd.lang.ast.NodeStream;
import net.sourceforge.pmd.lang.java.ast.ASTAnnotation;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTBodyDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTClassDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTClassType;
import net.sourceforge.pmd.lang.java.ast.ASTConstructorCall;
import net.sourceforge.pmd.lang.java.ast.ASTConstructorDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTEnumConstant;
import net.sourceforge.pmd.lang.java.ast.ASTFieldDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTMemberValue;
import net.sourceforge.pmd.lang.java.ast.ASTMemberValuePair;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTPermitsList;
import net.sourceforge.pmd.lang.java.ast.ASTPrimitiveType;
import net.sourceforge.pmd.lang.java.ast.ASTRecordComponent;
import net.sourceforge.pmd.lang.java.ast.ASTRecordComponentList;
import net.sourceforge.pmd.lang.java.ast.ASTType;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTVariableId;
import net.sourceforge.pmd.lang.java.ast.ASTVoidType;
import net.sourceforge.pmd.lang.java.ast.Annotatable;
import net.sourceforge.pmd.lang.java.ast.InternalApiBridge;
import net.sourceforge.pmd.lang.java.ast.JModifier;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.internal.JavaAstProcessor;
import net.sourceforge.pmd.lang.java.symbols.JClassSymbol;
import net.sourceforge.pmd.lang.java.symbols.JConstructorSymbol;
import net.sourceforge.pmd.lang.java.symbols.JElementSymbol;
import net.sourceforge.pmd.lang.java.symbols.JExecutableSymbol;
import net.sourceforge.pmd.lang.java.symbols.JFieldSymbol;
import net.sourceforge.pmd.lang.java.symbols.JMethodSymbol;
import net.sourceforge.pmd.lang.java.symbols.JRecordComponentSymbol;
import net.sourceforge.pmd.lang.java.symbols.JTypeDeclSymbol;
import net.sourceforge.pmd.lang.java.symbols.JTypeParameterOwnerSymbol;
import net.sourceforge.pmd.lang.java.symbols.internal.ImplicitMemberSymbols;
import net.sourceforge.pmd.lang.java.types.JClassType;
import net.sourceforge.pmd.lang.java.types.JTypeMirror;
import net.sourceforge.pmd.lang.java.types.Substitution;
import net.sourceforge.pmd.lang.java.types.TypeOps;
import net.sourceforge.pmd.lang.java.types.TypeSystem;
import net.sourceforge.pmd.util.CollectionUtil;


final class AstClassSym
    extends AbstractAstTParamOwner<ASTTypeDeclaration>
    implements JClassSymbol {

    private static final String LOMBOK_BUILDER = "lombok.Builder";
    private static final String LOMBOK_BUILDER_DEFAULT = "lombok.Builder.Default";
    private static final String LOMBOK_SINGULAR = "lombok.Singular";

    private final @Nullable JTypeParameterOwnerSymbol enclosing;
    private final List<JClassSymbol> declaredClasses;
    private final List<JMethodSymbol> declaredMethods;
    private final List<JConstructorSymbol> declaredCtors;
    private final List<JFieldSymbol> declaredFields;
    private final List<JFieldSymbol> enumConstants; // subset of declaredFields
    private final List<JRecordComponentSymbol> recordComponents;
    private final PSet<String> annotAttributes;

    private List<JClassSymbol> permittedSubclasses;

    AstClassSym(ASTTypeDeclaration node,
                AstSymFactory factory,
                @Nullable JTypeParameterOwnerSymbol enclosing) {
        super(node, factory);
        this.enclosing = enclosing;

        // evaluate everything strictly
        // this populates symbols on the relevant AST nodes

        final List<JClassSymbol> myClasses = new ArrayList<>();
        final List<JMethodSymbol> myMethods = new ArrayList<>();
        final List<JConstructorSymbol> myCtors = new ArrayList<>();
        final List<JFieldSymbol> myFields = new ArrayList<>();
        final List<JFieldSymbol> enumConstants;
        final List<JRecordComponentSymbol> recordComponents;

        if (isRecord()) {
            ASTRecordComponentList components = Objects.requireNonNull(node.getRecordComponents(),
                                                                       "Null component list for " + node);
            recordComponents = mapComponentsToMutableList(factory, components, myFields);

            JConstructorSymbol canonicalRecordCtor = ImplicitMemberSymbols.recordConstructor(this, recordComponents, components.isVarargs());
            myCtors.add(canonicalRecordCtor);
            InternalApiBridge.setSymbol(components, canonicalRecordCtor);

        } else {
            recordComponents = Collections.emptyList();
        }

        if (isEnum()) {
            enumConstants = new ArrayList<>();
            node.getEnumConstants()
                .forEach(constant -> {
                    AstFieldSym fieldSym = new AstFieldSym(constant.getVarId(), factory, this);
                    enumConstants.add(fieldSym);
                    myFields.add(fieldSym);
                });
        } else {
            enumConstants = null;
        }

        for (ASTBodyDeclaration dnode : node.getDeclarations()) {

            if (dnode instanceof ASTTypeDeclaration) {
                myClasses.add(new AstClassSym((ASTTypeDeclaration) dnode, factory, this));
            } else if (dnode instanceof ASTMethodDeclaration) {
                if (!recordComponents.isEmpty() && ((ASTMethodDeclaration) dnode).getArity() == 0) {
                    // filter out record component, so that the accessor is not generated
                    recordComponents.removeIf(f -> f.nameEquals(((ASTMethodDeclaration) dnode).getName()));
                }
                myMethods.add(new AstMethodSym((ASTMethodDeclaration) dnode, factory, this));
            } else if (dnode instanceof ASTConstructorDeclaration) {
                myCtors.add(new AstCtorSym((ASTConstructorDeclaration) dnode, factory, this));
            } else if (dnode instanceof ASTFieldDeclaration) {
                for (ASTVariableId varId : ((ASTFieldDeclaration) dnode).getVarIds()) {
                    myFields.add(new AstFieldSym(varId, factory, this));
                }
            }
        }
        

        if (!recordComponents.isEmpty()) {
            // then the recordsComponents contains all record components
            // for which we must synthesize an accessor (explicitly declared
            // accessors have been filtered out)
            for (JRecordComponentSymbol component : recordComponents) {
                myMethods.add(ImplicitMemberSymbols.recordAccessor(this, component));
            }
        }

        if (myCtors.isEmpty() && isClass() && !isAnonymousClass()) {
            myCtors.add(ImplicitMemberSymbols.defaultCtor(this));
        }

        if (this.isEnum()) {
            myMethods.add(ImplicitMemberSymbols.enumValues(this));
            myMethods.add(ImplicitMemberSymbols.enumValueOf(this));
        }


        this.declaredClasses = myClasses;
        this.declaredMethods = myMethods;
        this.declaredCtors = myCtors;
        this.declaredFields = myFields;
        this.enumConstants = CollectionUtil.makeUnmodifiableAndNonNull(enumConstants);
        this.recordComponents = CollectionUtil.makeUnmodifiableAndNonNull(recordComponents);
        this.annotAttributes = isAnnotation()
                               ? getDeclaredMethods().stream().filter(JMethodSymbol::isAnnotationAttribute).map(JElementSymbol::getSimpleName).collect(CollectionUtil.toPersistentSet())
                               : HashTreePSet.empty();
    }

    /**
     * @return builder classes added by this call, in declaration order
     */
    public List<JClassSymbol> processLombok(JavaAstProcessor processor) {
        final String LOMBOK_SLF4J = "lombok.extern.slf4j.Slf4j";
        final String LOMBOK_GETTER = "lombok.Getter";
        final String LOMBOK_DATA = "lombok.Data";
        final String LOMBOK_VALUE = "lombok.Value";

        if (node.isAnnotationPresent(LOMBOK_SLF4J)) {
            declaredFields.add(ImplicitMemberSymbols.lombokSlf4jLoggerField(this, processor));
        }

        declaredFields.stream()
                .filter(f -> !f.isStatic())
                .map(f -> f.tryGetNode())
                .filter(Objects::nonNull)
                .filter(varId -> !varId.isRecordComponent())
                .forEach(varId -> {
                    ASTAnnotation fieldGetter = varId.getAnnotation(LOMBOK_GETTER);
                    int accessModifier = -1;

                    if (fieldGetter != null) {
                        accessModifier = getLombokAccessModifier(fieldGetter);
                    } else {
                        ASTAnnotation classGetter = node.getAnnotation(LOMBOK_GETTER);
                        if (classGetter != null) {
                            accessModifier = getLombokAccessModifier(classGetter);
                        } else if (JavaAstUtils.hasAnyAnnotation(node, setOf(LOMBOK_DATA, LOMBOK_VALUE))) {
                            accessModifier = Modifier.PUBLIC;
                        }
                    }

                    if (accessModifier != -1) {
                        JMethodSymbol getter = ImplicitMemberSymbols.lombokGetter(this,
                                (JFieldSymbol) varId.getSymbol(), accessModifier);
                        String getterName = getter.getSimpleName();
                        if (declaredMethods.stream().noneMatch(m -> m.getSimpleName().equals(getterName) && m.getArity() == 0)) {
                            declaredMethods.add(getter);
                        }
                    }
                });

        return addLombokBuilders();
    }

    /**
     * Lombok {@code @Builder} adds a static nested class named {@code <TypeName>Builder},
     * or the {@code builderClassName} attribute when that is set ({@code *} is the type name).
     * On a method, that name is the return type's simple name; otherwise it is the enclosing type.
     * An existing member class of that name is left in place.
     *
     * <p>For {@code @Builder} on a non-generic class, the methods of the builder class and
     * the {@code builder()} and {@code toBuilder()} methods of this class are added as well;
     * a handwritten builder class gets the methods it does not declare. Builders of generic
     * classes, constructors and methods are empty classes for now.
     *
     * @return the synthetic builder classes added by this call, in declaration order
     *
     * @see <a href="https://projectlombok.org/features/Builder">Lombok @Builder</a>
     */
    private List<JClassSymbol> addLombokBuilders() {
        List<JClassSymbol> added = new ArrayList<>();
        if (isInterface() || isAnonymousClass() || node.getSimpleName().isEmpty()) {
            return added;
        }
        addLombokBuilder(node, added);
        node.getOperations().forEach(op -> addLombokBuilder(op, added));
        return added;
    }

    private void addLombokBuilder(Annotatable annotated, List<JClassSymbol> added) {
        ASTAnnotation builder = annotated.getAnnotation(LOMBOK_BUILDER);
        if (builder == null) {
            return;
        }
        int visibility = getLombokAccessModifier(builder, "access");
        if (visibility == -1) {
            return; // AccessLevel.NONE is not valid for @Builder
        }
        boolean withMembers = annotated == node && !isEnum() && !isGeneric();
        String builderName = lombokBuilderClassName(builder, lombokBuilderTypeName(annotated));
        JClassSymbol builderClass = getDeclaredClass(builderName);
        if (builderClass == null) {
            builderClass = ImplicitMemberSymbols.lombokBuilderClass(
                this, builderName, visibility,
                b -> withMembers ? lombokBuilderMethods(builder, b) : Collections.emptyList());
            declaredClasses.add(builderClass);
            added.add(builderClass);
        } else if (withMembers && builderClass instanceof AstClassSym) {
            // the builder class is partially written by hand, lombok adds the missing methods
            AstClassSym explicitBuilder = (AstClassSym) builderClass;
            lombokBuilderMethods(builder, explicitBuilder).forEach(explicitBuilder::addMethodIfAbsent);
        }
        if (withMembers) {
            addLombokBuilderMembers(builder, builderClass, visibility);
        }
    }

    /**
     * Adds the methods that {@code @Builder} on a type generates in that type:
     * the static {@code builder()} method and the {@code toBuilder()} method.
     */
    private void addLombokBuilderMembers(ASTAnnotation builder, JClassSymbol builderClass, int visibility) {
        String factoryName = getStringAttribute(builder, "builderMethodName", "builder");
        if (!factoryName.isEmpty()) {
            addMethodIfAbsent(ImplicitMemberSymbols.lombokBuilderFactory(this, builderClass, factoryName, visibility | Modifier.STATIC));
        }
        if (Boolean.TRUE.equals(getConstAttribute(builder, "toBuilder"))) {
            addMethodIfAbsent(ImplicitMemberSymbols.lombokBuilderFactory(this, builderClass, "toBuilder", visibility));
        }
    }

    /**
     * The methods of the builder class: one method per field that sets its value,
     * and the {@code build()} method. {@code @Singular} fields are not supported.
     */
    private List<JMethodSymbol> lombokBuilderMethods(ASTAnnotation builder, JClassSymbol builderClass) {
        String setterPrefix = getStringAttribute(builder, "setterPrefix", "");
        List<JMethodSymbol> methods = new ArrayList<>();
        for (JFieldSymbol field : declaredFields) {
            if (isLombokBuilderField(field)) {
                String fieldName = field.getSimpleName();
                String name = setterPrefix.isEmpty()
                              ? fieldName
                              : setterPrefix + Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
                methods.add(ImplicitMemberSymbols.lombokBuilderSetter(builderClass, name, field));
            }
        }
        methods.add(ImplicitMemberSymbols.lombokBuildMethod(
            builderClass, this, getStringAttribute(builder, "buildMethodName", "build")));
        return methods;
    }

    /**
     * Lombok's builder has a method for all non-static fields, except
     * final fields that are initialized (unless annotated with {@code @Builder.Default}),
     * and fields whose name starts with {@code $}.
     */
    private static boolean isLombokBuilderField(JFieldSymbol field) {
        ASTVariableId varId = field.tryGetNode();
        if (varId == null || field.isStatic() || field.getSimpleName().startsWith("$")
            || varId.isAnnotationPresent(LOMBOK_SINGULAR)) {
            return false;
        }
        return !(varId.isFinal() && varId.getInitializer() != null)
            || varId.isAnnotationPresent(LOMBOK_BUILDER_DEFAULT);
    }

    private void addMethodIfAbsent(JMethodSymbol method) {
        boolean exists = declaredMethods.stream().anyMatch(
            m -> m.nameEquals(method.getSimpleName()) && m.getArity() == method.getArity());
        if (!exists) {
            declaredMethods.add(method);
        }
    }

    /**
     * Name substituted for {@code *} in {@code builderClassName}. Lombok uses the
     * enclosing type, except on methods, where it uses the return type
     * ({@code static Foo create()} in {@code Bar} generates {@code Bar$FooBuilder}).
     */
    private String lombokBuilderTypeName(Annotatable annotated) {
        if (annotated instanceof ASTMethodDeclaration) {
            String returnTypeName = simpleNameForBuilder(((ASTMethodDeclaration) annotated).getResultTypeNode());
            if (returnTypeName != null) {
                return returnTypeName;
            }
        }
        return node.getSimpleName();
    }

    /**
     * Simple name Lombok uses for a method return type. Primitives are capitalized
     * ({@code int} becomes {@code Int}), matching {@code returnTypeToBuilderClassName}.
     * Arrays and other shapes return null so the caller falls back to the enclosing type.
     */
    private static @Nullable String simpleNameForBuilder(ASTType resultType) {
        if (resultType instanceof ASTClassType) {
            return ((ASTClassType) resultType).getSimpleName();
        }
        if (resultType instanceof ASTPrimitiveType) {
            String name = ((ASTPrimitiveType) resultType).getKind().getSimpleName();
            return Character.toTitleCase(name.charAt(0)) + name.substring(1);
        }
        if (resultType instanceof ASTVoidType) {
            return "Void";
        }
        return null;
    }

    private static String lombokBuilderClassName(ASTAnnotation annotation, String typeName) {
        String value = getStringAttribute(annotation, "builderClassName", "");
        return value.isEmpty() ? typeName + "Builder" : value.replace("*", typeName);
    }

    private static String getStringAttribute(ASTAnnotation annot, String attrName, String defaultValue) {
        Object value = getConstAttribute(annot, attrName);
        return value instanceof String ? (String) value : defaultValue;
    }

    private static @Nullable Object getConstAttribute(ASTAnnotation annot, String attrName) {
        ASTMemberValue value = annot.getAttribute(attrName);
        return value == null ? null : value.getConstValue();
    }

    private int getLombokAccessModifier(ASTAnnotation annot) {
        return getLombokAccessModifier(annot, ASTMemberValuePair.VALUE_ATTR);
    }

    private int getLombokAccessModifier(ASTAnnotation annot, String attrName) {
        return annot.getFlatValue(attrName)
                .filter(v -> v instanceof ASTNamedReferenceExpr)
                .toStream()
                .map(ASTNamedReferenceExpr.class::cast)
                .map(ASTNamedReferenceExpr::getName)
                .findFirst()
                .map(accessLevel -> {
                    switch (accessLevel) {
                    case "PROTECTED":
                        return Modifier.PROTECTED;
                    case "PACKAGE":
                        return 0;
                    case "PRIVATE":
                        return Modifier.PRIVATE;
                    case "NONE":
                        return -1; // special value for NONE, we'll use -1 as a flag or handle it
                    case "PUBLIC":
                    default:
                        return Modifier.PUBLIC;
                    }
                })
                .orElse(Modifier.PUBLIC); // lombok generates by default public members
    }


    private List<JRecordComponentSymbol> mapComponentsToMutableList(AstSymFactory factory,
                                                          ASTRecordComponentList components,
                                                          List<JFieldSymbol> fieldSyms) {
        List<JRecordComponentSymbol> list = new ArrayList<>();
        for (ASTRecordComponent comp : components) {
            list.add(new AstRecordComponentSym(comp, factory, this));
            fieldSyms.add(new AstFieldSym(comp.getVarId(), factory, this));
        }
        return list;
    }

    @Override
    public @NonNull String getSimpleName() {
        return node.getSimpleName();
    }


    @Override
    public @NonNull String getBinaryName() {
        return node.getBinaryName();
    }

    @Override
    public @Nullable String getCanonicalName() {
        return node.getCanonicalName();
    }

    @Override
    public boolean isUnresolved() {
        return false;
    }

    @Override
    public @Nullable JClassSymbol getEnclosingClass() {
        if (enclosing instanceof JClassSymbol) {
            return (JClassSymbol) enclosing;
        } else if (enclosing instanceof JExecutableSymbol) {
            return enclosing.getEnclosingClass();
        }
        assert enclosing == null;
        return null;
    }

    @Override
    public @Nullable JExecutableSymbol getEnclosingMethod() {
        return enclosing instanceof JExecutableSymbol ? (JExecutableSymbol) enclosing : null;
    }

    @Override
    public List<JClassSymbol> getDeclaredClasses() {
        return Collections.unmodifiableList(declaredClasses);
    }

    @Override
    public List<JMethodSymbol> getDeclaredMethods() {
        return Collections.unmodifiableList(declaredMethods);
    }

    @Override
    public List<JConstructorSymbol> getConstructors() {
        return Collections.unmodifiableList(declaredCtors);
    }

    @Override
    public List<JFieldSymbol> getDeclaredFields() {
        return Collections.unmodifiableList(declaredFields);
    }

    @Override
    public @NonNull List<JFieldSymbol> getEnumConstants() {
        return enumConstants;
    }

    @Override
    public @NonNull List<JRecordComponentSymbol> getRecordComponents() {
        return recordComponents;
    }


    @Override
    public List<JClassSymbol> getPermittedSubtypes() {
        // permitted subclasses are populated lazily because they require
        // symbol and type resolution to determine which types are sealed.
        if (permittedSubclasses == null) {
            ASTPermitsList permits = node.getPermitsClause();
            if (permits != null) {
                this.permittedSubclasses = permits.toList().stream().map(it -> {
                    JTypeDeclSymbol symbol = it.getTypeMirror().getSymbol();
                    if (symbol instanceof JClassSymbol) {
                        return (JClassSymbol) symbol;
                    } else {
                        return null;
                    }
                }).filter(Objects::nonNull).collect(CollectionUtil.toUnmodifiableList());
            } else if (isSealed()) {
                // sealed with no permits clause: infer permitted
                this.permittedSubclasses = inferPermittedSubclasses();
            } else {
                this.permittedSubclasses = Collections.emptyList();
            }
        }
        return permittedSubclasses;
    }

    private List<JClassSymbol> inferPermittedSubclasses() {
        /*
         *  If the declaration of a sealed class C lacks a permits clause,
         * then the permitted direct subclasses of C are as follows:
         *
         *  1. If C is not an enum class, then its permitted direct subclasses
         *     are those classes declared in the same compilation unit as C (§7.3)
         *     which have a canonical name (§6.7) and whose direct superclass is C.
         *
         *     That is, the permitted direct subclasses are inferred as the classes
         *     in the same compilation unit that specify C as their direct superclass.
         *     The requirement for a canonical name means that no local classes or
         *     anonymous classes will be considered.
         *
         *     It is a compile-time error if the declaration of a sealed class C lacks
         *     a permits clause and C has no permitted direct subclasses.
         *
         *  2. If C is an enum class, then its permitted direct subclasses, if any,
         *     are specified in §8.9.
         */
        if (!isEnum()) {
            boolean isInterface = isInterface();
            List<JClassSymbol> list = node
                .getRoot().descendants(ASTTypeDeclaration.class).crossFindBoundaries()
                .filter(it -> it.getCanonicalName() != null)
                .filter(it -> {
                    if (isInterface) {
                        return it.getSuperInterfaceTypeNodes().any(ty -> Objects.equals(ty.getTypeMirror().getSymbol(), this));
                    }
                    return NodeStream.of(it.getSuperClassTypeNode()).any(ty -> Objects.equals(ty.getTypeMirror().getSymbol(), this));
                }).toList(ASTTypeDeclaration::getSymbol);
            return Collections.unmodifiableList(list);
        }
        return Collections.emptyList();
    }

    @Override
    public boolean isSealed() {
        return node.hasModifiers(JModifier.SEALED);
    }

    @Override
    public @Nullable JClassType getSuperclassType(Substitution substitution) {
        TypeSystem ts = getTypeSystem();

        if (node.isEnum()) {

            return factory.enumSuperclass(this);

        } else if (node instanceof ASTClassDeclaration) {

            ASTClassType superClass = node.getSuperClassTypeNode();
            if (superClass == null || !InternalApiBridge.ensureSupertypeDisambiguated(superClass)) {
                // the second case is cyclic inheritance, a compile-time error
                return ts.OBJECT;
            }
            // this cast relies on the fact that the superclass is not a type variable
            return (JClassType) TypeOps.subst(superClass.getTypeMirror(), substitution);

        } else if (isAnonymousClass()) {

            if (node.getParent() instanceof ASTEnumConstant) {

                return node.getEnclosingType().getTypeMirror().subst(substitution);

            } else if (node.getParent() instanceof ASTConstructorCall) {

                @NonNull JTypeMirror sym = ((ASTConstructorCall) node.getParent()).getTypeMirror();

                return sym instanceof JClassType && !sym.isInterface()
                       ? (JClassType) sym
                       : factory.types().OBJECT;
            }

        } else if (isRecord()) {

            return factory.recordSuperclass();

        } else if (isAnnotation()) {

            return ts.OBJECT;

        }

        return null;
    }

    @Override
    public @Nullable JClassSymbol getSuperclass() {
        // notice this relies on the fact that the extends clause
        // (or the type node of the constructor call, for an anonymous class),
        // was disambiguated early

        // We special case anonymous classes so as not to trigger overload resolution
        if (isAnonymousClass() && node.getParent() instanceof ASTConstructorCall) {

            @NonNull JTypeMirror sym = ((ASTConstructorCall) node.getParent()).getTypeNode().getTypeMirror();

            return sym instanceof JClassType && !sym.isInterface()
                   ? ((JClassType) sym).getSymbol()
                   : factory.types().OBJECT.getSymbol();

        }

        ASTClassType superclassNode = node.getSuperClassTypeNode();
        if (superclassNode != null) {
            JClassSymbol superclass = classSymbolOf(superclassNode);
            // null if the inheritance is cyclic (or the superclass is a type var),
            // which is a compile-time error
            return superclass != null ? superclass : factory.types().OBJECT.getSymbol();
        }

        JClassType sup = getSuperclassType(Substitution.EMPTY);
        return sup == null ? null : sup.getSymbol();
    }

    @Override
    public List<JClassSymbol> getSuperInterfaces() {
        List<JClassSymbol> itfs = CollectionUtil.mapNotNull(
            node.getSuperInterfaceTypeNodes(),
            n -> {
                // we play safe here, but the symbol is either a JClassSymbol
                // or a JTypeParameterSymbol, with the latter case being a
                // compile-time error
                // null if the inheritance is cyclic (or the interface is a type var),
                // which is a compile-time error
                return classSymbolOf(n);
            }
        );
        if (isAnnotation()) {
            itfs = CollectionUtil.concatView(Collections.singletonList(factory.annotationSym()), itfs);
        }
        return itfs;
    }

    /**
     * Returns the class symbol referenced by a supertype node, disambiguating
     * it if needed. This avoids building the full type of the supertype, which
     * requires its type arguments to be disambiguated too. This is needed to
     * walk the hierarchy of this class while type headers are being disambiguated,
     * as they may refer to member types of this class (#4436).
     */
    private static @Nullable JClassSymbol classSymbolOf(ASTClassType supertypeNode) {
        JTypeDeclSymbol sym = InternalApiBridge.getOrDisambigSupertypeSym(supertypeNode);
        return sym instanceof JClassSymbol ? (JClassSymbol) sym : null;
    }

    @Override
    public List<JClassType> getSuperInterfaceTypes(Substitution subst) {
        List<JClassType> itfs = CollectionUtil.mapNotNull(
            node.getSuperInterfaceTypeNodes(),
            // skip the interface if the inheritance is cyclic, a compile-time error
            n -> InternalApiBridge.ensureSupertypeDisambiguated(n) ? (JClassType) TypeOps.subst(n.getTypeMirror(), subst) : null
        );
        if (isAnnotation()) {
            itfs = CollectionUtil.concatView(Collections.singletonList(factory.annotationType()), itfs);
        }
        return itfs;
    }

    @Override
    public @Nullable JTypeDeclSymbol getArrayComponent() {
        return null;
    }

    @Override
    public boolean isArray() {
        return false;
    }

    @Override
    public boolean isPrimitive() {
        return false;
    }

    @Override
    public boolean isInterface() {
        return node.isInterface();
    }

    @Override
    public boolean isEnum() {
        return node.isEnum();
    }

    @Override
    public boolean isRecord() {
        return node.isRecord();
    }

    @Override
    public boolean isAnnotation() {
        return node.isAnnotation();
    }

    @Override
    public boolean isLocalClass() {
        return node.isLocal();
    }

    @Override
    public boolean isAnonymousClass() {
        return node.isAnonymous();
    }

    @Override
    public PSet<String> getAnnotationAttributeNames() {
        return annotAttributes;
    }
}
