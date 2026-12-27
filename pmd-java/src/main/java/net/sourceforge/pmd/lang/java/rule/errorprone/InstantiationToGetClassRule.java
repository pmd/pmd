/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.errorprone;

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
        if ("getClass".equals(node.getMethodName())
                && (node.getQualifier() instanceof ASTConstructorCall || isSingleUseLocal(node))) {
            RuleContext ctx = (RuleContext) data;
            ctx.addViolation(node);
        }
        return null;
    }

    private static boolean isSingleUseLocal(ASTMethodCall call) {
        if (!call.getArguments().isEmpty() || !(call.getQualifier() instanceof ASTVariableAccess)) {
            return false;
        }

        ASTVariableId varId = JavaRuleUtil.getReferencedNode((ASTVariableAccess) call.getQualifier());
        if (varId == null || !varId.isLocalVariable() || varId.getLocalUsages().size() != 1) {
            return false;
        }

        ASTExpression initializer = varId.getInitializer();
        return initializer instanceof ASTConstructorCall && !((ASTConstructorCall) initializer).isAnonymousClass();
    }
}
