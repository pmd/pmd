/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.rule.xpath.internal;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.checkerframework.checker.nullness.qual.Nullable;

import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtKotlinFile;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtPostfixUnaryExpression;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtPostfixUnarySuffix;
import net.sourceforge.pmd.lang.kotlin.rule.internal.KotlinTypeAnalysisContext;
import net.sourceforge.pmd.lang.kotlin.types.KotlinNodeTypeData;
import net.sourceforge.pmd.lang.rule.xpath.impl.XPathFunctionException;

import nl.stokpop.typemapper.model.CallSiteAst;
import nl.stokpop.typemapper.model.SignatureMatcherKt;

/**
 * XPath function {@code pmd-kotlin:matchesSig(sig)}.
 *
 * <p>Returns {@code true} when the context node corresponds to a call site whose
 * signature matches {@code sig}. The signature format mirrors PMD Java's
 * {@code matchesSig}, but both Java FQCNs and Kotlin FQNs are accepted for
 * receiver and parameter types (e.g. {@code java.lang.String} <-> {@code kotlin.String}).
 *
 * <p>Signature format: {@code [receiverType#]methodName(paramType,...)}
 * <ul>
 *   <li>{@code _} wildcard accepted for receiver and each parameter type</li>
 *   <li>{@code *} accepts any parameter list</li>
 *   <li>{@code <init>} matches constructors</li>
 * </ul>
 *
 * <p>Requires a pre-analyzed {@link KotlinTypeAnalysisContext}; returns {@code false}
 * gracefully if no analysis data is available.
 *
 * <p><b>How type resolution works:</b> Before any rules are evaluated, the Kotlin K1 compiler
 * (via kotlin-type-mapper) analyzes all source files using the aux classpath jars to resolve types
 * and record call site signatures into {@link KotlinTypeAnalysisContext}. At rule evaluation time,
 * {@code matchesSig} only queries that pre-computed data -- no jars are needed then.
 * If a required jar is missing from the classpath, the type will be unresolved and the
 * {@code UnresolvedType} rule will fire as a signal, while {@code matchesSig} returns {@code false}.
 *
 * <p><b>Multi-line chain support:</b> When a {@code PostfixUnaryExpression} spans multiple lines
 * (e.g. a method call split across lines), call sites are restricted to lines where a direct
 * {@code PostfixUnarySuffix} child starts -- covering all chain links while excluding call sites
 * that belong to nested lambda bodies or block arguments. Block-like expressions
 * ({@code try}, {@code when}, etc.) that have no direct {@code PostfixUnarySuffix} children
 * are never matched, preventing false positives from enclosing blocks. Example of a correctly
 * matched multi-line chain:
 * <pre>{@code
 * val expr = xpath
 *     .compile("//book") // call on line N+1 -- correctly matched
 * }</pre>
 *
 * <p>Example XPath:
 * <pre>{@code
 * //PostfixUnaryExpression[pmd-kotlin:matchesSig('java.util.regex.Pattern#matches(java.lang.String,java.lang.CharSequence)')]
 * //PostfixUnaryExpression[pmd-kotlin:matchesSig('java.util.regex.Pattern#compile(_)')]
 * }</pre>
 *
 * @since 7.28.0
 */
public final class KotlinMatchesSigFunction extends BaseKotlinXPathFunction {

    public static final KotlinMatchesSigFunction INSTANCE = new KotlinMatchesSigFunction();

    private KotlinMatchesSigFunction() {
        super("matchesSig");
    }

    @Override
    public Type[] getArgumentTypes() {
        return new Type[]{Type.SINGLE_STRING};
    }

    @Override
    public Type getResultType() {
        return Type.SINGLE_BOOLEAN;
    }

    @Override
    public boolean dependsOnContext() {
        return true;
    }

    @Override
    public FunctionCall makeCallExpression() {
        return new MatchesSigFunctionCall();
    }

    private static final class MatchesSigFunctionCall implements FunctionCall {
        @Override
        public void staticInit(Object[] arguments) throws XPathFunctionException {
            try {
                SignatureMatcherKt.parseSig((String) arguments[0]);
            } catch (IllegalArgumentException e) {
                throw new XPathFunctionException(
                        "Invalid matchesSig argument: " + e.getMessage(), e);
            }
        }

