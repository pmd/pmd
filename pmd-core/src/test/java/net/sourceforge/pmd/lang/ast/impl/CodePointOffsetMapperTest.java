/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.ast.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.lang.document.TextRegion;

class CodePointOffsetMapperTest {

    @Test
    void bmpTextIsIdentity() {
        String text = "func a() {\n  return 1;\n}";
        CodePointOffsetMapper mapper = CodePointOffsetMapper.of(text);
        assertSame(mapper, CodePointOffsetMapper.of("plain ascii"));
        assertEquals(0, mapper.toUtf16Offset(0));
        assertEquals(text.length(), mapper.toUtf16Offset(text.length()));
        assertEquals(-1, mapper.toUtf16Offset(-1));
    }

    @Test
    void mapsSingleAndAdjacentSupplementaryCharacters() {
        String text = "a\uD83D\uDE00\uD83D\uDE01b\nxyz";
        CodePointOffsetMapper mapper = CodePointOffsetMapper.of(text);

        assertEquals(0, mapper.toUtf16Offset(0)); // 'a'
        assertEquals(1, mapper.toUtf16Offset(1)); // first emoji
        assertEquals(3, mapper.toUtf16Offset(2)); // second emoji
        assertEquals(5, mapper.toUtf16Offset(3)); // 'b'
        assertEquals(6, mapper.toUtf16Offset(4)); // '\n'
        assertEquals(7, mapper.toUtf16Offset(5)); // 'x'
        assertEquals(text.length(), mapper.toUtf16Offset(text.codePointCount(0, text.length())));

        TextRegion emojiRegion = mapper.regionFromCodePoints(1, 3);
        assertEquals("\uD83D\uDE00\uD83D\uDE01", text.substring(emojiRegion.getStartOffset(), emojiRegion.getEndOffset()));

        TextRegion nextLine = mapper.regionFromCodePoints(5, 8);
        assertEquals("xyz", text.substring(nextLine.getStartOffset(), nextLine.getEndOffset()));
    }

    @Test
    void unpairedSurrogateDoesNotShiftFollowingOffsets() {
        String text = "a\uD83Db";
        CodePointOffsetMapper mapper = CodePointOffsetMapper.of(text);

        assertEquals(0, mapper.toUtf16Offset(0));
        assertEquals(1, mapper.toUtf16Offset(1));
        assertEquals(2, mapper.toUtf16Offset(2));
        assertEquals(3, mapper.toUtf16Offset(3));
    }
}
