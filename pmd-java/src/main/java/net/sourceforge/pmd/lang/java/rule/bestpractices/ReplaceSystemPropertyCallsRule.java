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
    private static final InvocationMatcher GET_PROPERTY = InvocationMatcher.parse("java.lang.System#getProperty(java.lang.String)");
    /**
     * Maps each system property to the recommended replacement method and the
     * minimum Java version in which that replacement is available.
     */
    private static final Map<String, Replacement> PROPERTY_TO_REPLACEMENT = CollectionUtil.buildMap(map -> {
        map.put("line.separator", new Replacement("System.lineSeparator()", "7"));
        map.put("file.separator", new Replacement("File.separator", "1.3"));
        map.put("file.encoding", new Replacement("Charset.defaultCharset()", "1.5"));
        map.put("path.separator", new Replacement("File.pathSeparator", "1.3"));
        map.put("java.version", new Replacement("Runtime.version()", "9"));
        map.put("java.runtime.version", new Replacement("Runtime.version()", "9"));
    });

    public ReplaceSystemPropertyCallsRule() {
        super(ASTMethodCall.class);
    }

    @Override
    public Object visit(ASTMethodCall node, Object data) {
        RuleContext ctx = (RuleContext) data;

        // Check if this is a call to System.getProperty(String)
        if (GET_PROPERTY.matchesCall(node)) {
            String propertyName = extractPropertyName(node);
            if (propertyName != null) {
                Replacement replacement = PROPERTY_TO_REPLACEMENT.get(propertyName);
                if (replacement != null
                        && node.getLanguageVersion().compareToVersion(replacement.minJavaVersion) >= 0) {
                    ctx.addViolation(node, replacement.replacement, propertyName);
                }
            }
        }

        return null;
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

    private static final class Replacement {
        private final String replacement;
        private final String minJavaVersion;

        private Replacement(String replacement, String minJavaVersion) {
            this.replacement = replacement;
            this.minJavaVersion = minJavaVersion;
        }
    }
}

