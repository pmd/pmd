/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.checkerframework.checker.nullness.qual.Nullable;

import net.sourceforge.pmd.lang.java.ast.ASTArrayAccess;
import net.sourceforge.pmd.lang.java.ast.ASTArrayAllocation;
import net.sourceforge.pmd.lang.java.ast.ASTArrayInitializer;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.java.ast.ASTCastExpression;
import net.sourceforge.pmd.lang.java.ast.ASTCompilationUnit;
import net.sourceforge.pmd.lang.java.ast.ASTConditionalExpression;
import net.sourceforge.pmd.lang.java.ast.ASTConstructorCall;
import net.sourceforge.pmd.lang.java.ast.ASTExecutableDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTForeachStatement;
import net.sourceforge.pmd.lang.java.ast.ASTLambdaExpression;
import net.sourceforge.pmd.lang.java.ast.ASTList;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTReturnStatement;
import net.sourceforge.pmd.lang.java.ast.ASTSwitchExpression;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.InvocationNode;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass.AssignmentEntry;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass.DataflowResult;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass.ReachingDefinitionSet;
import net.sourceforge.pmd.lang.java.symbols.JClassSymbol;
import net.sourceforge.pmd.lang.java.symbols.JExecutableSymbol;
import net.sourceforge.pmd.lang.java.symbols.JFieldSymbol;
import net.sourceforge.pmd.lang.java.symbols.JFormalParamSymbol;
import net.sourceforge.pmd.lang.java.symbols.JMethodSymbol;
import net.sourceforge.pmd.lang.java.symbols.JVariableSymbol;
import net.sourceforge.pmd.lang.java.types.InvocationMatcher;
import net.sourceforge.pmd.lang.java.types.JArrayType;
import net.sourceforge.pmd.lang.java.types.JClassType;
import net.sourceforge.pmd.lang.java.types.JMethodSig;
import net.sourceforge.pmd.lang.java.types.JTypeMirror;
import net.sourceforge.pmd.lang.java.types.JTypeVar;
import net.sourceforge.pmd.lang.java.types.JWildcardType;
import net.sourceforge.pmd.lang.java.types.OverloadSelectionResult;
import net.sourceforge.pmd.lang.java.types.TypeOps;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;
import net.sourceforge.pmd.util.CollectionUtil;

/**
 * Follow values backwards to an array field or an incoming array parameter.
 * A path describes the selections still needed to reach the sought array.
 * For example, a list of pairs can be read through the list element and
 * then the pair's second type parameter. A null component selects any element.
 * An array type marks a shallow copy, which exposes only known nested arrays.
 *
 * <p>Each exact helper is evaluated in terms of its own parameters. Callers
 * receive each new source as it is discovered, including across recursive
 * calls. The queue drains when no new expression and path remain.
 *
 * <p>This is a may-analysis: a source is found if any reaching definition or
 * branch provides it. The analysis has these limitations:
 * <ul>
 *   <li>Heap mutation is not modelled, e.g. changes to arrays or containers.
 *   <li>Individual indexes of arrays and containers are not distinguished.
 *   <li>Methods that can be overridden or that are declared in other files are
 *       not analyzed. They are only followed if their generic signature
 *       connects an input to the result. If they take and return a {@code T[]},
 *       they are assumed to create a new array.
 *   <li>When looking for fields, only helpers in the class of the analyzed method
 *       are followed.
 * </ul>
 */
final class ArrayEscapeAnalysis {
    enum Target { PARAMETER, FIELD }

    // Repeated selections in loops can generate infinitely many paths.
    // After 64 alternatives merge positions at equal depth. Beyond 64
    // levels track all deeper selections together, including the point
    // where a series of extractions can return to a known depth.
    private static final int LIMIT = 64;
    private static final List<JTypeMirror> DEEP = Collections.nCopies(LIMIT + 1, null);

    // This method returns the given array itself, if it is large enough.
    private static final InvocationMatcher COLLECTION_TO_ARRAY = InvocationMatcher.parse("java.util.Collection#toArray(_)");

    private final DataflowResult dataflow;
    private final Target target;
    private final JClassSymbol rootClass;
    private final Deque<Runnable> work = new ArrayDeque<>();
    private final List<Search> pending = new ArrayList<>();
    private final Map<ASTMethodDeclaration, Map<List<JTypeMirror>, Search>> summaries = new HashMap<>();

