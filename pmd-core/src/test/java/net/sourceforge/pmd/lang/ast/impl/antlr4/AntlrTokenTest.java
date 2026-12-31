/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.ast.impl.antlr4;

import static net.sourceforge.pmd.PmdCoreTestUtils.dummyVersion;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.Lexer;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.TokenSource;
import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.lang.document.TextDocument;

class AntlrTokenTest {

    /**
     * https://github.com/pmd/pmd/issues/7585
     * ANTLR reports code point indexes, so a supplementary character
     * must not shift the region of the following tokens.
     */
    @Test
    void testRegionAfterEmoji() {
        //            0123456789...
        String source = "let a = \"\uD83D\uDE00\"\nlet x = tryIt()\n";
        TextDocument doc = TextDocument.readOnlyString(source, dummyVersion());

        // "tryIt" starts at code point offset 20, char offset 21
        AntlrToken token = new AntlrToken(new DummyToken("tryIt", 20, 24, 2, 8), null, doc);

        assertEquals(source.indexOf("tryIt"), token.getRegion().getStartOffset());
        assertEquals(source.indexOf("tryIt") + "tryIt".length(), token.getRegion().getEndOffset());
        assertEquals(2, token.getReportLocation().getStartLine());
        assertEquals(9, token.getReportLocation().getStartColumn());
    }

    @Test
    void testCharColumnAfterEmoji() {
        TextDocument doc = TextDocument.readOnlyString("let a = \"\uD83D\uDE00\"; let x = 1;\n", dummyVersion());

        // ANTLR reports the code point column of "let x", PMD columns count chars
        int codePointColumn = "let a = \"\uD83D\uDE00\"; ".codePointCount(0, "let a = \"\uD83D\uDE00\"; ".length());
        assertEquals("let a = \"\uD83D\uDE00\"; ".length() + 1,
                     AntlrErrorListener.charColumn(doc, 1, codePointColumn));
    }

    private static class DummyToken implements Token {

        private final String text;
        private final int startIndex;
        private final int stopIndex;
        private final int line;
        private final int charPositionInLine;

        DummyToken(String text, int startIndex, int stopIndex, int line, int charPositionInLine) {
            this.text = text;
            this.startIndex = startIndex;
            this.stopIndex = stopIndex;
            this.line = line;
            this.charPositionInLine = charPositionInLine;
        }

        @Override
        public String getText() {
            return text;
        }

        @Override
        public int getType() {
            return 1;
        }

        @Override
        public int getLine() {
            return line;
        }

        @Override
        public int getCharPositionInLine() {
            return charPositionInLine;
        }

        @Override
        public int getChannel() {
            return Lexer.DEFAULT_TOKEN_CHANNEL;
        }

        @Override
        public int getTokenIndex() {
            return 0;
        }

        @Override
        public int getStartIndex() {
            return startIndex;
        }

        @Override
        public int getStopIndex() {
            return stopIndex;
        }

        @Override
        public TokenSource getTokenSource() {
            return null;
        }

        @Override
        public CharStream getInputStream() {
            return null;
        }
    }
}
