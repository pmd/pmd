/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.checkerframework.checker.nullness.qual.Nullable;

import net.sourceforge.pmd.lang.java.ast.ASTArrayAccess;
import net.sourceforge.pmd.lang.java.ast.ASTArrayAllocation;
import net.sourceforge.pmd.lang.java.ast.ASTArrayInitializer;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.java.ast.ASTCastExpression;
import net.sourceforge.pmd.lang.java.ast.ASTConditionalExpression;
import net.sourceforge.pmd.lang.java.ast.ASTConstructorCall;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTForeachStatement;
import net.sourceforge.pmd.lang.java.ast.ASTList;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTReturnStatement;
import net.sourceforge.pmd.lang.java.ast.ASTSwitchExpression;
import net.sourceforge.pmd.lang.java.ast.InvocationNode;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass.AssignmentEntry;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass.DataflowResult;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass.ReachingDefinitionSet;
import net.sourceforge.pmd.lang.java.symbols.JClassSymbol;
import net.sourceforge.pmd.lang.java.symbols.JVariableSymbol;
import net.sourceforge.pmd.lang.java.types.JArrayType;
import net.sourceforge.pmd.lang.java.types.JClassType;
import net.sourceforge.pmd.lang.java.types.JMethodSig;
import net.sourceforge.pmd.lang.java.types.JTypeMirror;
import net.sourceforge.pmd.lang.java.types.JTypeVar;
import net.sourceforge.pmd.lang.java.types.JWildcardType;
import net.sourceforge.pmd.lang.java.types.OverloadSelectionResult;
import net.sourceforge.pmd.lang.java.types.Substitution;
import net.sourceforge.pmd.lang.java.types.TypeOps;

/** Traces field stores back to array parameters at method or constructor entry. */
final class StoredArrayParameterAnalysis {
    // Nonnegative edges are positions in a class's type argument list.
    private static final int ARRAY_ELEMENT = -1;

    private final DataflowResult dataflow;
    private final Set<ASTMethodDeclaration> visitingHelpers = new HashSet<>();

    StoredArrayParameterAnalysis(DataflowResult dataflow) {
        this.dataflow = dataflow;
    }

    Set<JVariableSymbol> storedParameters(ASTExpression rhs, Set<JVariableSymbol> parameters) {
        Map<JVariableSymbol, Origins> entries = new HashMap<>();
        for (JVariableSymbol parameter : parameters) {
            Origins value = new Origins();
            value.roots.add(parameter);
            entries.put(parameter, value);
        }
        return new Frame(entries).of(rhs).roots;
    }

    /** A trie of access paths. Each node records all entry symbols at that position. */
    private static final class Origins {
        private static final Origins EMPTY = new Origins();

        private final Set<JVariableSymbol> roots = new HashSet<>();
        private final Map<Integer, Origins> children = new HashMap<>();
        // Broad and raw types can hide the slots that are available again after a cast.
        private final Map<JTypeMirror, Origins> erasedViews = new HashMap<>();

        boolean isEmpty() {
            return roots.isEmpty() && children.isEmpty() && erasedViews.isEmpty();
        }

        Origins at(int step) {
            return children.getOrDefault(step, EMPTY);
        }

        void include(int step, Origins value) {
            if (!value.isEmpty()) {
                children.computeIfAbsent(step, unused -> new Origins()).add(value);
            }
        }

        void add(Origins other) {
            roots.addAll(other.roots);
            other.children.forEach(this::include);
            other.erasedViews.forEach(this::includeErasedView);
        }

        void includeErasedView(JTypeMirror type, Origins value) {
            if (!value.children.isEmpty()) {
                Origins view = erasedViews.computeIfAbsent(type, unused -> new Origins());
                value.children.forEach(view::include);
            }
        }

        Origins withoutChildren() {
            Origins result = new Origins();
            result.roots.addAll(roots);
            erasedViews.forEach(result::includeErasedView);
            return result;
        }
    }

