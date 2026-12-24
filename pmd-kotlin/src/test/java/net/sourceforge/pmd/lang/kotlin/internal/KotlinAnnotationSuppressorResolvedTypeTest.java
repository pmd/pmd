/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtKotlinFile;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtUnescapedAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParsingHelper;
import net.sourceforge.pmd.lang.kotlin.types.InternalApiBridge;
import net.sourceforge.pmd.lang.kotlin.types.KotlinTypeName;
import net.sourceforge.pmd.reporting.ViolationSuppressor;

/**
 * An unused suppression is only reported for annotations that the suppressor recognizes
 * as {@code @Suppress}, so this checks which annotations are recognized.
 */
class KotlinAnnotationSuppressorResolvedTypeTest {

    private static final ViolationSuppressor SUPPRESSOR = KotlinAnnotationSuppressor.ALL_KOTLIN_SUPPRESSORS.get(0);
    private static final String CODE = "@Suppress(\"PMD.Whatever\")\nfun f() {}";

    private static int unusedSuppressors(String fqNameOrNull) {
        KtKotlinFile root = KotlinParsingHelper.DEFAULT.parse(CODE);
        if (fqNameOrNull != null) {
            KtUnescapedAnnotation annotation = root.descendants(KtUnescapedAnnotation.class).first();
            InternalApiBridge.setType(annotation, KotlinTypeName.ofFqName(fqNameOrNull));
        }
        return SUPPRESSOR.getUnusedSuppressors(root).size();
    }

    @Test
    void annotationResolvedToKotlinSuppressIsRecognized() {
        assertEquals(1, unusedSuppressors("kotlin.Suppress"));
    }

    @Test
    void annotationResolvedToJavaSuppressWarningsIsRecognized() {
        assertEquals(1, unusedSuppressors("java.lang.SuppressWarnings"));
    }

    @Test
    void annotationWithSameNameButOtherResolvedTypeIsNotRecognized() {
        assertEquals(0, unusedSuppressors("com.example.Suppress"));
    }
}
