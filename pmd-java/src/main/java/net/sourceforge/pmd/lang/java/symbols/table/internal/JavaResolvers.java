/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.symbols.table.internal;

import static net.sourceforge.pmd.lang.java.symbols.table.internal.SuperTypesEnumerator.DIRECT_STRICT_SUPERTYPES;
import static net.sourceforge.pmd.util.CollectionUtil.listOfNotNull;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.apache.commons.lang3.tuple.Pair;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.pcollections.HashTreePSet;
import org.pcollections.PSet;

import net.sourceforge.pmd.lang.java.symbols.JAccessibleElementSymbol;
import net.sourceforge.pmd.lang.java.symbols.JClassSymbol;
import net.sourceforge.pmd.lang.java.symbols.JElementSymbol;
import net.sourceforge.pmd.lang.java.symbols.JExecutableSymbol;
import net.sourceforge.pmd.lang.java.symbols.JFieldSymbol;
import net.sourceforge.pmd.lang.java.symbols.JMethodSymbol;
import net.sourceforge.pmd.lang.java.symbols.JModuleSymbol;
import net.sourceforge.pmd.lang.java.symbols.JTypeDeclSymbol;
import net.sourceforge.pmd.lang.java.symbols.SymbolResolver;
import net.sourceforge.pmd.lang.java.symbols.table.ScopeInfo;
import net.sourceforge.pmd.lang.java.symbols.table.coreimpl.CoreResolvers;
import net.sourceforge.pmd.lang.java.symbols.table.coreimpl.NameResolver;
import net.sourceforge.pmd.lang.java.symbols.table.coreimpl.NameResolver.SingleNameResolver;
import net.sourceforge.pmd.lang.java.symbols.table.coreimpl.ShadowChainBuilder;
import net.sourceforge.pmd.lang.java.types.InternalApiBridge;
import net.sourceforge.pmd.lang.java.types.JClassType;
import net.sourceforge.pmd.lang.java.types.JMethodSig;
import net.sourceforge.pmd.lang.java.types.JTypeMirror;
import net.sourceforge.pmd.lang.java.types.JVariableSig;
import net.sourceforge.pmd.lang.java.types.JVariableSig.FieldSig;
import net.sourceforge.pmd.lang.java.types.internal.infer.OverloadSet;
import net.sourceforge.pmd.util.AssertionUtil;
import net.sourceforge.pmd.util.CollectionUtil;

public final class JavaResolvers {

    private JavaResolvers() {
        // utility class
    }

    /** Prepend the package name, handling empty package. */
    static String prependPackageName(String pack, String name) {
        return pack.isEmpty() ? name : pack + "." + name;
    }

    /**
     * Returns true if the given element can be imported in the current file
     * (it's visible & accessible). This is not a general purpose accessibility
     * check and is only appropriate for imports.
     *
     *
     * <p>We consider protected members inaccessible outside of the package they were declared in,
     * which is an approximation but won't cause problems in practice.
     * In an ACU in another package, the name is accessible only inside classes that inherit
     * from the declaring class. But inheriting from a class makes its static members
     * accessible via simple name too. So this will actually be picked up by some other symbol table
     * when in the subclass. Usages outside of the subclass would have made the compilation fail.
     */
    static boolean canBeImportedIn(String thisPackage, JAccessibleElementSymbol member) {
        return isAccessibleIn(null, thisPackage, member, false);
    }

    static @NonNull NameResolver<JTypeMirror> moduleImport(Set<String> moduleNames,
                                                  final SymbolResolver symbolResolver,
                                                  final String thisPackage) {
        return new NameResolver<JTypeMirror>() {
            @Override
            public @NonNull List<JTypeMirror> resolveHere(String simpleName) {
                Set<JTypeMirror> result = new LinkedHashSet<>();

                for (String module : moduleNames) {
                    JModuleSymbol moduleSymbol = symbolResolver.resolveModule(module);

                    if (moduleSymbol == null) {
                        // Incomplete auxclasspath: module not found. TODO: log warning
                        return Collections.emptyList();
                    }

                    for (String packageName : moduleSymbol.getExportedPackages()) {
                        JClassSymbol sym = symbolResolver.resolveClassFromCanonicalName(packageName + "." + simpleName);
                        if (sym != null && canBeImportedIn(thisPackage, sym)) {
                            result.add(sym.getTypeSystem().typeOf(sym, false));
                        }
                    }
                }

                return new ArrayList<>(result);
            }

            @Override
            public String toString() {
                return "ModuleImportResolver(" + moduleNames + ")";
            }
        };
    }

