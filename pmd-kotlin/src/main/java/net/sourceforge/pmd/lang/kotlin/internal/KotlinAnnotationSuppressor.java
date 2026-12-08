/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.internal;

import static net.sourceforge.pmd.util.CollectionUtil.listOf;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.ast.NodeStream;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinNode;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtFileAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtKotlinFile;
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

/**
 * Suppresses violations with {@code @Suppress("PMD")}, {@code @Suppress("PMD.RuleName")}
 * and {@code @Suppress("all")}, like {@code @SuppressWarnings} does in Java.
 * Only string literal arguments are considered; constants and string templates are not resolved.
 *
 * @since 7.31.0
 */
public final class KotlinAnnotationSuppressor extends AbstractAnnotationSuppressor<KtUnescapedAnnotation> {

    public static final List<ViolationSuppressor> ALL_KOTLIN_SUPPRESSORS = listOf(new KotlinAnnotationSuppressor());

    private static final Set<String> SUPPRESS_ANNOTATION_TYPES =
            new HashSet<>(Arrays.asList("kotlin.Suppress", "java.lang.SuppressWarnings"));

    private KotlinAnnotationSuppressor() {
        super(KtUnescapedAnnotation.class);
    }

    @Override
    protected NodeStream<KtUnescapedAnnotation> getAnnotations(Node node) {
        if (!(node instanceof KotlinNode)) {
            return NodeStream.empty();
        }
        List<KtUnescapedAnnotation> result = new ArrayList<>(KotlinAstUtil.directAnnotationsOf((KotlinNode) node));
        // annotations written directly on the node: expression statements ("@Suppress(...) a.b().c()")
        // and variable declarations such as lambda parameters
        node.children(KtAnnotation.class).descendants(KtUnescapedAnnotation.class).forEach(result::add);
        // function and type parameters keep their annotations in their own modifiers nodes
        node.children(KtParameterModifiers.class).descendants(KtUnescapedAnnotation.class).forEach(result::add);
        node.children(KtTypeParameterModifiers.class).descendants(KtUnescapedAnnotation.class).forEach(result::add);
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
        return "@" + KotlinAstUtil.simpleNameOf(KotlinAstUtil.getAnnotationSourceText(annotation)) + " annotation";
    }

    /**
     * Uses the resolved type of the annotation when type information is available. Otherwise
     * falls back to the simple name as written in the source.
     */
    private static boolean isSuppressAnnotation(KtUnescapedAnnotation annotation) {
        KotlinTypeName type = KotlinNodeTypeData.getType(annotation);
        if (type != null) {
            return SUPPRESS_ANNOTATION_TYPES.contains(type.getFqName());
        }
        String name = KotlinAstUtil.simpleNameOf(KotlinAstUtil.getAnnotationSourceText(annotation));
        return "Suppress".equals(name) || "SuppressWarnings".equals(name);
    }

    /** Returns the content of a string literal without templates, or null if it has any. */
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
