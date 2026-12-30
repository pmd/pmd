/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.ast;

import java.util.Objects;

import net.sourceforge.pmd.benchmark.AnalysisTimer;
import net.sourceforge.pmd.lang.LanguageProcessor;
import net.sourceforge.pmd.lang.LanguageProcessorRegistry;
import net.sourceforge.pmd.lang.LanguageVersion;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.document.TextDocument;
import net.sourceforge.pmd.util.AssertionUtil;

/**
 * Produces an AST from a source file. Instances of this interface must
 * be stateless (which makes them trivially threadsafe).
 */
public interface Parser {

    /**
     * Parses an entire tree for this language. This may perform some
     * semantic analysis, like name resolution.
     *
     * @param task Description of the parsing task
     *
     * @return The root of the tree corresponding to the source code.
     *
     * @throws IllegalArgumentException If the language version of the
     *                                  parsing task is for an incorrect language
     * @throws FileAnalysisException    If any error occurs
     */
    RootNode parse(ParserTask task) throws FileAnalysisException;


    /**
     * Parameters passed to a parsing task.
     */
    final class ParserTask {

        private final TextDocument textDoc;
        private final SemanticErrorReporter reporter;
        private final LanguageProcessorRegistry lpRegistry;
        private final AnalysisTimer timer;

        /**
         * Creates a new task that doesn't measure time.
         */
        public ParserTask(TextDocument textDoc, SemanticErrorReporter reporter, LanguageProcessorRegistry lpRegistry) {
            this(textDoc, reporter, lpRegistry, AnalysisTimer.noop());
        }

        /**
         * Creates a new task.
         *
         * @param timer Timer to measure the time spent in the processing stages of the parser
         *
         * @since 7.32.0
         */
        public ParserTask(TextDocument textDoc, SemanticErrorReporter reporter, LanguageProcessorRegistry lpRegistry, AnalysisTimer timer) {
            this.textDoc = AssertionUtil.requireParamNotNull("Text document", textDoc);
            this.reporter = AssertionUtil.requireParamNotNull("reporter", reporter);
            this.lpRegistry = AssertionUtil.requireParamNotNull("lpRegistry", lpRegistry);
            this.timer = AssertionUtil.requireParamNotNull("timer", timer);
            Objects.requireNonNull(lpRegistry.getProcessor(textDoc.getLanguageVersion().getLanguage()));
        }


        public LanguageVersion getLanguageVersion() {
            return textDoc.getLanguageVersion();
        }

        public FileId getFileId() {
            return textDoc.getFileId();
        }

        /**
         * The text document to parse.
         */
        public TextDocument getTextDocument() {
            return textDoc;
        }

        /**
         * The full text of the file to parse.
         */
        public String getSourceText() {
            return getTextDocument().getText().toString();
        }

        /**
         * The error reporter for semantic checks.
         */
        public SemanticErrorReporter getReporter() {
            return reporter;
        }

        public LanguageProcessorRegistry getLpRegistry() {
            return lpRegistry;
        }

        public LanguageProcessor getLanguageProcessor() {
            return lpRegistry.getProcessor(getLanguageVersion().getLanguage());
        }

        /**
         * The timer of the analysis. Parsers can use it to measure the time of their processing
         * stages, see {@link AnalysisTimer#bench(String, Runnable)}. This is a noop timer
         * if time is not tracked.
         *
         * @since 7.32.0
         */
        public AnalysisTimer getTimer() {
            return timer;
        }

        public ParserTask withTextDocument(TextDocument textDocument) {
            return new ParserTask(
                textDocument,
                this.reporter,
                this.lpRegistry,
                this.timer
            );
        }
    }


}