    static @NonNull NameResolver<JTypeMirror> importedOnDemand(Set<String> lazyImportedPackagesAndTypes,
                                                      final SymbolResolver symResolver,
                                                      final String thisPackage) {
        return new SingleNameResolver<JTypeMirror>() {
            @Nullable
            @Override
            public JTypeMirror resolveFirst(String simpleName) {
                for (String pack : lazyImportedPackagesAndTypes) {
                    // here 'pack' may be a package or a type name, so we must resolve by canonical name
                    String name = prependPackageName(pack, simpleName);
                    JClassSymbol sym = symResolver.resolveClassFromCanonicalName(name);
                    if (sym != null && canBeImportedIn(thisPackage, sym)) {
                        return sym.getTypeSystem().typeOf(sym, false);
                    }
                }
                return null;
            }

            @Override
            public String toString() {
                return "ImportOnDemandResolver(" + lazyImportedPackagesAndTypes + ")";
            }
        };
    }

    static @NonNull NameResolver<JTypeMirror> packageResolver(SymbolResolver symResolver, String packageName) {
        return new SingleNameResolver<JTypeMirror>() {
            @Nullable
            @Override
            public JTypeMirror resolveFirst(String simpleName) {
                JClassSymbol sym = symResolver.resolveClassFromBinaryName(prependPackageName(packageName, simpleName));
                if (sym != null) {
                    return sym.getTypeSystem().typeOf(sym, false);
                }
                return null;
            }

            @Override
            public String toString() {
                return "PackageResolver(" + packageName + ")";
            }
        };
    }

    /** All methods in a type, taking care of hiding/overriding. */
    static NameResolver<JMethodSig> subtypeMethodResolver(JClassType t) {
        JClassSymbol nestRoot = t.getSymbol().getNestRoot();
        return new NameResolver<JMethodSig>() {
            @Override
            public @NonNull List<JMethodSig> resolveHere(String simpleName) {
                return t.streamMethods(
                    it -> it.nameEquals(simpleName)
                        && isAccessibleIn(nestRoot, it, true) // fetch protected methods
                        // methods that are not members must not shadow those of the enclosing classes
                        && isMemberMethod(it, t.getSymbol())
                ).collect(OverloadSet.collectMostSpecific(t)); // remove overridden, hidden methods
            }

            @Override
            public String toString() {
                return "methods of " + t;
            }
        };
    }

    /** Static methods with a given name. */
    static NameResolver<JMethodSig> staticImportMethodResolver(JClassType container, @NonNull String accessPackageName, String importedSimpleName) {
        assert importedSimpleName != null;
        assert accessPackageName != null;
        return new NameResolver<JMethodSig>() {
            @Override
            public @NonNull List<JMethodSig> resolveHere(String simpleName) {
                if (!simpleName.equals(importedSimpleName)) {
                    return Collections.emptyList();
                }
                return container.streamMethods(
                    it -> Modifier.isStatic(it.getModifiers())
                        && it.nameEquals(simpleName)
                        // Technically, importing a static protected method may be valid
                        // inside some of the classes in the compilation unit. This test
                        // makes it not in scope in those classes. But it's also visible
                        // from the subclass as an "inherited" member, so is in scope in
                        // the relevant contexts.
                        && canBeImportedIn(accessPackageName, it)
                ).collect(OverloadSet.collectMostSpecific(container)); // remove overridden, hidden methods
            }

            @Override
            public String toString() {
                return "static methods w/ name " + importedSimpleName + " of " + container;
            }
        };
    }

    /** Static fields with a given name. */
    static NameResolver<FieldSig> staticImportFieldResolver(JClassType containerType, @NonNull String accessPackageName, String importedSimpleName) {
        return new NameResolver<FieldSig>() {
            List<FieldSig> result;

            @Override
            public @NonNull List<FieldSig> resolveHere(String simpleName) {
                if (!simpleName.equals(importedSimpleName)) {
                    return Collections.emptyList();
                }
                if (result == null) {
                    result = JavaResolvers.getMemberFieldResolver(containerType, accessPackageName, null, simpleName)
                                          .resolveHere(simpleName);
                }
                return result;
            }

            @Override
            public String toString() {
                return "static methods w/ name " + importedSimpleName + " of " + containerType;
            }
        };
    }

