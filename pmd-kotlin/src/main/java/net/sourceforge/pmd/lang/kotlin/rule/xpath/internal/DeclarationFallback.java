/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.rule.xpath.internal;

import java.util.List;
import java.util.stream.Collectors;

import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtMultiVariableDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtVariableDeclaration;

import nl.stokpop.typemapper.model.DeclarationAst;
import nl.stokpop.typemapper.model.DeclarationKind;

/**
 * Shared filtering for the line-based declaration fallback used by type XPath functions
 * when the context node carries no type attribute of its own.
 */
final class DeclarationFallback {

    private DeclarationFallback() {
    }

    /**
     * Narrows the declarations found by line to those that can describe the context node.
     *
     * <p>{@code decls} is the result of
     * {@link net.sourceforge.pmd.lang.kotlin.rule.internal.KotlinTypeAnalysisContext#declarationsAt
     * declarationsAt(file, contextNode.getBeginLine())}: every declaration recorded on the node's
     * begin line or, if there is none, on the line just before or after it. Those are all
     * declarations near the node, not only the node's own: a line can hold several declarations
     * (e.g. {@code val (a, b) = p} records {@code a}, {@code b} and the pair {@code (a, b)}), and
     * nodes without a declaration (a lambda, a statement) see them too. This method removes the
     * kinds that never describe the context node. Some kinds belong to one node type, which
     * is the only one they describe:
     *
     * <ul>
     *   <li>{@code DESTRUCTURING_DECLARATION}, the type of a destructured value as a whole
     *       ({@code (a, b)} in {@code val (a, b) = ...}, {@code for ((a, b) in ...)} and
     *       {@code { (a, b) -> }}), describes only the {@code MultiVariableDeclaration}, which in
     *       turn matches nothing else.</li>
     *   <li>{@code DESTRUCTURED_VARIABLE}, {@code FOR_LOOP_VARIABLE} and {@code LAMBDA_PARAMETER}
     *       describe only the {@code VariableDeclaration} of that variable. The enclosing
     *       {@code PropertyDeclaration}, {@code ForStatement} or lambda has no single type of its
     *       own and must not pick them up: query the {@code VariableDeclaration} instead.</li>
     * </ul>
     *
     * <p>Other kinds, e.g. {@code PROPERTY}, are kept for every node.
     *
     * <p>The result may still contain more than one declaration; callers break ties further,
     * e.g. by column.
     */
    static List<DeclarationAst> relevantTo(Node contextNode, List<DeclarationAst> decls) {
        return decls.stream()
                .filter(d -> describes(contextNode, d.getKind()))
                .collect(Collectors.toList());
    }

    private static boolean describes(Node contextNode, DeclarationKind kind) {
        switch (kind) {
        case DESTRUCTURING_DECLARATION:
            return contextNode instanceof KtMultiVariableDeclaration;
        case DESTRUCTURED_VARIABLE:
        case FOR_LOOP_VARIABLE:
        case LAMBDA_PARAMETER:
            return contextNode instanceof KtVariableDeclaration;
        default:
            return !(contextNode instanceof KtMultiVariableDeclaration);
        }
    }
}
