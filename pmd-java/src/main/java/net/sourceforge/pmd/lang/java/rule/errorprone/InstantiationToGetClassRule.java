/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.errorprone;

import org.checkerframework.checker.nullness.qual.Nullable;

import net.sourceforge.pmd.lang.java.ast.ASTArrayAllocation;
import net.sourceforge.pmd.lang.java.ast.ASTConstructorCall;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTVariableAccess;
import net.sourceforge.pmd.lang.java.ast.ASTVariableId;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.rule.internal.JavaRuleUtil;
import net.sourceforge.pmd.reporting.RuleContext;

public class InstantiationToGetClassRule extends AbstractJavaRulechainRule {

    public InstantiationToGetClassRule() {
        super(ASTMethodCall.class);
    }

    @Override
    public Object visit(ASTMethodCall node, Object data) {
        if ("getClass".equals(node.getMethodName()) && node.getArguments().isEmpty()
                && (isInstantiation(node.getQualifier()) || isSingleUseLocal(node))) {
            RuleContext ctx = (RuleContext) data;
            ctx.addViolation(node);
        }
        return null;
    }

    private static boolean isInstantiation(@Nullable ASTExpression expression) {
        return expression instanceof ASTArrayAllocation
            || expression instanceof ASTConstructorCall && !((ASTConstructorCall) expression).isAnonymousClass();
    }

    private static boolean isSingleUseLocal(ASTMethodCall call) {
        if (!(call.getQualifier() instanceof ASTVariableAccess)) {
            return false;
        }

        ASTVariableId varId = JavaRuleUtil.getReferencedNode((ASTVariableAccess) call.getQualifier());
        if (varId == null || !varId.isLocalVariable() || varId.getLocalUsages().size() != 1) {
            return false;
        }

        return isInstantiation(varId.getInitializer());
    }
}