    /** Static classes with a given name. */
    static NameResolver<JClassType> staticImportClassResolver(JClassType containerType, @NonNull String accessPackageName, String importedSimpleName) {
        return new NameResolver<JClassType>() {
            List<JClassType> result;

            @Override
            public @NonNull List<JClassType> resolveHere(String simpleName) {
                if (!simpleName.equals(importedSimpleName)) {
                    return Collections.emptyList();
                }

                if (result == null) {
                    List<JClassSymbol> found = JavaResolvers.getMemberClassResolver(containerType.getSymbol(), accessPackageName, null, simpleName)
                                                            .resolveHere(simpleName);
                    result = CollectionUtil.map(found, JavaResolvers::staticMemberType);
                }
                return result;
            }

            @Override
            public String toString() {
                return "static classes w/ name " + importedSimpleName + " of " + containerType;
            }
        };
    }

    static NameResolver<JMethodSig> staticImportOnDemandMethodResolver(JClassType container, @NonNull String accessPackageName) {
        assert accessPackageName != null;
        return new NameResolver<JMethodSig>() {
            @Override
            public @NonNull List<JMethodSig> resolveHere(String simpleName) {
                return container.streamMethods(
                    it -> Modifier.isStatic(it.getModifiers())
                        && it.nameEquals(simpleName)
                        && canBeImportedIn(accessPackageName, it)
                ).collect(OverloadSet.collectMostSpecific(container)); // remove overridden, hidden methods
            }

            @Override
            public String toString() {
                return "all static methods of " + container;
            }
        };
    }

    /**
     * Static member classes of the container, with any name. These are
     * looked up lazily, as the container may be declared in the current
     * compilation unit, and its supertypes may not have been disambiguated
     * yet when the import is processed (#4436).
     */
    static NameResolver<JClassType> staticImportOnDemandClassResolver(JClassSymbol container, @NonNull String accessPackageName) {
        return new NameResolver<JClassType>() {
            @Override
            public @NonNull List<JClassType> resolveHere(String simpleName) {
                List<JClassSymbol> found = getMemberClassResolver(container, accessPackageName, null, simpleName).resolveHere(simpleName);
                return CollectionUtil.map(importableStaticMembers(found, Function.identity(), accessPackageName), JavaResolvers::staticMemberType);
            }

            @Override
            public String toString() {
                return "all static classes of " + container;
            }
        };
    }

    /** Static fields of the container, with any name. */
    static NameResolver<FieldSig> staticImportOnDemandFieldResolver(JClassType container, @NonNull String accessPackageName) {
        return new NameResolver<FieldSig>() {
            @Override
            public @NonNull List<FieldSig> resolveHere(String simpleName) {
                List<FieldSig> found = getMemberFieldResolver(container, accessPackageName, null, simpleName).resolveHere(simpleName);
                return importableStaticMembers(found, FieldSig::getSymbol, accessPackageName);
            }

            @Override
            public String toString() {
                return "all static fields of " + container;
            }
        };
    }

    /**
     * The type of a static member class. This does not depend on the
     * parameterization of the type it is a member of, so it is the same
     * whether the member is inherited or not.
     */
    private static JClassType staticMemberType(JClassSymbol member) {
        return (JClassType) member.getTypeSystem().declaration(member);
    }

    // Members that are hidden by a non-static or inaccessible member are not
    // returned by the member resolvers, so filtering them afterwards gives the
    // same result as filtering them during the hierarchy walk.
    private static <S> List<S> importableStaticMembers(List<S> members, Function<? super S, ? extends JAccessibleElementSymbol> symbolGetter, String accessPackageName) {
        if (members.isEmpty()) {
            return members;
        }
        return members.stream().filter(m -> {
            JAccessibleElementSymbol sym = symbolGetter.apply(m);
            return Modifier.isStatic(sym.getModifiers()) && canBeImportedIn(accessPackageName, sym);
        }).collect(Collectors.toList());
    }

    private static final ShadowChainBuilder<JClassSymbol, ScopeInfo> CLASS_SYMBOLS = new ShadowChainBuilder<JClassSymbol, ScopeInfo>() {
        @Override
        public String getSimpleName(JClassSymbol sym) {
            return sym.getSimpleName();
        }
    };

