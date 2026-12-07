/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.internal;

import static net.sourceforge.pmd.util.CollectionUtil.listOf;

import java.util.ArrayList;
import java.util.List;

import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.ast.NodeStream;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinNode;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtFileAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtKotlinFile;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtLineStringLiteral;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtUnescapedAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtValueArgument;
import net.sourceforge.pmd.lang.kotlin.rule.xpath.internal.KotlinHasAnnotationFunction;
import net.sourceforge.pmd.reporting.AbstractAnnotationSuppressor;
import net.sourceforge.pmd.reporting.ViolationSuppressor;

/**
 * Suppresses violations with {@code @Suppress("PMD")}, {@code @Suppress("PMD.RuleName")}
 * and {@code @Suppress("all")}, like {@code @SuppressWarnings} does in Java.
 * Only string literal arguments are considered; constants and string templates are not resolved.
 *
 * @since 7.31.0
 */
public final class KotlinAnnotationSuppressor extends AbstractAnnotationSuppressor<KtUnescapedAnnotation> {

    public static final List<ViolationSuppressor> ALL_KOTLIN_SUPPRESSORS = listOf(new KotlinAnnotationSuppressor());

    private KotlinAnnotationSuppressor() {
        super(KtUnescapedAnnotation.class);
    }

    @Override
    protected NodeStream<KtUnescapedAnnotation> getAnnotations(Node node) {
        if (!(node instanceof KotlinNode)) {
            return NodeStream.empty();
        }
        List<KtUnescapedAnnotation> result = new ArrayList<>(KotlinHasAnnotationFunction.directAnnotationsOf((KotlinNode) node));
        if (node instanceof KtKotlinFile) {
            for (KtFileAnnotation fileAnnotation : node.children(KtFileAnnotation.class)) {
                fileAnnotation.descendants(KtUnescapedAnnotation.class).forEach(result::add);
            }
        }
        return NodeStream.fromIterable(result);
    }

    @Override
    protected boolean walkAnnotation(KtUnescapedAnnotation annotation, AnnotationWalkCallbacks callbacks) {
        if (!isSuppressAnnotation(annotation)) {
            return false;
        }
        for (KtValueArgument argument : annotation.descendants(KtValueArgument.class)) {
            for (KtLineStringLiteral literal : argument.descendants(KtLineStringLiteral.class)) {
                String value = plainStringValue(literal);
                if (value != null && callbacks.processNode(argument, value)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    protected String getAnnotationName(KtUnescapedAnnotation annotation) {
        return "@" + KotlinHasAnnotationFunction.simpleNameOf(KotlinHasAnnotationFunction.getAnnotationSourceText(annotation)) + " annotation";
    }

    private static boolean isSuppressAnnotation(KtUnescapedAnnotation annotation) {
        String name = KotlinHasAnnotationFunction.simpleNameOf(KotlinHasAnnotationFunction.getAnnotationSourceText(annotation));
        return "Suppress".equals(name) || "SuppressWarnings".equals(name);
    }

    /** Returns the content of a string literal without templates, or null if it has any. */
    private static String plainStringValue(KtLineStringLiteral literal) {
        String text = literal.getTextDocument().sliceOriginalText(literal.getTextRegion()).toString();
        if (text.indexOf('$') >= 0 || text.length() < 2) {
            return null;
        }
        return text.substring(1, text.length() - 1);
    }
}
