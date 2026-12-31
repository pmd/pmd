/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.ast.impl.antlr4;

import org.antlr.v4.runtime.ANTLRErrorListener;
import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;

import net.sourceforge.pmd.lang.ast.FileAnalysisException;
import net.sourceforge.pmd.lang.ast.LexException;
import net.sourceforge.pmd.lang.ast.ParseException;
import net.sourceforge.pmd.lang.ast.Parser;
import net.sourceforge.pmd.lang.document.Chars;
import net.sourceforge.pmd.lang.document.FileLocation;
import net.sourceforge.pmd.lang.document.TextDocument;
import net.sourceforge.pmd.lang.document.TextRegion;

/**
 * Error listener to be used during lexing and parsing with ANTLR.
 * It collects multiple errors as suppressed exceptions. After parsing
 * is done, the error state should be checked ({@link #hasErrors()})
 * and the exception should be thrown ({@link #getException()}).
 *
 * <p>Use {@link #lexerErrorListener()} and {@link #parserErrorListener()}
 * for registering the error listeners with ANTLR.</p>
 *
 * @since 7.26.0
 */
public class AntlrErrorListener {
    private final Parser.ParserTask task;
    private FileAnalysisException exception;

    public AntlrErrorListener(Parser.ParserTask task) {
        this.task = task;
    }

    public void addException(FileAnalysisException exception) {
        if (this.exception == null) {
            this.exception = exception;
        } else {
            this.exception.addSuppressed(exception);
        }
    }

    public boolean hasErrors() {
        return exception != null;
    }

    public FileAnalysisException getException() {
        return exception;
    }

    /**
     * Records an ANTLR syntax error as a {@link LexException}.
     */
    public ANTLRErrorListener lexerErrorListener() {
        return new BaseErrorListener() {
            @Override
            public void syntaxError(Recognizer<?, ?> recognizer, Object offendingSymbol,
                                    int line, int charPositionInLine,
                                    String msg, RecognitionException e) {
                addException(new LexException(line, charColumn(task.getTextDocument(), line, charPositionInLine), task.getFileId(), msg, e));
            }
        };
    }

    /**
     * Records an ANTLR syntax error as a {@link ParseException}.
     */
    public ANTLRErrorListener parserErrorListener() {
        return new BaseErrorListener() {
            @Override
            public void syntaxError(Recognizer<?, ?> recognizer, Object offendingSymbol,
                                    int line, int charPositionInLine,
                                    String msg, RecognitionException e) {
                ParseException parseException = new ParseException(msg)
                        .withLocation(FileLocation.caret(task.getFileId(), line, charColumn(task.getTextDocument(), line, charPositionInLine)));
                if (e != null) {
                    parseException.initCause(e);
                }
                addException(parseException);
            }
        };
    }

    /**
     * Converts an ANTLR column, which counts code points, into a PMD column,
     * which counts chars. The two differ only after a supplementary character
     * (eg most emoji) earlier on the same line.
     *
     * @param textDoc            The document being parsed
     * @param line               1-based line number reported by ANTLR
     * @param charPositionInLine 0-based code point column reported by ANTLR
     *
     * @return 1-based char column
     */
    static int charColumn(TextDocument textDoc, int line, int charPositionInLine) {
        try {
            TextRegion lineRegion = textDoc.createLineRange(line, line);
            Chars lineText = textDoc.sliceTranslatedText(lineRegion);
            int codePointsInLine = Character.codePointCount(lineText, 0, lineText.length());
            int clamped = Math.max(0, Math.min(charPositionInLine, codePointsInLine));
            return Character.offsetByCodePoints(lineText, 0, clamped) + 1;
        } catch (RuntimeException e) {
            return charPositionInLine + 1;
        }
    }
}