    /**
     * Resolvers for the member types and fields inherited by the given type.
     * The hierarchy is walked on first use, as it needs the supertypes of
     * the type to be disambiguated. That way the symbol table of the body
     * of a type can be built before its header is disambiguated (#4436).
     *
     * <p>We can't process methods that way, because there may be duplicates
     * and the equals of {@link JMethodSymbol} is not reliable for now (cannot
     * differentiate overloads). But also, usually a subset of methods is used
     * in a subclass, and it's ok performance-wise to process them on-demand.
     *
     * <p>The supertypes of the type cannot be built while some of their
     * type arguments are being disambiguated, as tested by {@code supertypesPending}.
     * Until then, member types are looked up by symbol, and the walk is not
     * performed, so that no wrong supertype is cached (#4436).
     */
    static Pair<NameResolver<JTypeMirror>, NameResolver<JVariableSig>> inheritedMembersResolvers(JClassType t, BooleanSupplier supertypesPending) {
        class LazyWalk {
            Pair<NameResolver<JTypeMirror>, NameResolver<JVariableSig>> result;

            /** Returns null if the supertypes cannot be built yet. */
            @Nullable Pair<NameResolver<JTypeMirror>, NameResolver<JVariableSig>> get() {
                if (result == null) {
                    if (supertypesPending.getAsBoolean()) {
                        return null;
                    }
                    Pair<ShadowChainBuilder<JTypeMirror, ?>.ResolverBuilder, ShadowChainBuilder<JVariableSig, ?>.ResolverBuilder> builders =
                        hidingWalkResolvers(t, t, t.getSymbol().getPackageName(), true, /* onlyStatic: */false, DIRECT_STRICT_SUPERTYPES);
                    result = Pair.of(builders.getLeft().build(), builders.getRight().build());
                }
                return result;
            }
        }

        LazyWalk walk = new LazyWalk();
        NameResolver<JTypeMirror> classesBySymbol = inheritedClassesBySymbol(t.getSymbol());
        Supplier<NameResolver<JTypeMirror>> classes = () -> {
            Pair<NameResolver<JTypeMirror>, NameResolver<JVariableSig>> resolvers = walk.get();
            return resolvers == null ? classesBySymbol : resolvers.getLeft();
        };
        Supplier<NameResolver<JVariableSig>> fields = () -> {
            Pair<NameResolver<JTypeMirror>, NameResolver<JVariableSig>> resolvers = walk.get();
            // Fields are not needed to disambiguate type headers, which is
            // the only time the supertypes may be pending.
            return resolvers == null ? CoreResolvers.emptyResolver() : resolvers.getRight();
        };
        return Pair.of(lazyResolver(classes, () -> "inherited classes of " + t),
                       lazyResolver(fields, () -> "inherited fields of " + t));
    }

    /**
     * Member classes inherited by the given class, looked up by walking its
     * hierarchy by symbol. This is only used while the supertypes of the class
     * cannot be built as types. The types returned then do not take into account
     * the parameterization of the supertypes, which only matters for inner
     * (non-static) classes.
     */
    private static NameResolver<JTypeMirror> inheritedClassesBySymbol(JClassSymbol c) {
        return new NameResolver<JTypeMirror>() {
            @Override
            public @NonNull List<JTypeMirror> resolveHere(String simpleName) {
                // a set, as a class may be inherited through several paths
                Set<JClassSymbol> found = new LinkedHashSet<>();
                for (JClassSymbol sup : directSuperclassSymbols(c)) {
                    found.addAll(getMemberClassResolver(sup, c.getPackageName(), c, simpleName).resolveHere(simpleName));
                }
                return CollectionUtil.map(found, JavaResolvers::staticMemberType);
            }

            @Override
            public String toString() {
                return "inherited classes of " + c + " (by symbol)";
            }
        };
    }

    private static <S> NameResolver<S> lazyResolver(Supplier<NameResolver<S>> resolver, Supplier<String> description) {
        return new NameResolver<S>() {
            @Override
            public @NonNull List<S> resolveHere(String simpleName) {
                return resolver.get().resolveHere(simpleName);
            }

            @Override
            public @Nullable S resolveFirst(String simpleName) {
                return resolver.get().resolveFirst(simpleName);
            }

            @Override
            public String toString() {
                // Don't trigger the walk. The description is lazy too, as printing
                // the type may need the bounds of its type parameters.
                return description.get();
            }
        };
    }

