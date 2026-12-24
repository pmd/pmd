/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.performance;

import java.util.ArrayList;
import java.util.List;

import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.AccessType;
import net.sourceforge.pmd.lang.java.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.java.ast.ASTBodyDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTLambdaExpression;
import net.sourceforge.pmd.lang.java.ast.ASTLoopStatement;
import net.sourceforge.pmd.lang.java.ast.ASTVariableId;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.rule.internal.JavaRuleUtil;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * This rule is used to check whether user appends string directly instead of using StringBuffer or StringBuilder
 * @since 3.1 (as xpath) / 3.8 (as Java)
 */
public class UseStringBufferForStringAppendsRule extends AbstractJavaRulechainRule {

    public UseStringBufferForStringAppendsRule() {
        super(ASTVariableId.class);
    }

    @Override
    public Object visit(ASTVariableId node, Object data) {
        RuleContext ctx = (RuleContext) data;
        if (!TypeTestUtil.isA(String.class, node)
                || node.isForeachVariable()
                || node.isLambdaParameter() && JavaRuleUtil.isLoopLambda(node.ancestors(ASTLambdaExpression.class).firstOrThrow())) {
            return null;
        }

        // Remember how often the variable has been used on the right hand side
        int usageCounter = 0;

        List<ASTNamedReferenceExpr> possibleViolations = new ArrayList<>();

        for (ASTNamedReferenceExpr usage : node.getLocalUsages()) {
            if ((node.isField() || node.isFormalParameter())
                && isNotWithinLoop(usage)) {
                // ignore if the field or formal parameter is *not* used within loops
                continue;
            }

            boolean isSimpleAssignment = false;
            if (usage.getParent() instanceof ASTAssignmentExpression) {
                ASTAssignmentExpression assignment = (ASTAssignmentExpression) usage.getParent();
                // it is either a compound (a += x)
                if (assignment.isCompound()) {
                    usageCounter++;
                }

                int usageOnRightHandSide =
                    JavaAstUtils.flattenOperands(assignment.getRightOperand())
                                .filterIs(ASTNamedReferenceExpr.class)
                                .filterMatching(ASTNamedReferenceExpr::getReferencedSym, node.getSymbol())
                                .count();

                // or maybe a append in some way (a = a + x)
                // or a combination (a += a + x)
                usageCounter += usageOnRightHandSide;

                isSimpleAssignment = !assignment.isCompound() && usageOnRightHandSide == 0;
            }

            if (usage.getAccessType() == AccessType.WRITE && !isSimpleAssignment) {
                if (isWithinLoop(usage)) {
                    // always report appends within a loop
                    ctx.addViolation(usage);
                } else {
                    possibleViolations.add(usage);
                }
            }
        }

        // only report, if it is used more than once
        // then all usage locations are reported
        if (usageCounter > 1) {
            possibleViolations.forEach(v -> ctx.addViolation(v));
        }

        return null;
    }

    private boolean isNotWithinLoop(Node name) {
        return !isWithinLoop(name);
    }

    private static boolean isWithinLoop(Node name) {
        return name.ancestors()
                .takeWhile(n -> !(n instanceof ASTBodyDeclaration))
                .any(n -> n instanceof ASTLoopStatement
                        || n instanceof ASTLambdaExpression && JavaRuleUtil.isLoopLambda((ASTLambdaExpression) n));
    }
}
