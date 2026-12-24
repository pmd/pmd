/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.lang.document.FileLocation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtFunctionDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtKotlinFile;

class KotlinParserEmojiLocationTest {

    @Test
    void testReportLocationAfterEmoji() {
        String code = "val s = \"\uD83D\uDE00\uD83D\uDE00\"\n\nfun foo() {}\n";
        KtKotlinFile root = KotlinParsingHelper.DEFAULT.parse(code);
        KtFunctionDeclaration fn = root.descendants(KtFunctionDeclaration.class).first();
        assertNotNull(fn);

        FileLocation loc = fn.getReportLocation();
        assertEquals(3, loc.getStartLine());
        assertEquals(1, loc.getStartColumn());
        assertEquals(3, loc.getEndLine());
        assertEquals(13, loc.getEndColumn());
    }
}