    private static Pair<ShadowChainBuilder<JTypeMirror, ?>.ResolverBuilder, ShadowChainBuilder<JVariableSig, ?>.ResolverBuilder> hidingWalkResolvers(JClassType t,
                                                                                                                                                     @Nullable JClassType accessType,
                                                                                                                                                     @NonNull String accessPackageName,
                                                                                                                                                     boolean accessIsSubtypeOfOwner,
                                                                                                                                                     boolean onlyStatic,
                                                                                                                                                     SuperTypesEnumerator enumerator) {
        JClassSymbol nestRoot = accessType == null ? null : accessType.getSymbol().getNestRoot();

        ShadowChainBuilder<JVariableSig, ?>.ResolverBuilder fields = SymTableFactory.VARS.new ResolverBuilder();
        ShadowChainBuilder<JTypeMirror, ?>.ResolverBuilder types = SymTableFactory.TYPES.new ResolverBuilder();

        Predicate<JVariableSig> isFieldAccessible =
            s -> filterStatic(onlyStatic, s.getSymbol())
                && isAccessibleIn(nestRoot, accessPackageName, (JFieldSymbol) s.getSymbol(), accessIsSubtypeOfOwner);
        Predicate<JClassType> isTypeAccessible =
            s -> filterStatic(onlyStatic, s.getSymbol())
                && isAccessibleIn(nestRoot, accessPackageName, s.getSymbol(), accessIsSubtypeOfOwner);

        for (JClassType next : enumerator.iterable(t)) {
            walkSelf(next, isFieldAccessible, isTypeAccessible, fields, types, HashTreePSet.empty(), HashTreePSet.empty());
        }

        return Pair.of(types, fields);
    }

    private static boolean filterStatic(boolean onlyStatic, JElementSymbol symbol) {
        return !onlyStatic || Modifier.isStatic(((JAccessibleElementSymbol) symbol).getModifiers());
    }

    private static void walkSelf(JClassType t,
                                 Predicate<? super JVariableSig> isFieldAccessible,
                                 Predicate<? super JClassType> isTypeAccessible,
                                 ShadowChainBuilder<JVariableSig, ?>.ResolverBuilder fields,
                                 ShadowChainBuilder<JTypeMirror, ?>.ResolverBuilder types,
                                 // persistent because may change in every path of the recursion
                                 final PSet<String> hiddenFields,
                                 final PSet<String> hiddenTypes) {

        // Note that it is possible that this process recurses several
        // times into the same interface (if it is reachable from several paths)
        // This is because the set of hidden declarations depends on the
        // full path, and may be different each time.
        // Profiling shows that this doesn't occur very often, and adding
        // a recursion guard is counter-productive performance-wise

        PSet<String> hiddenTypesInSup = processDeclarations(types, hiddenTypes, isTypeAccessible, t.getDeclaredClasses());
        PSet<String> hiddenFieldsInSup = processDeclarations(fields, hiddenFields, isFieldAccessible, t.getDeclaredFields());

        // depth first
        for (JClassType next : DIRECT_STRICT_SUPERTYPES.iterable(t)) {
            walkSelf(next, isFieldAccessible, isTypeAccessible, fields, types, hiddenFieldsInSup, hiddenTypesInSup);
        }
    }

    private static <S> PSet<String> processDeclarations(
        ShadowChainBuilder<? super S, ?>.ResolverBuilder builder,
        PSet<String> hidden,
        Predicate<? super S> isAccessible,
        List<? extends S> syms
    ) {
        for (S inner : syms) {
            String simpleName = builder.getSimpleName(inner);
            if (hidden.contains(simpleName)) {
                continue;
            }

            hidden = hidden.plus(simpleName);

            if (isAccessible.test(inner)) {
                builder.appendWithoutDuplicate(inner);
            }
        }
        return hidden;
    }