    private final class Frame {
        private final Map<JVariableSymbol, Origins> entries;
        private final Set<ASTExpression> visiting = new HashSet<>();
        private final Map<ASTExpression, Origins> memo = new HashMap<>();
        private int cycles;

        Frame(Map<JVariableSymbol, Origins> entries) {
            this.entries = entries;
        }

        Origins of(@Nullable ASTExpression expr) {
            if (expr == null || expr.getTypeMirror().isPrimitive()) {
                return Origins.EMPTY;
            }
            Origins cached = memo.get(expr);
            if (cached != null) {
                return cached;
            }
            if (!visiting.add(expr)) {
                cycles++;
                return Origins.EMPTY;
            }
            try {
                int before = cycles;
                Origins result = evaluate(expr);
                // A cut back edge depends on which definitions are already on the stack.
                if (cycles == before) {
                    memo.put(expr, result);
                }
                return result;
            } finally {
                visiting.remove(expr);
            }
        }

        private Origins evaluate(ASTExpression expr) {
            Origins result = new Origins();
            if (expr instanceof ASTNamedReferenceExpr) {
                return fromReference((ASTNamedReferenceExpr) expr);
            } else if (expr instanceof ASTCastExpression) {
                addBranch(result, ((ASTCastExpression) expr).getOperand(), expr.getTypeMirror());
                return compatibleWith(result, expr.getTypeMirror());
            } else if (expr instanceof ASTAssignmentExpression) {
                addBranch(result, ((ASTAssignmentExpression) expr).getRightOperand(), expr.getTypeMirror());
            } else if (expr instanceof ASTConditionalExpression) {
                ASTConditionalExpression cond = (ASTConditionalExpression) expr;
                Object constant = cond.getCondition().getConstValue();
                if (!Boolean.FALSE.equals(constant)) {
                    addBranch(result, cond.getThenBranch(), expr.getTypeMirror());
                }
                if (!Boolean.TRUE.equals(constant)) {
                    addBranch(result, cond.getElseBranch(), expr.getTypeMirror());
                }
            } else if (expr instanceof ASTSwitchExpression) {
                for (ASTExpression branch : ((ASTSwitchExpression) expr).getYieldExpressions()) {
                    addBranch(result, branch, expr.getTypeMirror());
                }
            } else if (expr instanceof ASTArrayAccess) {
                return of(((ASTArrayAccess) expr).getQualifier()).at(ARRAY_ELEMENT);
            } else if (expr instanceof ASTArrayAllocation) {
                return of(((ASTArrayAllocation) expr).getArrayInitializer());
            } else if (expr instanceof ASTArrayInitializer) {
                JTypeMirror component = expr.getTypeMirror() instanceof JArrayType
                    ? ((JArrayType) expr.getTypeMirror()).getComponentType() : null;
                for (ASTExpression element : (ASTArrayInitializer) expr) {
                    result.include(ARRAY_ELEMENT, asType(of(element), element.getTypeMirror(), component));
                }
            } else if (expr instanceof ASTMethodCall || expr instanceof ASTConstructorCall) {
                return call((InvocationNode) expr);
            }
            return result;
        }

        private Origins fromReference(ASTNamedReferenceExpr ref) {
            Origins result = new Origins();
            JVariableSymbol symbol = ref.getReferencedSym();
            if (symbol == null || symbol.isField()) {
                return result;
            }
            Origins entry = entries.getOrDefault(symbol, Origins.EMPTY);
            ReachingDefinitionSet defs = dataflow.getReachingDefinitions(ref);
            if (defs.isNotFullyKnown()) {
                result.add(entry);
            }
            for (AssignmentEntry def : defs.getReaching()) {
                if (def.isBlankDeclaration() && def.isForeachVar()) {
                    ASTExpression iterable = def.getVarId().ancestors(ASTForeachStatement.class)
                                                .firstOrThrow().getIterableExpr();
                    if (iterable.getTypeMirror().isArray()) {
                        result.add(of(iterable).at(ARRAY_ELEMENT));
                    } else {
                        JTypeMirror type = iterable.getTypeMirror();
                        JClassSymbol iterableSymbol = type.getTypeSystem().getClassSymbol(Iterable.class);
                        result.add(asType(of(iterable), type, type.getAsSuper(iterableSymbol)).at(0));
                    }
                } else if (def.isBlankDeclaration()) {
                    result.add(entry);
                } else {
                    ASTExpression rhs = def.getRhsAsExpression();
                    if (rhs != null) {
                        result.add(asType(of(rhs), rhs.getTypeMirror(), ref.getTypeMirror()));
                    }
                }
            }
            return result;
        }

