/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.design;

import static net.sourceforge.pmd.properties.NumericConstraints.positive;

import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTIfStatement;
import net.sourceforge.pmd.lang.java.ast.ASTInfixExpression;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTStatement;
import net.sourceforge.pmd.lang.java.ast.BinaryOp;
import net.sourceforge.pmd.lang.java.ast.JavaNode;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.rule.internal.StablePathMatcher;
import net.sourceforge.pmd.lang.java.symbols.JFieldSymbol;
import net.sourceforge.pmd.lang.java.types.InvocationMatcher;
import net.sourceforge.pmd.lang.java.types.JTypeMirror;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.properties.PropertyFactory;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * @since 7.32.0
 */
public class IfStatementCanBeSwitchRule extends AbstractJavaRulechainRule {

    private static final PropertyDescriptor<Integer> MINIMUM_BRANCHES
            = PropertyFactory.intProperty("minimumBranches")
            .desc("Minimal count of switch branches")
            .require(positive()).defaultValue(3).build();
    private static final PropertyDescriptor<Boolean> ONLY_NULL_SAFE
            = PropertyFactory.booleanProperty("onlyNullSafe")
            .desc("Only suggest to use switch if the expression cannot be null")
            .defaultValue(true).build();
    private static final PropertyDescriptor<Boolean> INCLUDE_INSTANCEOF
            = PropertyFactory.booleanProperty("includeInstanceof")
            .desc("Include instanceof checks in the branch count")
            .defaultValue(true).build();

    private static final InvocationMatcher EQUALS_METHOD = InvocationMatcher.parse("_#equals(java.lang.Object)");
    private int countLimit;
    private boolean onlyNullSafe;
    private boolean includeInstanceof;
    private boolean nullHandled;

    public IfStatementCanBeSwitchRule() {
        super(ASTIfStatement.class);
        definePropertyDescriptor(MINIMUM_BRANCHES);
        definePropertyDescriptor(ONLY_NULL_SAFE);
        definePropertyDescriptor(INCLUDE_INSTANCEOF);
    }

    @Override
    public void start(RuleContext context) {
        countLimit = getProperty(MINIMUM_BRANCHES);
        onlyNullSafe = getProperty(ONLY_NULL_SAFE);
        includeInstanceof = getProperty(INCLUDE_INSTANCEOF);
        super.start(context);
    }

    @Override
    public Object visit(ASTIfStatement node, Object data) {
        // if we already checked this if-else chain, don't check again
        if (node.getParent() instanceof ASTIfStatement && ((ASTIfStatement) node.getParent()).getElseBranch() == node) {
            return null;
        }
        RuleContext ctx = (RuleContext) data;
        nullHandled = !onlyNullSafe;
        ASTExpression checkSubject = extractCheckSubject(node);
        if (checkSubject != null) {
            nullHandled = nullHandled || checkSubject.getTypeMirror().isPrimitive();
            StablePathMatcher checkSubjectMatcher = StablePathMatcher.matching(checkSubject);
            if (checkSubjectMatcher != null) {
                ASTStatement elseBranch = node.getElseBranch();
                if (elseBranch instanceof ASTIfStatement) {
                    checkIfStatement((ASTIfStatement) elseBranch, checkSubjectMatcher, node, countLimit - 1, ctx);
                }
            }
        }
        return null;
    }

    private ASTExpression extractCheckSubject(ASTIfStatement node) {
        ASTExpression checkSubject = null;
        ASTExpression condition = node.getCondition();
        if (condition instanceof ASTInfixExpression && ((ASTInfixExpression) condition).getOperator() == BinaryOp.EQ) {
            ASTExpression left = ((ASTInfixExpression) condition).getLeftOperand();
            ASTExpression right = ((ASTInfixExpression) condition).getRightOperand();
            if (isConstantOrEnum(left)) {
                checkSubject = right;
            } else if (isConstantOrEnum(right)) {
                checkSubject = left;
            }
            if (!isSwitchableType(checkSubject)) {
                checkSubject = null;
            }
        }
        if (includeInstanceof
                && supportsPatternMatchingForSwitch(node)
                && condition instanceof ASTInfixExpression
                && ((ASTInfixExpression) condition).getOperator() == BinaryOp.INSTANCEOF) {
            checkSubject = ((ASTInfixExpression) condition).getLeftOperand();
            nullHandled = true; // if switch uses patterns, it can include null branch too
        }
        if (condition instanceof ASTMethodCall && EQUALS_METHOD.matchesCall(condition)) {
            ASTExpression left = ((ASTMethodCall) condition).getQualifier();
            ASTExpression right = ((ASTMethodCall) condition).getArguments().get(0);
            if (left != null && isConstantOrEnum(left)) {
                checkSubject = right;
            } else if (isConstantOrEnum(right)) {
                nullHandled = true;
                checkSubject = left;
            }
        }
        return checkSubject;
    }

    private boolean supportsPatternMatchingForSwitch(JavaNode node) {
        return node.getLanguageVersion().compareToVersion("21") >= 0;
    }

    private boolean isSwitchableType(ASTExpression selectorExpression) {
        if (selectorExpression == null) {
            return false;
        }

        JTypeMirror typeMirror = selectorExpression.getTypeMirror();
        return !TypeTestUtil.isA(boolean.class, typeMirror)
                && !TypeTestUtil.isA(Boolean.class, typeMirror)
                && !TypeTestUtil.isA(float.class, typeMirror)
                && !TypeTestUtil.isA(Float.class, typeMirror)
                && !TypeTestUtil.isA(double.class, typeMirror)
                && !TypeTestUtil.isA(Double.class, typeMirror)
                && !TypeTestUtil.isA(long.class, typeMirror)
                && !TypeTestUtil.isA(Long.class, typeMirror);
    }

    private boolean isConstantOrEnum(ASTExpression expression) {
        return expression.isCompileTimeConstant()
                || (expression instanceof ASTNamedReferenceExpr && isEnumValue((ASTNamedReferenceExpr) expression));
    }

    private boolean isEnumValue(ASTNamedReferenceExpr expression) {
        return expression.getSignature() != null
                && expression.getSignature().getSymbol() instanceof JFieldSymbol
                && ((JFieldSymbol) expression.getSignature().getSymbol()).isEnumConstant();
    }

    private void checkIfStatement(ASTIfStatement elseIfStatement, StablePathMatcher parentSubject, ASTIfStatement root,
                                  int limit, RuleContext ctx) {
        ASTExpression checkSubject = extractCheckSubject(elseIfStatement);
        if (!parentSubject.matches(checkSubject)) {
            return;
        }
        if (limit == 1 && nullHandled) {
            ctx.addViolation(root);
            return;
        }
        if (elseIfStatement.getElseBranch() instanceof ASTIfStatement) {
            checkIfStatement((ASTIfStatement) elseIfStatement.getElseBranch(), parentSubject, root, limit - 1, ctx);
        }
    }

}
