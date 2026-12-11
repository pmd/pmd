/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.performance;

import net.sourceforge.pmd.lang.java.ast.ASTArgumentList;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTStringLiteral;
import net.sourceforge.pmd.lang.java.ast.ASTVariableAccess;
import net.sourceforge.pmd.lang.java.ast.JavaNode;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.symbols.JLocalVariableSymbol;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * This rule finds the following:
 *
 * <pre>
 * StringBuffer.append(&quot;c&quot;); // appends a single character
 * </pre>
 *
 * <p>It is preferable to use</p>
 *
 * <pre>StringBuffer.append('c'); // appends a single character</pre>
 *
 * @see <a href="https://sourceforge.net/p/pmd/feature-requests/381/">feature request #381 Single character StringBuffer.append </a>
 */
public class AppendCharacterWithCharRule extends AbstractJavaRulechainRule {

    public AppendCharacterWithCharRule() {
        super(ASTStringLiteral.class, ASTVariableAccess.class);
    }

    @Override
    public Object visit(ASTStringLiteral node, Object data) {
        if (node.length() == 1) {
            checkAppendArgument(node, (RuleContext) data);
        }
        return null;
    }

    @Override
    public Object visit(ASTVariableAccess node, Object data) {
        // a final local initialized with a one-character string, e.g. final String a = "a";
        if (node.getParent() instanceof ASTArgumentList
            && node.getReferencedSym() instanceof JLocalVariableSymbol) {
            Object value = node.getConstValue();
            if (value instanceof String && ((String) value).length() == 1) {
                checkAppendArgument(node, (RuleContext) data);
            }
        }
        return null;
    }

    private void checkAppendArgument(ASTExpression node, RuleContext ctx) {
        if (node.getParent() instanceof ASTArgumentList
            && ((ASTArgumentList) node.getParent()).size() == 1) {
            JavaNode callParent = node.getParent().getParent();
            if (callParent instanceof ASTMethodCall) {
                ASTMethodCall call = (ASTMethodCall) callParent;
                if ("append".equals(call.getMethodName())
                    && (TypeTestUtil.isDeclaredInClass(StringBuilder.class, call.getMethodType())
                    || TypeTestUtil.isDeclaredInClass(StringBuffer.class, call.getMethodType()))
                ) {
                    ctx.addViolation(node);
                }
            }
        }
    }
}
