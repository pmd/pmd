/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.python.cpd;

import java.util.regex.Pattern;

import net.sourceforge.pmd.cpd.CpdLanguageProperties;
import net.sourceforge.pmd.cpd.impl.BaseTokenFilter;
import net.sourceforge.pmd.cpd.impl.JavaccCpdLexer;
import net.sourceforge.pmd.lang.LanguagePropertyBundle;
import net.sourceforge.pmd.lang.TokenManager;
import net.sourceforge.pmd.lang.ast.impl.javacc.CharStream;
import net.sourceforge.pmd.lang.ast.impl.javacc.JavaccToken;
import net.sourceforge.pmd.lang.ast.impl.javacc.JavaccTokenDocument.TokenDocumentBehavior;
import net.sourceforge.pmd.lang.document.TextDocument;
import net.sourceforge.pmd.lang.python.ast.PythonTokenKinds;

/**
 * The Python tokenizer.
 *
 * <p>Note: This class has been called PythonTokenizer in PMD 6</p>.
 */
public class PythonCpdLexer extends JavaccCpdLexer {

    private static final Pattern STRING_NL_ESCAPE = Pattern.compile("\\\\\\r?\\n");

    private static final TokenDocumentBehavior TOKEN_BEHAVIOR = new TokenDocumentBehavior(PythonTokenKinds.TOKEN_NAMES);

    private final boolean ignoreImports;

    public PythonCpdLexer(LanguagePropertyBundle properties) {
        ignoreImports = properties.getProperty(CpdLanguageProperties.CPD_IGNORE_IMPORTS);
    }

    @Override
    protected TokenManager<JavaccToken> makeLexerImpl(TextDocument doc) {
        return PythonTokenKinds.newTokenManager(CharStream.create(doc, TOKEN_BEHAVIOR));
    }

    @Override
    protected TokenManager<JavaccToken> filterTokenStream(TokenManager<JavaccToken> tokenManager) {
        return new PythonTokenFilter(tokenManager, ignoreImports);
    }

    @Override
    protected String getImage(JavaccToken token) {
        switch (token.kind) {
        case PythonTokenKinds.SINGLE_STRING:
        case PythonTokenKinds.SINGLE_STRING2:
        case PythonTokenKinds.SINGLE_BSTRING:
        case PythonTokenKinds.SINGLE_BSTRING2:
        case PythonTokenKinds.SINGLE_USTRING:
        case PythonTokenKinds.SINGLE_USTRING2:
            // linebreak escapes, only for single-quoted strings
            // todo other escapes?
            return STRING_NL_ESCAPE.matcher(token.getImage()).replaceAll("");
        default:
            return token.getImage();
        }
    }

    /**
     * Skips Python import statements if configured. Python's tokenizer skips newlines and
     * explicit line continuations, so statement boundaries are recovered from token lines
     * and parenthesis nesting.
     */
    private static final class PythonTokenFilter extends BaseTokenFilter<JavaccToken> {

        private final boolean ignoreImports;
        private boolean discardingImports;
        private boolean discardCurrent;
        private int lastTokenKind = -1;
        private int lastTokenLine;
        private int parenDepth;

        PythonTokenFilter(TokenManager<JavaccToken> tokenManager, boolean ignoreImports) {
            super(tokenManager);
            this.ignoreImports = ignoreImports;
        }

        @Override
        protected void analyzeTokens(JavaccToken currentToken, Iterable<JavaccToken> remainingTokens) {
            discardCurrent = false;
            int kind = currentToken.getKind();
            int line = currentToken.getReportLocation().getStartLine();

            if (ignoreImports) {
                analyzeImportToken(currentToken, kind, line);
            }
            updatePosition(kind, line);
        }

        private void analyzeImportToken(JavaccToken currentToken, int kind, int line) {
            boolean atStatementStart = isStatementStart(currentToken, line);

            if (!discardingImports) {
                if (atStatementStart && isImportStart(kind)) {
                    startImport(line);
                }
                return;
            }

            if (atStatementStart) {
                // The current token begins a new statement and is not part of the import.
                discardingImports = false;
                if (isImportStart(kind)) {
                    startImport(line);
                }
                return;
            }

            if (kind == PythonTokenKinds.SEMICOLON && parenDepth == 0) {
                // Discard the semicolon that terminates the import, then stop.
                discardingImports = false;
                discardCurrent = true;
            }
        }

        private boolean isStatementStart(JavaccToken currentToken, int line) {
            if (lastTokenKind == -1) {
                return true;
            }
            if (lastTokenKind == PythonTokenKinds.SEMICOLON && parenDepth == 0) {
                return true;
            }
            return parenDepth == 0 && line > lastTokenLine && !isContinuationLine(line - 1, currentToken);
        }

        private void updatePosition(int kind, int line) {
            if (kind == PythonTokenKinds.LPAREN) {
                parenDepth++;
            } else if (kind == PythonTokenKinds.RPAREN && parenDepth > 0) {
                parenDepth--;
            }
            lastTokenKind = kind;
            lastTokenLine = line;
        }

        private static boolean isImportStart(int kind) {
            return kind == PythonTokenKinds.IMPORT || kind == PythonTokenKinds.FROM;
        }

        private void startImport(int line) {
            discardingImports = true;
            parenDepth = 0;
            lastTokenKind = -1;
            lastTokenLine = line;
        }

        private static boolean isContinuationLine(int line, JavaccToken currentToken) {
            if (line < 1) {
                return false;
            }
            TextDocument doc = currentToken.getDocument().getTextDocument();
            String text = doc.sliceOriginalText(doc.createLineRange(line, line)).toString().trim();
            return !text.startsWith("#") && text.endsWith("\\");
        }

        @Override
        protected boolean isLanguageSpecificDiscarding() {
            return discardingImports || discardCurrent;
        }
    }

}