    /**
     * Returns true if a method of the given type or of one of its supertypes
     * is a member of that type, which accessibility alone does not decide
     * (JLS 8.2, 8.4.8, 9.4.1). Private methods of supertypes are not inherited.
     * A package-private method is not inherited by a subclass in another package,
     * and the classes below that one cannot inherit it either. Static interface
     * methods are members only of the interface that declares them. An interface
     * has only the public methods of its supertypes, so the protected methods of
     * Object are not members of an interface (JLS 9.2).
     *
     * @param method A method of the given type or of one of its supertypes
     * @param type   The type whose members are searched. If it is not a class
     *               symbol, only the rule for static interface methods applies.
     */
    public static boolean isMemberMethod(JMethodSymbol method, @Nullable JTypeDeclSymbol type) {
        JClassSymbol owner = method.getEnclosingClass();
        if (owner.equals(type)) {
            return true;
        } else if (method.isStatic() && owner.isInterface()) {
            return false;
        } else if (!(type instanceof JClassSymbol)) {
            return true;
        }
        int mods = method.getModifiers();
        if (type.isInterface()) {
            return Modifier.isPublic(mods);
        } else if (Modifier.isPublic(mods) || Modifier.isProtected(mods)) {
            return true;
        } else if (Modifier.isPrivate(mods)) {
            return false;
        }
        String pack = owner.getPackageName();
        for (JClassSymbol c = (JClassSymbol) type; c != null && !c.equals(owner); c = c.getSuperclass()) {
            if (!c.getPackageName().equals(pack)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns true if a method of a component of an intersection type is a
     * member of the intersection. Its members are those of a notional class
     * that extends the class component and implements the interface components,
     * or of a notional interface if the class component is Object (JLS 4.9).
     * Neither inherits private methods or static interface methods, even if a
     * component declares them, and the notional interface has only public members.
     *
     * @param method     A method of a component of the intersection or of one of their supertypes
     * @param classBound The class component of the intersection, null if it is Object
     */
    public static boolean isIntersectionMemberMethod(JMethodSymbol method, @Nullable JTypeDeclSymbol classBound) {
        int mods = method.getModifiers();
        boolean staticInterfaceMethod = method.isStatic() && method.getEnclosingClass().isInterface();
        if (Modifier.isPrivate(mods) || staticInterfaceMethod) {
            return false;
        } else if (classBound == null) {
            return Modifier.isPublic(mods);
        }
        return isMemberMethod(method, classBound);
    }

    /**
     * The form of an access to a method, which matters for a protected
     * method of another package (JLS 6.6.2.1).
     */
    public enum MethodAccessForm {
        /**
         * An unqualified name of an instance method, whose receiver is {@code this}
         * or {@code Outer.this}. Unqualified invocations get their candidates from
         * the symbol table, so only the method reference that
         * {@code LambdaCanBeMethodReferenceRule} builds from such a call uses it.
         */
        UNQUALIFIED,
        /** {@code super.m(..)}, {@code TypeName.super.m(..)}, {@code super::m} or {@code TypeName.super::m}. */
        SUPER,
        /** A qualifier that is an expression, a type name or a reference type. */
        QUALIFIED
    }

    /**
     * Returns true if the method is accessible from the given class, when it
     * is accessed in the given form. A protected method of another package is
     * accessible only in the body of a subclass S of the class that declares it,
     * which includes the classes nested in S (JLS 6.6.2). An instance method
     * accessed through a qualifier also needs the qualifying type to be S or a
     * subclass of S (JLS 6.6.2.1). The super forms and unqualified names do not
     * need it. If the qualifying type, or one of its superclasses below the
     * declaring class, is unresolved, the qualifying type may be a subclass of S,
     * and this condition passes.
     *
     * @param method         Method to test
     * @param ctx            Innermost class that encloses the access
     * @param qualifyingType Type of the qualifier, or the type to search of a method
     *                       reference. Only used for {@link MethodAccessForm#QUALIFIED}.
     * @param form           Form of the access
     */
    public static boolean isAccessibleMethod(JMethodSymbol method, @NonNull JClassSymbol ctx,
                                             @NonNull JTypeMirror qualifyingType, MethodAccessForm form) {
        if (!isProtectedOfAnotherPackage(method, ctx)) {
            return isAccessibleIgnoringProtected(method, ctx);
        }
        JClassSymbol owner = method.getEnclosingClass();
        for (JClassSymbol c = ctx; c != null; c = c.getEnclosingClass()) {
            // the members of an interface nested in S are in the body of S, but the
            // interface itself is not a subclass, so the search goes on outwards
            if (!c.isInterface() && isSubclass(c, owner)
                && (method.isStatic() || form != MethodAccessForm.QUALIFIED || mayBeSubtype(qualifyingType, c, owner))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the constructor is accessible from the given class. Outside
     * its package, a protected constructor is accessible only through the creation
     * of an anonymous class, or through {@code super(..)}, which does not use this
     * method (JLS 6.6.2.2). It is not accessible through {@code new C(..)},
     * {@code outer.new C(..)} or {@code C::new}.
     *
     * @param ctor      Constructor to test
     * @param ctx       Innermost class that encloses the access, or the anonymous class
     * @param anonymous Whether the constructor is invoked to create an anonymous class
     */
    public static boolean isAccessibleConstructor(JExecutableSymbol ctor, @NonNull JClassSymbol ctx, boolean anonymous) {
        return isProtectedOfAnotherPackage(ctor, ctx) ? anonymous : isAccessibleIgnoringProtected(ctor, ctx);
    }

    private static boolean isProtectedOfAnotherPackage(JExecutableSymbol sym, JClassSymbol ctx) {
        int mods = sym.getModifiers();
        return Modifier.isProtected(mods) && !Modifier.isPublic(mods)
            && !sym.getPackageName().equals(ctx.getPackageName());
    }

    // The checks of TypeOps.isAccessible for the other members. Unlike isAccessibleIn,
    // they do not fail on conflicting access modifiers, which only invalid code has.
    private static boolean isAccessibleIgnoringProtected(JExecutableSymbol sym, JClassSymbol ctx) {
        int mods = sym.getModifiers();
        if (Modifier.isPublic(mods)) {
            return true;
        } else if (Modifier.isPrivate(mods)) {
            return ctx.getNestRoot().equals(sym.getEnclosingClass().getNestRoot());
        }
        return ctx.getPackageName().equals(sym.getPackageName());
    }

    // The method is a member of the qualifying type, so the class that declares it
    // is that type or one of its superclasses. If a class below the declaring class is
    // unresolved, the qualifying type may still be a subclass of c. This happens
    // for the protected methods of Object, which unresolved classes have.
    private static boolean mayBeSubtype(JTypeMirror qualifyingType, JClassSymbol c, JClassSymbol owner) {
        if (qualifyingType.getAsSuper(c) != null) {
            return true;
        }
        JTypeDeclSymbol sym = qualifyingType.getErasure().getSymbol();
        for (JClassSymbol s = sym instanceof JClassSymbol ? (JClassSymbol) sym : null;
             s != null && !s.equals(owner);
             s = s.getSuperclass()) {
            if (s.isUnresolved()) {
                return true;
            }
        }
        return false;
    }

    /**
     * A general-purpose accessibility check, which can be used if you
     * know in advance whether the context is a supertype of the class
     * (ie, whether the sym is accessible if "protected").
     *
     * @param nestRoot Root enclosing type for the context of the reference
     * @param sym      Symbol to test
     */
    public static boolean isAccessibleIn(@NonNull JClassSymbol nestRoot,
                                         JAccessibleElementSymbol sym,
                                         boolean isOwnerASupertypeOfContext) {
        return isAccessibleIn(nestRoot, nestRoot.getPackageName(), sym, isOwnerASupertypeOfContext);
    }

    /**
     * Whether the given sym is accessible in some type T, given
     * the 'nestRoot' of T, and whether T is a subtype of the class
     * declaring 'sym'. This is a general purpose accessibility check,
     * albeit a bit low-level (but only needs subtyping to be computed once).
     */
    private static boolean isAccessibleIn(@Nullable JClassSymbol nestRoot,
                                          @NonNull String packageName,
                                          JAccessibleElementSymbol sym,
                                          boolean isOwnerASupertypeOfContext) {
        int modifiers = sym.getModifiers() & (Modifier.PUBLIC | Modifier.PROTECTED | Modifier.PRIVATE);

        switch (modifiers) {
        case Modifier.PUBLIC:
            return true;
        case Modifier.PRIVATE:
            return nestRoot != null && nestRoot.equals(sym.getEnclosingClass().getNestRoot());
        case Modifier.PROTECTED:
            if (isOwnerASupertypeOfContext) {
                return true;
            }
            // fallthrough
        case 0:
            return sym.getPackageName().equals(packageName);
        default:
            // TODO this is reachable for invalid declarations, like a private field of an interface
            throw AssertionUtil.shouldNotReachHere("private field of an interface? " + sym + ", modifiers: " + Modifier.toString(sym.getModifiers()));
        }
    }


    /**
     * Produce a name resolver that resolves member classes with the
     * given name declared or inherited by the given class. Each access
     * may perform a hierarchy traversal, but this handles hidden and
     * ambiguous declarations nicely.
     *
     * <p>This returns symbols and not types, because the hierarchy is
     * walked using symbols only. That way this can be used while the
     * supertypes of the class are being disambiguated (see #4436).
     *
     * @param c      Class to search
     * @param access Context of where the declaration is referenced
     * @param name   Name of the class to find
     */
    public static NameResolver<JClassSymbol> getMemberClassResolver(JClassSymbol c, @NonNull String accessPackageName, @Nullable JClassSymbol access, String name) {
        return getNamedMemberResolver(c, JavaResolvers::directSuperclassSymbols, access, accessPackageName, JClassSymbol::getDeclaredClass, name, Function.identity(), CLASS_SYMBOLS);
    }

    public static NameResolver<FieldSig> getMemberFieldResolver(JClassType c, @NonNull String accessPackageName, @Nullable JClassSymbol access, String name) {
        return getNamedMemberResolver(c, DIRECT_STRICT_SUPERTYPES::iterable, access, accessPackageName, JClassType::getDeclaredField, name, FieldSig::getSymbol, SymTableFactory.VARS);
    }

    private static List<JClassSymbol> directSuperclassSymbols(JClassSymbol c) {
        return CollectionUtil.concatView(listOfNotNull(c.getSuperclass()), c.getSuperInterfaces());
    }

    private static <C, S> NameResolver<S> getNamedMemberResolver(C c,
                                                                 Function<? super C, ? extends Iterable<? extends C>> directSupertypes,
                                                                 @Nullable JClassSymbol access,
                                                                 @NonNull String accessPackageName,
                                                                 BiFunction<? super C, String, ? extends S> getter,
                                                                 String name,
                                                                 Function<? super S, ? extends JAccessibleElementSymbol> symbolGetter,
                                                                 ShadowChainBuilder<? super S, ?> classes) {
        S found = getter.apply(c, name);
        if (found != null) {
            // fast path, doesn't need to check accessibility, etc
            return CoreResolvers.singleton(name, found);
        }

        JClassSymbol nestRoot = access == null ? null : access.getNestRoot();
        Predicate<S> isAccessible = s -> {
            JAccessibleElementSymbol sym = symbolGetter.apply(s);
            return isAccessibleIn(nestRoot, accessPackageName, sym, isSubclass(access, sym.getEnclosingClass()));
        };

        @SuppressWarnings("unchecked")
        ShadowChainBuilder<S, ?>.ResolverBuilder builder = (ShadowChainBuilder<S, ?>.ResolverBuilder) classes.new ResolverBuilder();

        for (C next : directSupertypes.apply(c)) {
            walkForSingleName(next, directSupertypes, isAccessible, name, getter, builder, HashTreePSet.empty());
        }

        return builder.build();
    }

    // Only used to check access to protected members. Those are always
    // declared in classes, not interfaces, so we can ignore interfaces.
    // This works on symbols, so that it can be used while the supertypes
    // of the access class are being disambiguated.
    private static boolean isSubclass(JClassSymbol sub, JClassSymbol sup) {
        return sub != null && InternalApiBridge.isSubClassOfNoInterface(sub, sup);
    }

    private static <C, S> void walkForSingleName(C t,
                                                 Function<? super C, ? extends Iterable<? extends C>> directSupertypes,
                                                 Predicate<? super S> isAccessible,
                                                 String name,
                                                 BiFunction<? super C, String, ? extends S> getter,
                                                 ShadowChainBuilder<? super S, ?>.ResolverBuilder builder,
                                                 final PSet<String> hidden) {

        PSet<String> hiddenInSup = processDeclarations(builder, hidden, isAccessible, listOfNotNull(getter.apply(t, name)));

        if (!hiddenInSup.isEmpty()) {
            // found it in this branch
            // in this method the hidden set is either empty or one element only
            return;
        }

        // depth first
        for (C next : directSupertypes.apply(t)) {
            walkForSingleName(next, directSupertypes, isAccessible, name, getter, builder, hiddenInSup);
        }
    }

}
