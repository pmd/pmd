/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.rule.xpath.internal;

import java.util.List;
import java.util.stream.Collectors;

import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtMultiVariableDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtPropertyDeclaration;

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
     * kinds that never describe the context node:
     *
     * <ul>
     *   <li>{@code DESTRUCTURING_DECLARATION} is the type of a destructured value as a whole
     *       ({@code (a, b)} in {@code val (a, b) = ...}, {@code for ((a, b) in ...)} and
     *       {@code { (a, b) -> }}). It describes only the {@code MultiVariableDeclaration}, which
     *       in turn matches nothing else. Any other node on the same line, such as the enclosing
     *       lambda or statement, must not pick it up.</li>
     *   <li>A destructuring {@code PropertyDeclaration} has no single type; its components are
     *       recorded as {@code DESTRUCTURED_VARIABLE} on the same line and must not leak onto the
     *       whole declaration. Query the component {@code VariableDeclaration} nodes instead.</li>
     * </ul>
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
        if (contextNode instanceof KtMultiVariableDeclaration) {
            return kind == DeclarationKind.DESTRUCTURING_DECLARATION;
        }
        return kind != DeclarationKind.DESTRUCTURING_DECLARATION
                && !(contextNode instanceof KtPropertyDeclaration && kind == DeclarationKind.DESTRUCTURED_VARIABLE);
    }
}
