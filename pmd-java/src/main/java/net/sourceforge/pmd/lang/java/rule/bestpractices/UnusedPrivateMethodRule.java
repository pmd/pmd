/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import static net.sourceforge.pmd.lang.ast.NodeStream.asInstanceOf;
import static net.sourceforge.pmd.util.CollectionUtil.listOf;
import static net.sourceforge.pmd.util.CollectionUtil.setOf;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import net.sourceforge.pmd.lang.java.ast.ASTCompilationUnit;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTMethodReference;
import net.sourceforge.pmd.lang.java.ast.MethodUsage;
import net.sourceforge.pmd.lang.java.ast.ModifierOwner.Visibility;
import net.sourceforge.pmd.lang.java.ast.internal.PrettyPrintingUtil;
import net.sourceforge.pmd.lang.java.rule.internal.AbstractIgnoredAnnotationRule;
import net.sourceforge.pmd.lang.java.rule.internal.JavaRuleUtil;
import net.sourceforge.pmd.lang.java.symbols.JExecutableSymbol;
import net.sourceforge.pmd.lang.java.types.JTypeMirror;
import net.sourceforge.pmd.lang.java.types.OverloadSelectionResult;
import net.sourceforge.pmd.lang.java.types.TypeOps;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * This rule detects private methods, that are not used and can therefore be
 * deleted.
 */
public class UnusedPrivateMethodRule extends AbstractIgnoredAnnotationRule {

    private static final Set<String> SERIALIZATION_METHODS =
        setOf("readObject", "readObjectNoData", "writeObject", "readResolve", "writeReplace");

    @Override
    protected Collection<String> defaultSuppressionAnnotations() {
        return listOf(
            "java.lang.Deprecated",
            "jakarta.annotation.PostConstruct",
            "jakarta.annotation.PreDestroy",
            "javax.annotation.PostConstruct",
            "javax.annotation.PreDestroy",
            "lombok.EqualsAndHashCode.Include"
        );
    }

    @Override
    public Object visit(ASTCompilationUnit file, Object param) {
        RuleContext ctx = (RuleContext) param;

        // this does a couple of traversals:
        // - one to find annotations that potentially reference a method
        // - one to collect candidates, that is, potentially unused methods
        // - one to walk through all possible usages of methods, and delete used methods from the set
        Set<String> methodsUsedByAnnotations = JavaRuleUtil.getMembersUsedByAnnotations(file,
            "org.junit.jupiter.params.provider.MethodSource");
        Map<JExecutableSymbol, ASTMethodDeclaration> candidates = findCandidates(file, methodsUsedByAnnotations);

        file.descendants()
            .crossFindBoundaries()
            .<MethodUsage>map(asInstanceOf(ASTMethodCall.class, ASTMethodReference.class))
            .forEach(ref -> {
                OverloadSelectionResult selectionInfo = ref.getOverloadSelectionInfo();
                JExecutableSymbol calledMethod = selectionInfo.getMethodType().getSymbol();
                if (calledMethod.isUnresolved() || selectionInfo.isFailed()) {
                    // Incomplete auxclasspath: when the called method is unresolved or
                    // overload resolution failed, the selected symbol is an
                    // arbitrary fallback and we cannot trust which overload was
                    // actually called. Treat it like an unresolved call to avoid
                    // false positives on the other overloads.
                    handleUnresolvedCall(ref, selectionInfo, candidates);
                    return;
                }
                candidates.compute(calledMethod, (sym2, reffed) -> {
                    if (reffed != null && ref.ancestors(ASTMethodDeclaration.class).first() != reffed) {
                        // remove mapping, but only if it is called from outside itself
                        return null;
                    }
                    return reffed;
                });
            });

        for (ASTMethodDeclaration unusedMethod : candidates.values()) {
            ctx.addViolation(unusedMethod, PrettyPrintingUtil.displaySignature(unusedMethod));
        }
        return null;
    }

    private static void handleUnresolvedCall(MethodUsage ref, OverloadSelectionResult selectionInfo, Map<JExecutableSymbol, ASTMethodDeclaration> candidates) {
        // If the type may be an instance of this class, then the method may be
        // a call to a private method here. In that case we whitelist all methods
        // with that name. The receiver may also be a different nestmate than
        // the class enclosing the reference, e.g. `Outer::size` used inside a
        // nested class, or a sibling nested class: then only candidates
        // declared in the receiver type can be the target.
        JTypeMirror receive = selectionInfo.getTypeToSearch();
        boolean receiverUnknown = receive == null || TypeOps.isSpecialUnresolved(receive);
        boolean receiverIsEnclosingType = !receiverUnknown
                && receive.equals(ref.getEnclosingType().getTypeMirror());

        candidates.values().removeIf(it -> it.getName().equals(ref.getMethodName())
                && (receiverUnknown || receiverIsEnclosingType
                    || receive.equals(it.getEnclosingType().getTypeMirror())));
    }

    /**
     * Collect potential unused private methods and index them by their symbol.
     * We don't use {@link JExecutableSymbol#tryGetNode()} because it may return
     * null for types that are treated specially by the type inference system. For
     * instance for java.lang.String, the ASM symbol is preferred over the AST symbol.
     */
    private Map<JExecutableSymbol, ASTMethodDeclaration> findCandidates(ASTCompilationUnit file, Set<String> methodsUsedByAnnotations) {
        return file.descendants(ASTMethodDeclaration.class)
                   .crossFindBoundaries()
                   .filter(
                       it -> it.getVisibility() == Visibility.V_PRIVATE
                           && !hasIgnoredAnnotation(it)
                           && !hasExcludedName(it)
                           && !isReferencedByAnnotation(it, methodsUsedByAnnotations))
                   .collect(Collectors.toMap(
                       ASTMethodDeclaration::getSymbol,
                       m -> m
                   ));
    }


    private static boolean isReferencedByAnnotation(ASTMethodDeclaration method, Set<String> references) {
        if (method.getArity() != 0) {
            return false;
        }
        String name = method.getName();
        // JUnit MethodSource uses binary class names, including '$' for nested classes.
        String qualifiedName = method.getEnclosingType().getBinaryName() + "#" + name;
        return references.contains(name) || references.contains(name + "()")
            || references.contains(qualifiedName) || references.contains(qualifiedName + "()");
    }

    private boolean hasExcludedName(ASTMethodDeclaration node) {
        return SERIALIZATION_METHODS.contains(node.getName());
    }
}
