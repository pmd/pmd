/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.performance;

import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTStringLiteral;
import net.sourceforge.pmd.lang.java.ast.ASTVariableAccess;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.symbols.JLocalVariableSymbol;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 *
 */
public class UseIndexOfCharRule extends AbstractJavaRulechainRule {

    public UseIndexOfCharRule() {
        super(ASTMethodCall.class);
    }

    @Override
    public Object visit(ASTMethodCall node, Object data) {
        RuleContext ctx = (RuleContext) data;
        if ("indexOf".equals(node.getMethodName()) || "lastIndexOf".equals(node.getMethodName())) {
            if (TypeTestUtil.isA(String.class, node.getQualifier())
                && node.getArguments().size() >= 1) { // there are two overloads of each
                if (isSingleCharString(node.getArguments().get(0))) {
                    ctx.addViolation(node);
                }
            }
        }
        return null;
    }

    private static boolean isSingleCharString(ASTExpression arg) {
        if (!(arg instanceof ASTStringLiteral) && !isLocalVariable(arg)) {
            return false;
        }
        // for variables, this is only non-null if the variable is final and has a constant initializer
        Object value = arg.getConstValue();
        return value instanceof String && ((String) value).length() == 1;
    }

    /**
     * Fields are not considered, because a constant might be shared
     * with other code that needs a String.
     */
    private static boolean isLocalVariable(ASTExpression arg) {
        return arg instanceof ASTVariableAccess
            && ((ASTVariableAccess) arg).getReferencedSym() instanceof JLocalVariableSymbol;
    }
}
