/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import java.util.Map;

import net.sourceforge.pmd.lang.java.ast.ASTArgumentList;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTStringLiteral;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.types.InvocationMatcher;
import net.sourceforge.pmd.reporting.RuleContext;
import net.sourceforge.pmd.util.CollectionUtil;

/**
 * Detects calls to {@code System.getProperty()} for properties that have
 * direct accessor methods available, and suggests using those methods instead.
 *
 * <p>This rule helps replace deprecated or redundant patterns with their
 * modern equivalents. For example, {@code System.getProperty("line.separator")}
 * should be replaced with {@code System.lineSeparator()} (available since Java 7).
 *
 * @since 7.31.0
 */
public class ReplaceSystemPropertyCallsRule extends AbstractJavaRulechainRule {

    /**
     * Maps each system property to the recommended replacement method.
     */
    private static final Map<String, String> PROPERTY_TO_REPLACEMENT = CollectionUtil.mapOf(
            "line.separator", "System.lineSeparator()",
            "file.separator", "File.separator",
            "path.separator", "File.pathSeparator"
    );

    public ReplaceSystemPropertyCallsRule() {
        super(ASTMethodCall.class);
    }

    @Override
    public Object visit(ASTMethodCall node, Object data) {
        RuleContext ctx = (RuleContext) data;

        // Check if this is a call to System.getProperty(String)
        if (isSystemGetPropertyCall(node)) {
            String propertyName = extractPropertyName(node);
            if (propertyName != null && PROPERTY_TO_REPLACEMENT.containsKey(propertyName)) {
                ctx.addViolation(node, PROPERTY_TO_REPLACEMENT.get(propertyName), propertyName);
            }
        }

        return null;
    }

    private boolean isSystemGetPropertyCall(ASTMethodCall node) {
        // Match calls like System.getProperty(String)
        InvocationMatcher matcher = InvocationMatcher.parse("java.lang.System#getProperty(java.lang.String)");
        return matcher.matchesCall(node);
    }

    private String extractPropertyName(ASTMethodCall node) {
        // Get the first argument which should be a string literal
        ASTArgumentList args = node.getArguments();
        if (!args.isEmpty()) {
            ASTExpression firstArg = args.get(0);
            // Check if it's a string literal
            if (firstArg instanceof ASTStringLiteral) {
                return ((ASTStringLiteral) firstArg).getConstValue();
            }
        }
        return null;
    }
}

