/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.objectivec.cpd;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.lang.test.cpd.CpdTextComparisonTest;

class ObjectiveCCpdLexerTest extends CpdTextComparisonTest {


    ObjectiveCCpdLexerTest() {
        super("objectivec", ".m");
    }

    @Test
    void testLongSample() {
        doTest("big_sample");
    }

    @Test
    void testUnicodeEscape() {
        doTest("unicodeEscapeInString");
    }

    /**
     * <a href="https://github.com/pmd/pmd/issues/4394">[objectivec] CPD: Lexical error with regex string literal #4394</a>
     */
    @Test
    void testEscapeSequenceInString() {
        doTest("escapeSequenceInString");
    }

    @Test
    void testUnicodeCharInIdent() {
        doTest("unicodeCharInIdent");
    }

    @Test
    void testTabWidth() {
        doTest("tabWidth");
    }
}