        private void addBranch(Origins result, ASTExpression branch, JTypeMirror target) {
            result.add(asType(of(branch), branch.getTypeMirror(), target));
        }

        private Origins call(InvocationNode invocation) {
            ASTExpression receiver = null;
            ASTMethodDeclaration helper = null;
            if (invocation instanceof ASTMethodCall) {
                ASTMethodCall method = (ASTMethodCall) invocation;
                receiver = method.getQualifier();
                ASTExpression original = ArrayRuleUtil.shallowCopySource(method);
                if (original != null) {
                    Origins copy = new Origins();
                    copy.include(ARRAY_ELEMENT, of(original).at(ARRAY_ELEMENT));
                    return copy;
                }
                helper = ArrayRuleUtil.getSummarizableHelper(method, method.getEnclosingType().getSymbol());
            }
            OverloadSelectionResult overload = invocation.getOverloadSelectionInfo();
            if (overload.isFailed()) {
                return Origins.EMPTY;
            }
            JMethodSig resolved = overload.getMethodType();
            JMethodSig signature = resolved.getSymbol().getGenericSignature();
            List<Origins> arguments = argumentValues(invocation, resolved);
            if (helper != null) {
                return fromHelper(helper, signature, resolved, arguments);
            }

            Map<JTypeVar, Origins> variables = new HashMap<>();
            if (receiver != null && signature.getSymbol().hasReceiver()) {
                collect(signature.getDeclaringType(), asType(of(receiver), receiver.getTypeMirror(),
                                                             resolved.getDeclaringType()), variables);
            }
            for (int i = 0; i < arguments.size(); i++) {
                collect(signature.ithFormalParam(i, false), arguments.get(i), variables);
            }
            return compatibleWith(instantiate(signature.getReturnType(), variables), resolved.getReturnType());
        }

        private List<Origins> argumentValues(InvocationNode call, JMethodSig signature) {
            List<Origins> values = new ArrayList<>();
            for (int i = 0; i < signature.getArity(); i++) {
                values.add(new Origins());
            }
            boolean varargs = call.getOverloadSelectionInfo().isVarargsCall();
            for (int i = 0; i < ASTList.sizeOrZero(call.getArguments()); i++) {
                ASTExpression arg = call.getArguments().get(i);
                Origins value = asType(of(arg), arg.getTypeMirror(), signature.ithFormalParam(i, varargs));
                if (varargs && i >= values.size() - 1) {
                    values.get(values.size() - 1).include(ARRAY_ELEMENT, value);
                } else {
                    values.set(i, value);
                }
            }
            return values;
        }

        private Origins fromHelper(ASTMethodDeclaration helper, JMethodSig signature, JMethodSig resolved,
                                   List<Origins> arguments) {
            if (!visitingHelpers.add(helper)) {
                return Origins.EMPTY;
            }
            try {
                Map<JVariableSymbol, Origins> calleeEntries = new HashMap<>(entries);
                for (int i = 0; i < arguments.size(); i++) {
                    calleeEntries.put(signature.getSymbol().getFormalParameters().get(i),
                                      asType(arguments.get(i), resolved.ithFormalParam(i, false),
                                             signature.ithFormalParam(i, false)));
                }
                Frame callee = new Frame(calleeEntries);
                Origins returns = new Origins();
                for (ASTReturnStatement ret : helper.descendants(ASTReturnStatement.class)) {
                    if (JavaAstUtils.getReturnTarget(ret) == helper && ret.getExpr() != null) {
                        callee.addBranch(returns, ret.getExpr(), signature.getReturnType());
                    }
                }
                return compatibleWith(asType(returns, signature.getReturnType(), resolved.getReturnType()),
                                      resolved.getReturnType());
            } finally {
                visitingHelpers.remove(helper);
            }
        }
    }

