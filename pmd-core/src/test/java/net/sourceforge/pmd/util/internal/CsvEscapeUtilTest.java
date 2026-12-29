/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.util.internal;

import static net.sourceforge.pmd.util.internal.CsvEscapeUtil.quoteAndEscapeCsvColumn;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CsvEscapeUtilTest {

    @Test
    void nullAndEmpty() {
        assertEquals("\"\"", quoteAndEscapeCsvColumn(null));
        assertEquals("\"\"", quoteAndEscapeCsvColumn(""));
    }

    @Test
    void plainValuesAreOnlyQuoted() {
        assertEquals("\"Foo.java\"", quoteAndEscapeCsvColumn("Foo.java"));
        assertEquals("\"/path/to/Foo.java\"", quoteAndEscapeCsvColumn("/path/to/Foo.java"));
        assertEquals("\"Foo=1+2.java\"", quoteAndEscapeCsvColumn("Foo=1+2.java"));
        assertEquals("\"  Foo.java\"", quoteAndEscapeCsvColumn("  Foo.java"));
        assertEquals("\"   \"", quoteAndEscapeCsvColumn("   "));
    }

    @Test
    void quotesAndSeparatorsAreEscaped() {
        assertEquals("\"a,b\"", quoteAndEscapeCsvColumn("a,b"));
        assertEquals("\"a\"\"b\"", quoteAndEscapeCsvColumn("a\"b"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"=1+2", "+1+2", "-1+2", "@SUM(A1)"})
    void formulaCharactersArePrefixed(String value) {
        assertEquals("\"'" + value + "\"", quoteAndEscapeCsvColumn(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {" =1+2", "   +1+2", " \u00A0-1+2", "\u3000@SUM(A1)", "\n=1+2"})
    void formulaCharactersAfterLeadingWhitespaceArePrefixed(String value) {
        assertEquals("\"'" + value + "\"", quoteAndEscapeCsvColumn(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\t", "\tFoo.java", "\t=1+2", "\r", "\rFoo.java", " \tFoo.java"})
    void leadingTabOrCarriageReturnIsPrefixed(String value) {
        assertEquals("\"'" + value + "\"", quoteAndEscapeCsvColumn(value));
    }
}
