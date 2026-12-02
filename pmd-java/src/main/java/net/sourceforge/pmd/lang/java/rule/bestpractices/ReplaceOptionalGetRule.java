/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import net.sourceforge.pmd.lang.java.ast.ASTConditionalExpression;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTIfStatement;
import net.sourceforge.pmd.lang.java.ast.ASTInfixExpression;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTUnaryExpression;
import net.sourceforge.pmd.lang.java.ast.BinaryOp;
import net.sourceforge.pmd.lang.java.ast.JavaNode;
import net.sourceforge.pmd.lang.java.ast.UnaryOp;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.types.InvocationMatcher;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.properties.PropertyFactory;
import net.sourceforge.pmd.reporting.RuleContext;
import net.sourceforge.pmd.util.OptionalBool;

public class ReplaceOptionalGetRule extends AbstractJavaRulechainRule {

    private static final PropertyDescriptor<Boolean> ALLOW_GUARDED =
            PropertyFactory.booleanProperty("allowGuarded")
                    .desc("Allow calls to Optional.get() when guarded by a matching Optional.isPresent() check")
                    .defaultValue(true)
                    .build();

    private static final InvocationMatcher OPTIONAL_GET =
            InvocationMatcher.parse("java.util.Optional#get()");
    private static final InvocationMatcher OPTIONAL_IS_PRESENT =
            InvocationMatcher.parse("java.util.Optional#isPresent()");

    public ReplaceOptionalGetRule() {
        super(ASTMethodCall.class);
        definePropertyDescriptor(ALLOW_GUARDED);
    }

    @Override
    public Object visit(ASTMethodCall node, Object data) {
        if (OPTIONAL_GET.matchesCall(node)
                && (!getProperty(ALLOW_GUARDED) || !isGuarded(node))) {
            ((RuleContext) data).addViolation(node);
        }
        return null;
    }

    private static boolean isGuarded(ASTMethodCall getCall) {
        ASTExpression getQualifier = getCall.getQualifier();
        if (getQualifier == null) {
            return false;
        }

        for (ASTIfStatement ifStatement : getCall.ancestors(ASTIfStatement.class)) {
            JavaNode intermediate = getCall.ancestorsOrSelf()
                    .filter(a -> a.getParent() == ifStatement).firstOrThrow();
            if (intermediate == ifStatement.getCondition()) {
                continue;
            }
            OptionalBool condition = checksPresent(ifStatement.getCondition(), getQualifier);
            if (condition.isKnown()) {
                return intermediate == ifStatement.getThenBranch()
                        ? (condition == OptionalBool.YES) : (condition == OptionalBool.NO);
            }
        }
        for (ASTConditionalExpression conditionalExpression : getCall.ancestors(ASTConditionalExpression.class)) {
            JavaNode intermediate = getCall.ancestorsOrSelf()
                    .filter(a -> a.getParent() == conditionalExpression).firstOrThrow();
            if (intermediate == conditionalExpression.getCondition()) {
                continue;
            }
            OptionalBool condition = checksPresent(conditionalExpression.getCondition(), getQualifier);
            if (condition.isKnown()) {
                return intermediate == conditionalExpression.getThenBranch()
                        ? (condition == OptionalBool.YES) : (condition == OptionalBool.NO);
            }
        }
        for (ASTInfixExpression infixExpression : getCall.ancestors(ASTInfixExpression.class)) {
            if (BinaryOp.CONDITIONAL_OPS.contains(infixExpression.getOperator())
                    && infixExpression.getRightOperand().descendantsOrSelf().any(d -> d == getCall)) {
                OptionalBool condition = checksPresent(infixExpression.getLeftOperand(), getQualifier);
                // a.isPresent() || a.get().foo() and !a.isPresent() || a.get().foo() are both safe
                return infixExpression.getOperator() == BinaryOp.CONDITIONAL_AND
                        ? (condition == OptionalBool.YES) : (condition == OptionalBool.NO);
            }
        }

        return false;
    }

    private static OptionalBool checksPresent(ASTExpression condition, ASTExpression getQualifier) {
        if (condition instanceof ASTMethodCall) {
            return isPresentCheck((ASTMethodCall) condition) && isSameOptional(getQualifier, ((ASTMethodCall) condition).getQualifier())
                    ? OptionalBool.YES : OptionalBool.UNKNOWN;
        }
        if (condition instanceof ASTInfixExpression) {
            ASTInfixExpression expression = (ASTInfixExpression) condition;
            if (expression.getOperator() == BinaryOp.CONDITIONAL_AND) {
                return OptionalBool.max(checksPresent(expression.getLeftOperand(), getQualifier),
                        checksPresent(expression.getRightOperand(), getQualifier));
            }
            if (expression.getOperator() == BinaryOp.CONDITIONAL_OR) {
                return OptionalBool.min(checksPresent(expression.getLeftOperand(), getQualifier),
                        checksPresent(expression.getRightOperand(), getQualifier));
            }
        }
        if (condition instanceof ASTUnaryExpression) {
            ASTUnaryExpression expression = (ASTUnaryExpression) condition;
            if (expression.getOperator() == UnaryOp.NEGATION) {
                return checksPresent(expression.getOperand(), getQualifier).complement();
            }
        }
        return OptionalBool.UNKNOWN;
    }

    private static boolean isPresentCheck(ASTMethodCall call) {
        return OPTIONAL_IS_PRESENT.matchesCall(call);
    }

    private static boolean isSameOptional(ASTExpression getQualifier, ASTExpression presentQualifier) {
        return presentQualifier != null
                && (JavaAstUtils.isReferenceToSameVar(getQualifier, presentQualifier)
                || getQualifier.getText().equals(presentQualifier.getText()));
    }
}