    /** Translate the value's paths into the slots of the target type. */
    private static Origins asType(Origins value, JTypeMirror source, @Nullable JTypeMirror target) {
        if (value.isEmpty() || target == null) {
            return value;
        }
        JTypeMirror sourceView = upperBound(source);
        JTypeMirror targetView = upperBound(target);
        if (TypeOps.isSameType(sourceView, targetView)) {
            return value;
        }
        Origins result = value.withoutChildren();
        if (hasSlots(targetView)) {
            projectSlots(value, sourceView, targetView, result);
            value.erasedViews.forEach((erasedType, erasedValue) -> projectSlots(erasedValue, erasedType, targetView, result));
        } else {
            result.includeErasedView(sourceView, value);
        }
        return result;
    }

    private static void projectSlots(Origins value, JTypeMirror source, JTypeMirror target, Origins result) {
        if (value.children.isEmpty()) {
            return;
        }
        if (source instanceof JArrayType && target instanceof JArrayType) {
            result.include(ARRAY_ELEMENT, asType(value.at(ARRAY_ELEMENT), ((JArrayType) source).getComponentType(),
                                                ((JArrayType) target).getComponentType()));
        } else if (source instanceof JClassType && target instanceof JClassType) {
            JClassType sourceClass = (JClassType) source;
            JClassType targetClass = (JClassType) target;
            if (sourceClass.getSymbol().equals(targetClass.getSymbol())) {
                projectTypeArguments(value, sourceClass, targetClass, result);
                return;
            }
            JClassType sourceAsParent = sourceClass.getAsSuper(targetClass.getSymbol());
            if (sourceAsParent != null) {
                JClassType declaration = sourceClass.getGenericTypeDeclaration();
                Origins parent = rebind(value, declaration, declaration.getAsSuper(targetClass.getSymbol()));
                projectTypeArguments(parent, sourceAsParent, targetClass, result);
            } else {
                JClassType targetAsParent = targetClass.getAsSuper(sourceClass.getSymbol());
                if (targetAsParent != null) {
                    Origins parent = new Origins();
                    projectTypeArguments(value, sourceClass, targetAsParent, parent);
                    JClassType declaration = targetClass.getGenericTypeDeclaration();
                    result.add(rebind(parent, declaration.getAsSuper(sourceClass.getSymbol()), declaration));
                }
            }
        }
    }

    private static void projectTypeArguments(Origins value, JClassType source, JClassType target, Origins result) {
        List<JTypeMirror> sourceArgs = source.getTypeArgs();
        List<JTypeMirror> targetArgs = target.getTypeArgs();
        for (int i = 0; i < Math.min(sourceArgs.size(), targetArgs.size()); i++) {
            result.include(i, asType(value.at(i), sourceArgs.get(i), targetArgs.get(i)));
        }
    }

    private static Origins rebind(Origins value, @Nullable JClassType source, @Nullable JClassType target) {
        if (source == null || target == null) {
            return Origins.EMPTY;
        }
        Map<JTypeVar, Origins> variables = new HashMap<>();
        collect(source, value, variables);
        return instantiate(target, variables);
    }

    private static boolean hasSlots(JTypeMirror type) {
        return type instanceof JArrayType || type instanceof JClassType && !((JClassType) type).getTypeArgs().isEmpty();
    }

    private static JTypeMirror upperBound(JTypeMirror type) {
        if (type instanceof JWildcardType) {
            return upperBound(((JWildcardType) type).asUpperBound());
        } else if (type instanceof JTypeVar) {
            return upperBound(((JTypeVar) type).getUpperBound());
        }
        return type;
    }

