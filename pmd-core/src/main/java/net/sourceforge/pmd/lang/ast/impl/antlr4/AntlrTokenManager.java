/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.ast.impl.antlr4;

import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.Lexer;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.antlr.v4.runtime.Token;

import net.sourceforge.pmd.lang.TokenManager;
import net.sourceforge.pmd.lang.ast.LexException;
import net.sourceforge.pmd.lang.document.Chars;
import net.sourceforge.pmd.lang.document.TextDocument;

/**
 * Generic token manager implementation for all Antlr lexers.
 */
public class AntlrTokenManager implements TokenManager<AntlrToken> {

    private final Lexer lexer;
    private final TextDocument textDoc;
    private final Chars text;
    private int lastCodePointOffset;
    private int lastCharOffset;
    private AntlrToken previousToken;


    public AntlrTokenManager(final Lexer lexer, final TextDocument textDocument) {
        this.lexer = lexer;
        this.textDoc = textDocument;
        this.text = textDocument.getText();
        resetListeners();
    }

    @Override
    public AntlrToken getNextToken() {
        AntlrToken nextToken = getNextTokenFromAnyChannel();
        while (!nextToken.isDefault()) {
            nextToken = getNextTokenFromAnyChannel();
        }
        return nextToken;
    }

    private AntlrToken getNextTokenFromAnyChannel() {
        final AntlrToken previousComment = previousToken != null && previousToken.isHidden() ? previousToken : null;
        final Token antlrToken = lexer.nextToken();
        final int startCp = antlrToken.getStartIndex();
        final int endCp = Math.max(startCp, antlrToken.getStopIndex() + 1); // exclusive
        final int startOffset = toUtf16Offset(startCp);
        final int endOffset = toUtf16Offset(endCp);
        final AntlrToken currentToken = new AntlrToken(antlrToken, previousComment, textDoc, startOffset, endOffset);
        if (previousToken != null) {
            previousToken.next = currentToken;
        }
        previousToken = currentToken;

        return currentToken;
    }

    private int toUtf16Offset(int codePointOffset) {
        if (codePointOffset < 0) {
            return codePointOffset;
        }
        if (codePointOffset < lastCodePointOffset) {
            lastCodePointOffset = 0;
            lastCharOffset = 0;
        }
        int len = text.length();
        while (lastCodePointOffset < codePointOffset && lastCharOffset < len) {
            if (lastCharOffset + 1 < len
                && Character.isSurrogatePair(text.charAt(lastCharOffset), text.charAt(lastCharOffset + 1))) {
                lastCharOffset += 2;
            } else {
                lastCharOffset++;
            }
            lastCodePointOffset++;
        }
        return lastCharOffset;
    }

    private void resetListeners() {
        lexer.removeErrorListeners();
        lexer.addErrorListener(new ErrorHandler());
    }

    private final class ErrorHandler extends BaseErrorListener {

        @Override
        public void syntaxError(final Recognizer<?, ?> recognizer,
                                final Object offendingSymbol,
                                final int line,
                                final int charPositionInLine,
                                final String msg,
                                final RecognitionException ex) {
            throw new LexException(line, charPositionInLine + 1, textDoc.getFileId(), msg, ex);
        }
    }

}
