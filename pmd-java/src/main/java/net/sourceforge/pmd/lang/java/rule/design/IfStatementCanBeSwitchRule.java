/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.design;

import static net.sourceforge.pmd.properties.NumericConstraints.positive;

import java.util.ArrayList;
import java.util.List;

import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTIfStatement;
import net.sourceforge.pmd.lang.java.ast.ASTInfixExpression;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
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
        ASTExpression checkSubject = extractCheckSubject(node);
        StablePathMatcher checkSubjectMatcher = StablePathMatcher.matching(checkSubject);
        if (checkSubjectMatcher != null) {
            List<ASTIfStatement> branches = new ArrayList<>();
            branches.add(node);
            node.descendants(ASTIfStatement.class)
                    .filter(ifStatement -> ifStatement.getParent() instanceof ASTIfStatement
                            && ((ASTIfStatement) ifStatement.getParent()).getElseBranch() == ifStatement)
                    .forEach(branches::add);
            
            if (branches.size() < countLimit) {
                return null;
            }

            boolean allMatch = true;
            boolean nullHandled = isNullHandled(checkSubject);
            for (ASTIfStatement ifStatement : branches) {
                ASTExpression branchCheckSubject = extractCheckSubject(ifStatement);
                if (!checkSubjectMatcher.matches(branchCheckSubject)) {
                    allMatch = false;
                    break;
                }
                nullHandled = nullHandled && isNullHandled(branchCheckSubject);
            }
            if (allMatch && (nullHandled || !onlyNullSafe)) {
                ctx.addViolation(node);
            }
        }
        return null;
    }
    
    // checks whether the expression in an if statement would be null safe
    // note: only specific expression are expected here: VariableAccess, method call for equals
    private boolean isNullHandled(ASTExpression expression) {
        if (expression.getTypeMirror().isPrimitive()) {
            return true;
        }
        if (expression.getParent() instanceof ASTInfixExpression
                && ((ASTInfixExpression) expression.getParent()).getOperator() == BinaryOp.INSTANCEOF) {
            return true; // if switch uses patterns, it can include null branch too
        }
        if (expression.getParent() instanceof ASTMethodCall
                && ((ASTMethodCall) expression.getParent()).getQualifier() == expression) {
            return true;
        }
        return false;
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
        }
        if (condition instanceof ASTMethodCall && EQUALS_METHOD.matchesCall(condition)) {
            ASTExpression left = ((ASTMethodCall) condition).getQualifier();
            ASTExpression right = ((ASTMethodCall) condition).getArguments().get(0);
            if (left != null && isConstantOrEnum(left)) {
                checkSubject = right;
            } else if (isConstantOrEnum(right)) {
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
}