    ArrayEscapeAnalysis(ASTExecutableDeclaration method, Target target) {
        this(method.getRoot(), method.getEnclosingType(), target);
    }

    ArrayEscapeAnalysis(ASTLambdaExpression lambda, Target target) {
        this(lambda.getRoot(), lambda.getEnclosingType(), target);
    }

    private ArrayEscapeAnalysis(ASTCompilationUnit root, ASTTypeDeclaration type, Target target) {
        this.target = target;
        this.dataflow = DataflowPass.getDataflowResult(root);
        this.rootClass = type.getSymbol();
    }

    Stream<ASTNamedReferenceExpr> sources(ASTExpression expr) {
        Search search = new Search();
        search.add(expr, Collections.emptyList());
        while (!work.isEmpty()) {
            work.remove().run();
        }
        // Once the queue drains, summaries need only their results. Callbacks
        // would otherwise retain earlier assignments and their entire search.
        for (Search summary : pending) {
            summary.callers.clear();
            summary.seen.clear();
            summary.complete = true;
        }
        pending.clear();
        return search.result.stream().filter(source -> {
            JTypeMirror type = source.ref.getTypeMirror();
            return type.isArray() && (target == Target.FIELD
                ? exposesArray(type, source.path)
                : source.path.isEmpty() && compatible(type, expr.getTypeMirror()));
        }).map(source -> source.ref);
    }

    private static boolean exposesArray(JTypeMirror type, List<JTypeMirror> path) {
        for (JTypeMirror selection : path) {
            if (type instanceof JArrayType) {
                type = ((JArrayType) type).getComponentType();
            }
            if (selection instanceof JArrayType && !type.isArray()) {
                return false;
            }
        }
        // An explicitly selected element may be cast from Object to an array.
        return !isScalar(type);
    }

    private static boolean compatible(JTypeMirror source, JTypeMirror result) {
        if (!(result instanceof JArrayType)) {
            return true;
        }
        return source.getErasure().isConvertibleTo(result.getErasure()).somehow()
            || result.getErasure().isConvertibleTo(source.getErasure()).somehow()
            || mayOverlap(((JArrayType) source).getComponentType(), ((JArrayType) result).getComponentType());
    }

    private static boolean mayOverlap(JTypeMirror left, JTypeMirror right) {
        if (left instanceof JArrayType && right instanceof JArrayType) {
            return mayOverlap(((JArrayType) left).getComponentType(), ((JArrayType) right).getComponentType());
        }
        if (left instanceof JClassType && right instanceof JClassType) {
            JClassSymbol a = ((JClassType) left).getSymbol();
            JClassSymbol b = ((JClassType) right).getSymbol();
            return (a.isInterface() || b.isInterface()) && !a.isFinal() && !b.isFinal();
        }
        return left instanceof JTypeVar || right instanceof JTypeVar;
    }

    private static final class Source {
        final ASTNamedReferenceExpr ref;
        final List<JTypeMirror> path;

        Source(ASTNamedReferenceExpr ref, List<JTypeMirror> path) {
            this.ref = ref;
            this.path = path;
        }
    }

    private static List<JTypeMirror> bound(Set<List<JTypeMirror>> seen, List<JTypeMirror> path) {
        if (path.size() > LIMIT) {
            return DEEP;
        }
        return seen.size() < LIMIT || seen.contains(path) ? path : Collections.nCopies(path.size(), null);
    }

    private boolean exposesContents(List<JTypeMirror> path) {
        return !path.isEmpty() || target == Target.FIELD;
    }

    private static List<JTypeMirror> tail(List<JTypeMirror> path) {
        return path.isEmpty() || path.size() > LIMIT ? path : path.subList(1, path.size());
    }

    private final class Search {
        private final Map<ASTExpression, Set<List<JTypeMirror>>> seen = new HashMap<>();
        private final List<Source> result = new ArrayList<>();
        private final List<Consumer<Source>> callers = new ArrayList<>();
        private boolean complete;

        void add(@Nullable ASTExpression expr, List<JTypeMirror> path) {
            if (expr == null) {
                return;
            }
            Set<List<JTypeMirror>> paths = seen.computeIfAbsent(expr, ignored -> new HashSet<>());
            List<JTypeMirror> selection = bound(paths, path);
            if (paths.add(selection)) {
                work.add(() -> visit(expr, selection));
                if (selection.size() > LIMIT) {
                    add(expr, Collections.nCopies(LIMIT, null));
                }
            }
        }

