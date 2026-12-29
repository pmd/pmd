/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.errorprone;

import java.util.List;

import net.sourceforge.pmd.lang.ast.NodeStream;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTCatchClause;
import net.sourceforge.pmd.lang.java.ast.ASTClassType;
import net.sourceforge.pmd.lang.java.ast.ASTInfixExpression;
import net.sourceforge.pmd.lang.java.ast.ASTThrowStatement;
import net.sourceforge.pmd.lang.java.ast.ASTTryStatement;
import net.sourceforge.pmd.lang.java.ast.BinaryOp;
import net.sourceforge.pmd.lang.java.ast.InvocationNode;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.types.JTypeMirror;
import net.sourceforge.pmd.lang.java.types.JTypeVar;
import net.sourceforge.pmd.lang.java.types.TypeOps;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;

/**
 * Finds {@code instanceof} checks on a caught exception, which should be separate
 * catch clauses.
 */
public class AvoidInstanceofChecksInCatchClauseRule extends AbstractJavaRulechainRule {

    public AvoidInstanceofChecksInCatchClauseRule() {
        super(ASTCatchClause.class);
    }

    @Override
    public Object visit(ASTCatchClause catchClause, Object data) {
        ASTTryStatement tryStatement = (ASTTryStatement) catchClause.getParent();
        for (ASTNamedReferenceExpr usage : catchClause.getParameter().getVarId().getLocalUsages()) {
            if (usage.getIndexInParent() != 0 || !JavaAstUtils.isInfixExprWithOperator(usage.getParent(), BinaryOp.INSTANCEOF)) {
                continue;
            }

            ASTClassType checkedType = ((ASTInfixExpression) usage.getParent()).getRightOperand()
                                                                               .descendants(ASTClassType.class).first();
            if (checkedType != null && isCatchClauseAllowed(tryStatement, checkedType.getTypeMirror())) {
                asCtx(data).addViolation(checkedType, checkedType.getSimpleName());
            }
        }
        return null;
    }

    /**
     * It is a compile-time error to catch a checked exception that the try block cannot throw
     * (<a href="https://docs.oracle.com/javase/specs/jls/se25/html/jls-11.html#jls-11.2.3">JLS 11.2.3</a>).
     * Such an exception may still arrive at run time, e.g. from code written in another JVM language,
     * and then an {@code instanceof} check is the only way to handle it.
     *
     * <p>If in doubt, this method returns true.
     */
    private static boolean isCatchClauseAllowed(ASTTryStatement tryStatement, JTypeMirror exception) {
        if (!isCheckedException(exception)) {
            return true;
        }

        if (tryStatement.isTryWithResources()) {
            // the implicit call to close() may throw as well
            return true;
        }

        NodeStream<InvocationNode> invocations = tryStatement.getBody().descendants().filterIs(InvocationNode.class);
        return invocations.any(it -> mayThrow(it, exception))
            || tryStatement.getBody().descendants(ASTThrowStatement.class)
                           .any(it -> mayBeCaughtAs(it.getExpr().getTypeMirror(), exception));
    }

    private static boolean isCheckedException(JTypeMirror type) {
        return !TypeOps.isUnresolved(type)
            && TypeTestUtil.isA(Throwable.class, type)
            && !TypeTestUtil.isExactlyA(Throwable.class, type)
            && !TypeTestUtil.isExactlyA(Exception.class, type)
            && !TypeTestUtil.isA(RuntimeException.class, type)
            && !TypeTestUtil.isA(Error.class, type);
    }

    private static boolean mayThrow(InvocationNode invocation, JTypeMirror exception) {
        if (invocation.getOverloadSelectionInfo().isFailed()) {
            return true;
        }
        List<JTypeMirror> thrownExceptions = invocation.getMethodType().getThrownExceptions();
        return thrownExceptions.stream().anyMatch(it -> mayBeCaughtAs(it, exception));
    }

    private static boolean mayBeCaughtAs(JTypeMirror thrown, JTypeMirror exception) {
        JTypeMirror bound = thrown instanceof JTypeVar ? ((JTypeVar) thrown).getUpperBound() : thrown;
        return TypeOps.isUnresolved(bound) || bound.isSubtypeOf(exception) || exception.isSubtypeOf(bound);
    }
}
