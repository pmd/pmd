/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.apex.rule.bestpractices;

import net.sourceforge.pmd.lang.apex.ast.ASTMethod;
import net.sourceforge.pmd.lang.apex.ast.ASTRunAsBlockStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTUserClass;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * Apex unit test classes should have at least one System.runAs call in them
 *
 * @author t.prouvot
 */
public class ApexUnitTestClassShouldHaveRunAsRule extends AbstractApexUnitTestRule {

    @Override
    public Object visit(ASTUserClass node, Object data) {
        // A single call anywhere in the class is enough, including helper methods and inner classes
        if (node.descendants(ASTRunAsBlockStatement.class).crossFindBoundaries().nonEmpty()) {
            return null;
        }
        return super.visit(node, data);
    }

    @Override
    public Object visit(ASTMethod node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (isTestMethodOrClass(node)) {
            ctx.addViolation(node);
        }
        return null;
    }
}
