/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import net.sourceforge.pmd.lang.java.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTExpressionStatement;
import net.sourceforge.pmd.lang.java.ast.ASTLambdaExpression;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTStatementExpressionList;
import net.sourceforge.pmd.lang.java.ast.ASTUnaryExpression;
import net.sourceforge.pmd.lang.java.ast.ASTVariableDeclarator;
import net.sourceforge.pmd.lang.java.ast.JavaNode;
import net.sourceforge.pmd.lang.java.ast.UnaryOp;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass.AssignmentEntry;
import net.sourceforge.pmd.lang.java.types.InvocationMatcher;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * Rule that verifies, that the return values of next(), previous(), first(), last(),
 * calls to a java.sql.ResultSet are actually verified.
 */
public class CheckResultSetRule extends AbstractJavaRulechainRule {

    private static final InvocationMatcher.CompoundInvocationMatcher RESULT_SET_NAVIGATION = InvocationMatcher.parseAll(
            "java.sql.ResultSet#next()",
            "java.sql.ResultSet#previous()",
            "java.sql.ResultSet#last()",
            "java.sql.ResultSet#first()"
    );

    public CheckResultSetRule() {
        super(ASTMethodCall.class);
    }

    @Override
    public RuleContext visit(ASTMethodCall call, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (isResultSetMethod(call) && isResultIgnored(call)) {
            ctx.addViolation(call);
        }

        return ctx;
    }

    private boolean isResultSetMethod(ASTMethodCall node) {
        return RESULT_SET_NAVIGATION.anyMatch(node);
    }

    private boolean isResultIgnored(ASTMethodCall call) {
        if (isDiscardedExpression(call)) {
            return true;
        }

        ASTExpression storedValue = skipNegations(call);
        JavaNode parent = storedValue.getParent();

        if (parent instanceof ASTVariableDeclarator
                && ((ASTVariableDeclarator) parent).getInitializer() == storedValue
        ) {
            return isUnusedStorageExpression(call, storedValue);
        }

        if (parent instanceof ASTAssignmentExpression
                && ((ASTAssignmentExpression) parent).getRightOperand() == storedValue
                && isDiscardedExpression((ASTAssignmentExpression) parent)
        ) {
            return isUnusedStorageExpression(call, storedValue);
        }

        return false;
    }

    private static ASTExpression skipNegations(ASTExpression expression) {
        ASTExpression result = expression;
        while (result.getParent() instanceof ASTUnaryExpression
                && ((ASTUnaryExpression) result.getParent()).getOperator() == UnaryOp.NEGATION
        ) {
            result = (ASTUnaryExpression) result.getParent();
        }
        return result;
    }

    private static boolean isDiscardedExpression(ASTExpression expression) {
        JavaNode parent = expression.getParent();
        if (parent instanceof ASTExpressionStatement || parent instanceof ASTStatementExpressionList) {
            return true;
        }
        if (parent instanceof ASTLambdaExpression) {
            ASTLambdaExpression lambda = (ASTLambdaExpression) parent;
            return lambda.getExpressionBody() == expression
                    && lambda.getFunctionalMethod().getReturnType().isVoid();
        }
        return false;
    }

    private static boolean isUnusedStorageExpression(ASTMethodCall call, ASTExpression storedValue) {
        return DataflowPass.getDataflowResult(call.getRoot()).getUnusedAssignments().stream()
                .filter(entry -> !entry.isField())
                .map(AssignmentEntry::getRhsAsExpression)
                .anyMatch(expression -> expression == storedValue);
    }
}