        private void emit(ASTNamedReferenceExpr ref, List<JTypeMirror> path) {
            Source source = new Source(ref, path);
            result.add(source);
            callers.forEach(caller -> caller.accept(source));
        }

        private void visit(ASTExpression expr, List<JTypeMirror> path) {
            JTypeMirror type = expr.getTypeMirror();
            if (isScalar(type) || target == Target.FIELD && path.isEmpty() && !mayExposeArray(type)) {
                return;
            }
            if (expr instanceof ASTNamedReferenceExpr) {
                reference((ASTNamedReferenceExpr) expr, path);
            } else if (expr instanceof ASTCastExpression) {
                add(((ASTCastExpression) expr).getOperand(), path);
            } else if (expr instanceof ASTConditionalExpression) {
                ASTConditionalExpression conditional = (ASTConditionalExpression) expr;
                Object condition = conditional.getCondition().getConstValue();
                if (!Boolean.FALSE.equals(condition)) {
                    add(conditional.getThenBranch(), path);
                }
                if (!Boolean.TRUE.equals(condition)) {
                    add(conditional.getElseBranch(), path);
                }
            } else if (expr instanceof ASTSwitchExpression) {
                for (ASTExpression yield : ((ASTSwitchExpression) expr).getYieldExpressions()) {
                    add(yield, path);
                }
            } else if (expr instanceof ASTAssignmentExpression) {
                add(((ASTAssignmentExpression) expr).getRightOperand(), path);
            } else if (expr instanceof ASTArrayAccess) {
                add(((ASTArrayAccess) expr).getQualifier(), CollectionUtil.plus(path, null));
            } else if (expr instanceof ASTArrayAllocation) {
                add(((ASTArrayAllocation) expr).getArrayInitializer(), path);
            } else if (expr instanceof ASTArrayInitializer && exposesContents(path)) {
                for (ASTExpression element : (ASTArrayInitializer) expr) {
                    add(element, tail(path));
                }
            } else if (expr instanceof ASTMethodCall) {
                method((ASTMethodCall) expr, path);
            } else if (expr instanceof ASTConstructorCall) {
                ASTConstructorCall call = (ASTConstructorCall) expr;
                genericCall(call, call.getQualifier(), path);
            }
        }

        private void reference(ASTNamedReferenceExpr expr, List<JTypeMirror> path) {
            JVariableSymbol symbol = expr.getReferencedSym();
            if (symbol instanceof JFieldSymbol) {
                emit(expr, path);
            } else if (symbol != null) {
                ReachingDefinitionSet reaching = dataflow.getReachingDefinitions(expr);
                List<AssignmentEntry> definitions = new ArrayList<>(reaching.getReaching());
                Collections.sort(definitions);
                boolean entry = reaching.isNotFullyKnown();
                for (AssignmentEntry definition : definitions) {
                    ASTExpression rhs = definition.getRhsAsExpression();
                    if (rhs != null) {
                        add(rhs, path);
                    } else if (definition.isForeachVar()) {
                        ASTExpression iterable = definition.getVarId().ancestors(ASTForeachStatement.class)
                                                           .firstOrThrow().getIterableExpr();
                        add(iterable, CollectionUtil.plus(path, null));
                    } else {
                        entry = true;
                    }
                }
                if (entry && symbol instanceof JFormalParamSymbol) {
                    emit(expr, path);
                }
            }
        }

        private void method(ASTMethodCall call, List<JTypeMirror> path) {
            ASTExpression receiver = call.getQualifier();
            String name = call.getMethodName();
            if ("clone".equals(name) && receiver != null && receiver.getTypeMirror().isArray()
                && call.getArguments().isEmpty()) {
                if (exposesContents(path)) {
                    add(receiver, path.isEmpty() ? Collections.singletonList(call.getTypeMirror()) : path);
                }
                return;
            }
            if (("copyOf".equals(name) || "copyOfRange".equals(name))
                && TypeTestUtil.isDeclaredInClass(java.util.Arrays.class, call.getMethodType())) {
                if (exposesContents(path) && !emptyCopy(call)) {
                    add(call.getArguments().get(0), path.isEmpty() ? Collections.singletonList(call.getTypeMirror()) : path);
                }
                return;
            }
            ASTMethodDeclaration helper = getSummarizableHelper(call);
            if (helper == null) {
                genericCall(call, receiver, path);
                return;
            }
            Search summary = summarize(helper, path);
            Consumer<Source> bind = source -> bindArgument(call, helper, source);
            summary.result.forEach(bind);
            if (!summary.complete) {
                summary.callers.add(bind);
            }
        }

