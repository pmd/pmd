/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.internal;

import static net.sourceforge.pmd.util.CollectionUtil.listOf;
import static net.sourceforge.pmd.util.CollectionUtil.setOf;

import java.util.List;
import java.util.Set;

import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.ast.NodeStream;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinNode;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtFileAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtParameterModifiers;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtStringLiteral;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtTypeParameterModifiers;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtUnescapedAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtValueArgument;
import net.sourceforge.pmd.lang.kotlin.ast.internal.KotlinAstUtil;
import net.sourceforge.pmd.lang.kotlin.types.KotlinNodeTypeData;
import net.sourceforge.pmd.lang.kotlin.types.KotlinTypeName;
import net.sourceforge.pmd.reporting.AbstractAnnotationSuppressor;
import net.sourceforge.pmd.reporting.ViolationSuppressor;
import net.sourceforge.pmd.util.StringUtil;

/**
 * Suppresses violations with {@code @Suppress("PMD")}, {@code @Suppress("PMD.RuleName")}
 * and {@code @Suppress("all")}, like {@code @SuppressWarnings} does in Java.
 * Only string literal arguments are considered; constants and string templates are not resolved.
 *
 * @since 7.31.0
 */
public final class KotlinAnnotationSuppressor extends AbstractAnnotationSuppressor<KtUnescapedAnnotation> {

    public static final List<ViolationSuppressor> ALL_KOTLIN_SUPPRESSORS = listOf(new KotlinAnnotationSuppressor());

    private static final Set<String> SUPPRESS_ANNOTATION_TYPES = setOf("kotlin.Suppress", "java.lang.SuppressWarnings");

    private KotlinAnnotationSuppressor() {
        super(KtUnescapedAnnotation.class);
    }

    @Override
    protected NodeStream<KtUnescapedAnnotation> getAnnotations(Node node) {
        if (!(node instanceof KotlinNode)) {
            return NodeStream.empty();
        }
        return NodeStream.union(
                NodeStream.fromIterable(KotlinAstUtil.directAnnotationsOf((KotlinNode) node)),
                // expression statements and lambda parameters
                node.children(KtAnnotation.class).descendants(KtUnescapedAnnotation.class),
                // function and type parameters
                node.children(KtParameterModifiers.class).descendants(KtUnescapedAnnotation.class),
                node.children(KtTypeParameterModifiers.class).descendants(KtUnescapedAnnotation.class),
                // file annotations, only on the root node
                node.children(KtFileAnnotation.class).descendants(KtUnescapedAnnotation.class));
    }

    @Override
    protected boolean walkAnnotation(KtUnescapedAnnotation annotation, AnnotationWalkCallbacks callbacks) {
        if (!isSuppressAnnotation(annotation)) {
            return false;
        }
        for (KtValueArgument argument : annotation.descendants(KtValueArgument.class)) {
            for (KtStringLiteral literal : argument.descendants(KtStringLiteral.class)) {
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
        return "@" + sourceName(annotation) + " annotation";
    }

    private static String sourceName(KtUnescapedAnnotation annotation) {
        return StringUtil.substringAfterLast(KotlinAstUtil.getAnnotationSourceText(annotation), '.');
    }

    /** Uses the resolved type if available, else the simple name as written in the source. */
    private static boolean isSuppressAnnotation(KtUnescapedAnnotation annotation) {
        KotlinTypeName type = KotlinNodeTypeData.getType(annotation);
        if (type != null) {
            return SUPPRESS_ANNOTATION_TYPES.contains(type.getFqName());
        }
        String name = sourceName(annotation);
        return "Suppress".equals(name) || "SuppressWarnings".equals(name);
    }

    /** Returns the content of a string literal, or null if it contains a template. */
    private static String plainStringValue(KtStringLiteral literal) {
        String text = literal.getTextDocument().sliceOriginalText(literal.getTextRegion()).toString();
        if (text.indexOf('$') >= 0) {
            return null;
        }
        int delimiterLength = text.startsWith("\"\"\"") ? 3 : 1;
        if (text.length() < 2 * delimiterLength) {
            return null;
        }
        return text.substring(delimiterLength, text.length() - delimiterLength);
    }
}