    private static Origins compatibleWith(Origins value, JTypeMirror type) {
        if (value.isEmpty()) {
            return value;
        }
        JTypeMirror bound = upperBound(type);
        Origins result = value.withoutChildren();
        result.erasedViews.keySet().removeIf(view -> !mayShareRuntimeType(view, bound));
        result.roots.removeIf(origin -> !mayShareRuntimeType(origin.getTypeMirror(Substitution.EMPTY), bound));
        if (bound instanceof JArrayType) {
            result.include(ARRAY_ELEMENT, compatibleWith(value.at(ARRAY_ELEMENT), ((JArrayType) bound).getComponentType()));
        } else if (bound instanceof JClassType && hasSlots(bound)) {
            List<JTypeMirror> args = ((JClassType) bound).getTypeArgs();
            for (int i = 0; i < args.size(); i++) {
                result.include(i, compatibleWith(value.at(i), args.get(i)));
            }
        } else {
            value.children.forEach(result::include);
        }
        return result;
    }

    private static boolean mayShareRuntimeType(JTypeMirror origin, JTypeMirror target) {
        if (TypeOps.isUnresolved(origin) || TypeOps.isUnresolved(target)) {
            return true;
        }
        if (origin.isPrimitive() || target.isPrimitive()) {
            return TypeOps.isSameType(origin, target);
        }
        if (origin instanceof JArrayType && target instanceof JArrayType) {
            return mayShareRuntimeType(((JArrayType) origin).getComponentType(), ((JArrayType) target).getComponentType());
        }
        if (origin.getErasure().isConvertibleTo(target.getErasure()).somehow()
            || target.getErasure().isConvertibleTo(origin.getErasure()).somehow()) {
            return true;
        }
        if (origin instanceof JClassType && target instanceof JClassType) {
            JClassSymbol from = ((JClassType) origin).getSymbol();
            JClassSymbol to = ((JClassType) target).getSymbol();
            return (from.isInterface() || to.isInterface()) && !from.isFinal() && !to.isFinal();
        }
        // Type variables and intersections may have a common implementation.
        return !origin.isArray() && !target.isArray();
    }

    /** Bind each declared input type variable to the whole subtree at its occurrence. */
    private static void collect(JTypeMirror type, Origins value, Map<JTypeVar, Origins> variables) {
        if (value.isEmpty()) {
            return;
        }
        if (type instanceof JTypeVar) {
            variables.computeIfAbsent((JTypeVar) type, unused -> new Origins()).add(value);
        } else if (type instanceof JArrayType) {
            collect(((JArrayType) type).getComponentType(), value.at(ARRAY_ELEMENT), variables);
        } else if (type instanceof JWildcardType) {
            collect(((JWildcardType) type).getBound(), value, variables);
        } else if (type instanceof JClassType) {
            List<JTypeMirror> args = ((JClassType) type).getTypeArgs();
            for (int i = 0; i < args.size(); i++) {
                collect(args.get(i), value.at(i), variables);
            }
        }
    }

    /** Place bound subtrees at the corresponding positions in the declared output type. */
    private static Origins instantiate(JTypeMirror type, Map<JTypeVar, Origins> variables) {
        if (type instanceof JTypeVar) {
            return variables.getOrDefault(type, Origins.EMPTY);
        } else if (type instanceof JWildcardType) {
            return instantiate(((JWildcardType) type).getBound(), variables);
        }
        Origins result = new Origins();
        if (type instanceof JArrayType) {
            result.include(ARRAY_ELEMENT, instantiate(((JArrayType) type).getComponentType(), variables));
        } else if (type instanceof JClassType) {
            List<JTypeMirror> args = ((JClassType) type).getTypeArgs();
            for (int i = 0; i < args.size(); i++) {
                result.include(i, instantiate(args.get(i), variables));
            }
        }
        return result;
    }
}