        private void bindArgument(ASTMethodCall call, ASTMethodDeclaration helper, Source source) {
            List<JFormalParamSymbol> params = helper.getSymbol().getFormalParameters();
            int index = params.indexOf(source.ref.getReferencedSym());
            int count = call.getArguments().size();
            if (index < 0) {
                add(source.ref, source.path);
            } else if (call.getOverloadSelectionInfo().isVarargsCall() && index == params.size() - 1) {
                for (int i = index; i < count && exposesContents(source.path); i++) {
                    add(call.getArguments().get(i), tail(source.path));
                }
            } else if (index < count) {
                add(call.getArguments().get(index), source.path);
            }
        }

        private void genericCall(InvocationNode call, @Nullable ASTExpression receiver, List<JTypeMirror> path) {
            OverloadSelectionResult overload = call.getOverloadSelectionInfo();
            if (overload.isFailed()) {
                return;
            }
            JMethodSig generic = overload.getMethodType().getSymbol().getGenericSignature();
            JTypeMirror returnType = generic.getReturnType();
            // Most generic methods that take and return a T[] create a new array, e.g. ArrayUtils.clone.
            // Like Arrays.copyOf, they only expose the elements of the original array.
            boolean createsArray = returnType.isArray() && !COLLECTION_TO_ARRAY.matchesCall(call);
            JTypeMirror copied = path.isEmpty() ? call.getTypeMirror() : path.get(0);
            JTypeMirror element = returnType.isArray() ? copied : null;
            select(returnType, path, new IdentityHashMap<>(), (var, remaining) -> {
                if (createsArray && var.equals(returnType)) {
                    return;
                }
                if (receiver != null && generic.getSymbol().hasReceiver()) {
                    JTypeMirror declaring = generic.getDeclaringType();
                    JTypeMirror owner = call instanceof ASTConstructorCall
                        ? ((JClassType) declaring).getEnclosingType() : declaring;
                    input(owner, var, remaining, element, p -> add(receiver, p));
                }
                boolean varargs = overload.isVarargsCall();
                int count = ASTList.sizeOrZero(call.getArguments());
                for (int i = 0; i < count && (i < generic.getArity() || varargs); i++) {
                    ASTExpression arg = call.getArguments().get(i);
                    input(generic.ithFormalParam(i, varargs), var, remaining, element, p -> add(arg, p));
                }
            });
        }
    }

    // Resolve the selected output type variable in the declared signature.
    private void select(JTypeMirror type, List<JTypeMirror> path, Map<JTypeMirror, Set<Integer>> visited,
                        BiConsumer<JTypeMirror, List<JTypeMirror>> use) {
        // A projected supertype like Pair<X, X> shares subtrees. Within one call
        // each remaining length identifies a unique suffix of the original path.
        if (!visited.computeIfAbsent(type, ignored -> new HashSet<>()).add(path.size())) {
            return;
        }
        if (type instanceof JTypeVar) {
            use.accept(type, path);
        } else if (type instanceof JWildcardType) {
            select(((JWildcardType) type).getBound(), path, visited, use);
        } else if (type instanceof JArrayType) {
            // T[] -> T[] may pass through the whole array, as in Collection.toArray(T[]).
            if (((JArrayType) type).getElementType() instanceof JTypeVar) {
                use.accept(type, path);
            }
            if (exposesContents(path)) {
                select(((JArrayType) type).getComponentType(), tail(path), visited, use);
            }
        } else if (exposesContents(path) && type instanceof JClassType) {
            JClassType result = (JClassType) type;
            JTypeVar slot = !path.isEmpty() && path.get(0) instanceof JTypeVar ? (JTypeVar) path.get(0) : null;
            if (slot != null && slot.getSymbol() != null) {
                JClassType view = TypeOps.asOuterSuper(result, slot.getSymbol().getEnclosingClass());
                if (view != null) {
                    select(slot.subst(view.getTypeParamSubst()), tail(path), visited, use);
                    return;
                }
            }
            for (JClassType cls = result; cls != null; cls = cls.getEnclosingType()) {
                for (JTypeMirror arg : cls.getTypeArgs()) {
                    select(arg, tail(path), visited, use);
                }
            }
        }
    }