        @Override
        public Object call(@Nullable Node contextNode, Object[] arguments) throws XPathFunctionException {
            if (contextNode == null) {
                return false;
            }
            if (!(contextNode instanceof KtPostfixUnaryExpression)) {
                return false;
            }
            String sig = (String) arguments[0];
            String absPath = contextNode.getTextDocument().getFileId().getAbsolutePath();
            int beginLine = contextNode.getBeginLine();
            int endLine = contextNode.getEndLine();
            int beginCol = contextNode.getBeginColumn();
            int endCol = contextNode.getEndColumn();
            boolean singleLine = endLine == beginLine;

            KtKotlinFile root = (KtKotlinFile) contextNode.getRoot();
            KotlinTypeAnalysisContext ctx = KotlinNodeTypeData.getAnalysisContext(root);
            List<CallSiteAst> sites = ctx.callSitesInRange(absPath, beginLine, endLine);

            // For multi-line nodes, restrict to call sites on lines where direct
            // PostfixUnarySuffix children begin.  This prevents enclosing blocks
            // (try {}, synchronized {}, lambda bodies) from collecting inner call
            // sites that belong to nested PostfixUnaryExpression children.
            Set<Integer> suffixBeginLines = null;
            if (!singleLine) {
                suffixBeginLines = new HashSet<>();
                for (Node child : contextNode.children()) {
                    if (child instanceof KtPostfixUnarySuffix) {
                        suffixBeginLines.add(child.getBeginLine());
                    }
                }
                if (suffixBeginLines.isEmpty()) {
                    // No direct PostfixUnarySuffix children: block-like expression (try, when, …)
                    return false;
                }
            }

            // For single-line nodes, build excluded column ranges from descendant
            // PostfixUnaryExpression nodes.  A call site whose column falls inside a
            // descendant's range belongs to that inner expression, not this one.
            // Example: LocalDate.parse(raw, DateTimeFormatter.ofPattern("…"))
            // — the outer parse-expression must not claim the inner ofPattern call site.
            List<int[]> nestedRanges = null;
            if (singleLine) {
                nestedRanges = new ArrayList<>();
                for (Node desc : contextNode.descendants().toList()) {
                    if (desc instanceof KtPostfixUnaryExpression) {
                        nestedRanges.add(new int[]{desc.getBeginColumn(), desc.getEndColumn()});
                    }
                }
            }

            for (CallSiteAst call : sites) {
                boolean callSiteMatch = matchesCallSite(call, beginLine, beginCol, endLine, endCol, singleLine,
                        suffixBeginLines, nestedRanges);
                boolean sigMatch = callSiteMatch && SignatureMatcherKt.matchesSigPolymorphic(call, sig, ctx::isSubtypeOf);
                if (sigMatch) {
                    return true;
                }
            }
            return false;
        }

        private static boolean matchesCallSite(CallSiteAst call,
                                               int beginLine, int beginCol, int endLine, int endCol,
                                               boolean singleLine,
                                               Set<Integer> suffixBeginLines,
                                               List<int[]> nestedRanges) {
            if (singleLine) {
                // callSitesInRange() falls back to the +/-1 line-tolerant lookup when the
                // node's own line has no recorded call site (e.g. an unresolved receiver
                // type produces no CallSiteAst at all). Reject any call site that didn't
                // actually come from this node's own line so it can't be wrongly matched
                // via that fallback.
                if (call.getLine() != beginLine) {
                    return false;
                }
                int col = call.getColumn();
                if (col < beginCol || col > endCol) {
                    return false;
                }
                // Reject call sites that belong to a nested PostfixUnaryExpression.
                for (int[] range : nestedRanges) {
                    if (col >= range[0] && col <= range[1]) {
                        return false;
                    }
                }
                return true;
            }
            // Multi-line: restrict to lines where a direct PostfixUnarySuffix starts.
            if (suffixBeginLines == null || !suffixBeginLines.contains(call.getLine())) {
                return false;
            }
            // The call site must lie within the node: on the first line, a call site that
            // starts before the node belongs to something else on that line, e.g. the
            // condition of an 'if (a(Date())) throw Foo(\n...\n)' without braces.
            if (call.getLine() == beginLine && call.getColumn() < beginCol) {
                return false;
            }
            // Likewise for a call site that ends after the node, if the call site records its end.
            if (call.getEndLine() > 0
                    && (call.getEndLine() > endLine
                    || call.getEndLine() == endLine && call.getEndColumn() > endCol)) {
                return false;
            }
            return true;
        }
    }
}
