/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.rule.xpath.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class DomainConversionTest {

    @Test
    void loneSurrogatesAreReplaced() {
        assertConverted("\uFFFD", "\uD834");
        assertConverted("\uFFFD", "\uDD1E");
        assertConverted("\uFFFD\uFFFD", "\uD834\uD834");
        assertConverted("\uFFFD\uFFFD", "\uDD1E\uD834");
        assertConverted("\uFFFD\uD834\uDD1E", "\uD834\uD834\uDD1E");
        assertConverted("\uFFFD", new StringBuilder("\uD834"));
        assertConverted("\uFFFD", '\uD834');
    }

    @Test
    void otherTextIsKept() {
        assertConverted("", "");
        assertConverted("a", 'a');
        assertConverted("a\uD834\uDD1Eb", "a\uD834\uDD1Eb");
        assertConverted("a\uD834\uDD1Eb", new StringBuilder("a\uD834\uDD1Eb"));
    }

    private static void assertConverted(String expected, Object value) {
        assertEquals(expected, DomainConversion.getAtomicRepresentation(value).getStringValue());
    }
}
