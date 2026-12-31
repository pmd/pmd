/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.rule.xpath.internal;

import org.checkerframework.checker.nullness.qual.Nullable;

import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinNode;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtUnescapedAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.internal.KotlinAstUtil;
import net.sourceforge.pmd.lang.kotlin.types.KotlinNodeTypeData;
import net.sourceforge.pmd.lang.kotlin.types.KotlinTypeName;
import net.sourceforge.pmd.lang.rule.xpath.impl.XPathFunctionException;
import net.sourceforge.pmd.util.StringUtil;

/**
 * XPath function {@code pmd-kotlin:hasAnnotation(className)}.
 *
 * <p>Returns {@code true} when the context node carries an annotation whose name
 * matches {@code className}.  The function is useful on declaration nodes such as
 * {@code functionDeclaration}, {@code propertyDeclaration}, {@code classDeclaration},
 * and {@code objectDeclaration}.
 *
 * <p><b>Name matching rules</b> (checked in order):
 * <ol>
 *   <li>If kotlin-type-mapper resolved the annotation FQN, the {@code @TypeName}
 *       attribute on child {@code UnescapedAnnotation} nodes is used for an exact
 *       FQN match, or a simple-name match when {@code className} itself is a simple
 *       name (no dots).</li>
 *   <li>Falls back to KotlinNodeTypeData on the declaration node, with the same
 *       FQN-or-simple-name rule.</li>
 *   <li>Falls back to the annotation name <em>as written in source</em> (via text region);
 *       only used when {@code className} is a simple name, since source text alone
 *       cannot confirm a FQN match without type resolution.</li>
 * </ol>
 *
 * <p>Both a fully-qualified name (e.g. {@code 'javax.persistence.Column'}) and a
 * simple name (e.g. {@code 'Column'}) are accepted. A simple-name query matches any
 * annotation whose simple name is the same, regardless of package. A fully-qualified
 * query only matches when the annotation's FQN was actually resolved (or written out
 * in source) and equals {@code className} exactly -- it never matches a different
 * package sharing the same simple name.</p>
 *
 * <p>Example XPath:
 * <pre>{@code
 * //functionDeclaration[pmd-kotlin:hasAnnotation('Deprecated')]
 * //propertyDeclaration[pmd-kotlin:hasAnnotation('javax.persistence.Column')]
 * //classDeclaration[pmd-kotlin:hasAnnotation('org.springframework.stereotype.Service')]
 * }</pre>
 *
 * @since 7.28.0
 */
public final class KotlinHasAnnotationFunction extends BaseKotlinXPathFunction {

    public static final KotlinHasAnnotationFunction INSTANCE = new KotlinHasAnnotationFunction();

    private KotlinHasAnnotationFunction() {
        super("hasAnnotation");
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
        return new HasAnnotationFunctionCall();
    }

    private static final class HasAnnotationFunctionCall implements FunctionCall {

        @Override
        public Object call(@Nullable Node contextNode, Object[] arguments) throws XPathFunctionException {
            if (!(contextNode instanceof KotlinNode)) {
                return false;
            }
            String className = (String) arguments[0];
            String simpleName = StringUtil.substringAfterLast(className, '.');
            KotlinNode declNode = (KotlinNode) contextNode;

            return checkAnnotationChildrenByTypeName(declNode, className, simpleName)
                    || matchesAnnotationFqNames(declNode, className, simpleName)
                    || (!className.contains(".") && checkAnnotationChildrenBySourceText(declNode, className, simpleName));
        }

        private static boolean matchesAnnotationFqNames(
                KotlinNode declNode, String className, String simpleName) {
            for (String fqn : KotlinNodeTypeData.getAnnotationFqNames(declNode)) {
                if (fqn.equals(className) || (!className.contains(".") && StringUtil.substringAfterLast(fqn, '.').equals(simpleName))) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Looks among {@code declNode}'s direct annotations (see {@link KotlinAstUtil#directAnnotationsOf})
     * for one whose {@code @TypeName} (FQN set by kotlin-type-mapper) matches
     * {@code className} or its simple-name suffix.
     */
    private static boolean checkAnnotationChildrenByTypeName(
            KotlinNode declNode, String className, String simpleName) {
        for (KtUnescapedAnnotation ann : KotlinAstUtil.directAnnotationsOf(declNode)) {
            KotlinTypeName type = KotlinNodeTypeData.getType(ann);
            if (type != null) {
                String fqName = type.getFqName();
                if (fqName.equals(className) || (!className.contains(".") && StringUtil.substringAfterLast(fqName, '.').equals(simpleName))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Looks among {@code declNode}'s direct annotations (see {@link KotlinAstUtil#directAnnotationsOf})
     * for one whose name <em>as written in source</em> (via text region) matches
     * {@code className} or its simple-name suffix.
     */
    private static boolean checkAnnotationChildrenBySourceText(
            KotlinNode declNode, String className, String simpleName) {
        for (KtUnescapedAnnotation ann : KotlinAstUtil.directAnnotationsOf(declNode)) {
            String writtenName = KotlinAstUtil.getAnnotationSourceText(ann);
            if (writtenName.equals(className) || StringUtil.substringAfterLast(writtenName, '.').equals(simpleName)) {
                return true;
            }
        }
        return false;
    }

}