    // Follow every occurrence of the output variable in an input type.
    // The element selection is used for the elements of input arrays.
    private static void input(JTypeMirror type, JTypeMirror var, List<JTypeMirror> path,
                              @Nullable JTypeMirror element, Consumer<List<JTypeMirror>> use) {
        if (var.equals(type)) {
            use.accept(path);
        } else if (type instanceof JWildcardType) {
            input(((JWildcardType) type).getBound(), var, path, element, use);
        } else if (type instanceof JArrayType) {
            input(((JArrayType) type).getComponentType(), var, path, element, p -> use.accept(CollectionUtil.plus(p, element)));
        } else if (type instanceof JClassType) {
            JClassType cls = (JClassType) type;
            if (cls.getEnclosingType() != null) {
                input(cls.getEnclosingType(), var, path, element, use);
            }
            List<JTypeMirror> args = cls.getTypeArgs();
            List<JTypeVar> params = cls.getFormalTypeParams();
            for (int i = 0; i < args.size() && i < params.size(); i++) {
                JTypeVar slot = params.get(i);
                input(args.get(i), var, path, element, p -> use.accept(CollectionUtil.plus(p, slot)));
            }
        }
    }

    private Search summarize(ASTMethodDeclaration helper, List<JTypeMirror> path) {
        Map<List<JTypeMirror>, Search> byPath = summaries.computeIfAbsent(helper, ignored -> new HashMap<>());
        return byPath.computeIfAbsent(bound(byPath.keySet(), path), selection -> {
            Search search = new Search();
            pending.add(search);
            for (ASTReturnStatement stmt : helper.descendants(ASTReturnStatement.class)) {
                if (JavaAstUtils.getReturnTarget(stmt) == helper) {
                    search.add(stmt.getExpr(), selection);
                }
            }
            return search;
        });
    }

    private static boolean emptyCopy(ASTMethodCall call) {
        boolean range = "copyOfRange".equals(call.getMethodName());
        if (call.getArguments().size() < (range ? 3 : 2)) {
            return true;
        }
        Object start = range ? call.getArguments().get(1).getConstValue() : 0;
        Object end = call.getArguments().get(range ? 2 : 1).getConstValue();
        return start != null && start.equals(end);
    }

    private static boolean mayExposeArray(JTypeMirror type) {
        if (type instanceof JTypeVar) {
            type = type.getErasure();
        }
        if (!(type instanceof JClassType)) {
            return true;
        }
        // A generic container can expose the array even when its elements cannot.
        for (JClassType cls = (JClassType) type; cls != null; cls = cls.getEnclosingType()) {
            if (cls.isGeneric()) {
                return true;
            }
        }
        return type.isTop() || TypeOps.isUnresolved(type)
            || type.equals(type.getTypeSystem().CLONEABLE) || type.equals(type.getTypeSystem().SERIALIZABLE);
    }

    private static boolean isScalar(JTypeMirror type) {
        return type.isPrimitive()
            || type.isBoxedPrimitive()
            || TypeTestUtil.isExactlyA(String.class, type)
            || TypeTestUtil.isExactlyA(Class.class, type);
    }

    private @Nullable ASTMethodDeclaration getSummarizableHelper(ASTMethodCall call) {
        OverloadSelectionResult overload = call.getOverloadSelectionInfo();
        if (overload.isFailed()) {
            return null;
        }

        JExecutableSymbol executable = overload.getMethodType().getSymbol();
        if (!(executable instanceof JMethodSymbol)) {
            return null;
        }

        // Fields are only relevant if they belong to the analyzed class. Parameters can be
        // passed to any helper in this file, e.g. from a nested class to its outer class.
        JClassSymbol declaringClass = executable.getEnclosingClass();
        if (target == Target.FIELD && !rootClass.equals(declaringClass)) {
            return null;
        }

        int modifiers = executable.getModifiers();
        boolean exactDispatch = executable.isStatic()
            || Modifier.isPrivate(modifiers)
            || Modifier.isFinal(modifiers)
            || declaringClass.isFinal();
        if (!exactDispatch
            || target == Target.FIELD && !executable.isStatic() && !JavaAstUtils.isCallOnThisInstance(call).isTrue()) {
            return null;
        }

        ASTMethodDeclaration declaration = ((JMethodSymbol) executable).tryGetNode();
        return declaration != null && declaration.getBody() != null ? declaration : null;
    }
}
