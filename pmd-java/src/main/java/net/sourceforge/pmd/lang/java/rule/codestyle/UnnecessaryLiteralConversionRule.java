/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.codestyle;

import java.util.regex.Pattern;

import net.sourceforge.pmd.lang.ast.GenericToken;
import net.sourceforge.pmd.lang.ast.impl.javacc.JavaccToken;
import net.sourceforge.pmd.lang.java.ast.ASTBooleanLiteral;
import net.sourceforge.pmd.lang.java.ast.ASTCharLiteral;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTInfixExpression;
import net.sourceforge.pmd.lang.java.ast.ASTNullLiteral;
import net.sourceforge.pmd.lang.java.ast.ASTNumericLiteral;
import net.sourceforge.pmd.lang.java.ast.ASTStringLiteral;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.reporting.RuleContext;
import net.sourceforge.pmd.util.StringUtil;

/**
 * @since 7.31.0
 */
public class UnnecessaryLiteralConversionRule extends AbstractJavaRulechainRule {

    private static final Pattern DECIMAL_INTEGER = Pattern.compile("(?:0|[1-9][0-9]*)[lL]?");

    public UnnecessaryLiteralConversionRule() {
        super(ASTInfixExpression.class);
    }

    @Override
    public Object visit(ASTInfixExpression node, Object data) {
        if (!JavaAstUtils.isStringConcatExpr(node) || JavaAstUtils.isStringConcatExpr(node.getParent())
                || node.getBeginLine() != node.getEndLine()) {
            return null;
        }

        // Flatten only string concatenations. In 1 + 2 + "", the sum must stay intact.
        StringBuilder value = new StringBuilder();
        boolean foundEmpty = false;
        for (ASTExpression operand : JavaAstUtils.flattenOperands(node)) {
            if (operand instanceof ASTStringLiteral) {
                // A second string would make an empty operand redundant.
                if (foundEmpty || !((ASTStringLiteral) operand).isEmpty()) {
                    return null;
                }
                foundEmpty = true;
            } else if (operand instanceof ASTCharLiteral) {
                value.append(escapeChar((ASTCharLiteral) operand));
            } else if (isDecimalInteger(operand) || operand instanceof ASTBooleanLiteral
                    || operand instanceof ASTNullLiteral) {
                value.append(operand.getConstValue());
            } else {
                return null;
            }
        }

        if (foundEmpty && !hasInternalComment(node)) {
            // PMD expands message variables after formatting the suggested literal.
            String suggestion = value.toString().replace("${", "\\044{");
            ((RuleContext) data).addViolation(node, StringUtil.inDoubleQuotes(suggestion));
        }
        return null;
    }

    private static String escapeChar(ASTCharLiteral literal) {
        // The constant folder currently interprets the Java space escape as 's'.
        if (literal.getLiteralText().contentEquals("'\\s'")) {
            return " ";
        }
        char ch = literal.getConstValue();
        // escapeJava drops NUL. Three octal digits keep a following digit separate.
        return ch == 0 ? "\\000" : StringUtil.escapeJava(String.valueOf(ch));
    }

    private static boolean hasInternalComment(ASTInfixExpression node) {
        // Comments before the first token are outside the replacement.
        for (JavaccToken token : GenericToken.range(node.getFirstToken().getNext(), node.getLastToken())) {
            for (JavaccToken special : GenericToken.previousSpecials(token)) {
                if (JavaAstUtils.isComment(special)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isDecimalInteger(ASTExpression operand) {
        return operand instanceof ASTNumericLiteral
            && DECIMAL_INTEGER.matcher(((ASTNumericLiteral) operand).getLiteralText()).matches();
    }
}
