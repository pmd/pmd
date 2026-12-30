/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang;

import java.util.Collections;
import java.util.List;

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import net.sourceforge.pmd.benchmark.TimeTrackerSession;
import net.sourceforge.pmd.cache.internal.AnalysisCache;
import net.sourceforge.pmd.lang.document.TextFile;
import net.sourceforge.pmd.lang.rule.internal.RuleSets;
import net.sourceforge.pmd.reporting.GlobalAnalysisListener;
import net.sourceforge.pmd.util.log.PmdReporter;

/**
 * Stateful object managing the analysis for a given language.
 *
 * @author Clément Fournier
 */
public interface LanguageProcessor extends AutoCloseable {

    /**
     * A collection of extension points implemented by the language.
     */
    @NonNull LanguageVersionHandler services();

    /**
     * Launch the analysis based on the given {@link AnalysisTask analysis task}.
     * The analysis only has to completion after the return value has been closed,
     * as this method may launch background threads to perform the analysis and
     * return without blocking. In that case the returned Closeable will join the
     * analysis threads when being closed.
     *
     * @param analysisTask Configuration of the analysis
     *
     * @return A closeable - the analysis is only ended when the close method returns.
     */
    @NonNull AutoCloseable launchAnalysis(
        @NonNull AnalysisTask analysisTask
    );

    /**
     * The language of this processor.
     */
    @NonNull PmdCapableLanguage getLanguage();

    /**
     * The language version that was configured when creating this processor.
     */
    @NonNull LanguageVersion getLanguageVersion();

    /**
     * Configuration of an analysis, as given to {@link #launchAnalysis(AnalysisTask)}.
     * This includes eg the set of files to process (which may be of various languages),
     * the cache manager, and the rulesets.
     */
    class AnalysisTask {

        private final RuleSets rulesets;
        private final List<TextFile> files;
        private final GlobalAnalysisListener listener;
        private final int threadCount;
        private final AnalysisCache analysisCache;
        private final PmdReporter messageReporter;
        private final LanguageProcessorRegistry lpRegistry;
        private final @Nullable TimeTrackerSession timeTrackerSession;


        /**
         * Create a new task. This constructor is internal and will be
         * called by PMD.
         *
         * @internalApi None of this is published API, and compatibility can be broken anytime! Use this only at your own risk.
         */
        AnalysisTask(RuleSets rulesets,
                            List<TextFile> files,
                            GlobalAnalysisListener listener,
                            int threadCount,
                            AnalysisCache analysisCache,
                            PmdReporter messageReporter,
                            LanguageProcessorRegistry lpRegistry,
                            @Nullable TimeTrackerSession timeTrackerSession) {
            this.rulesets = rulesets;
            this.files = files;
            this.listener = listener;
            this.threadCount = threadCount;
            this.analysisCache = analysisCache;
            this.messageReporter = messageReporter;
            this.lpRegistry = lpRegistry;
            this.timeTrackerSession = timeTrackerSession;
        }

        public RuleSets getRulesets() {
            return rulesets;
        }

        public List<TextFile> getFiles() {
            return Collections.unmodifiableList(files);
        }

        public GlobalAnalysisListener getListener() {
            return listener;
        }

        public int getThreadCount() {
            return threadCount;
        }

        public AnalysisCache getAnalysisCache() {
            return analysisCache;
        }

        public PmdReporter getMessageReporter() {
            return messageReporter;
        }

        public LanguageProcessorRegistry getLpRegistry() {
            return lpRegistry;
        }

        /**
         * The time tracking session of the analysis, null if time is not tracked.
         */
        @Nullable TimeTrackerSession getTimeTrackerSession() {
            return timeTrackerSession;
        }

        /**
         * Produce a new analysis task with just different files.
         *
         * @internalApi None of this is published API, and compatibility can be broken anytime! Use this only at your own risk.
         */
        AnalysisTask withFiles(List<TextFile> newFiles) {
            return new AnalysisTask(
                rulesets,
                newFiles,
                listener,
                threadCount,
                analysisCache,
                messageReporter,
                lpRegistry,
                timeTrackerSession
            );
        }
    }


}
