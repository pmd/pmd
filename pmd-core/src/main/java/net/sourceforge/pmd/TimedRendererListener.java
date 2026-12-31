/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd;

import net.sourceforge.pmd.benchmark.AnalysisTimer;
import net.sourceforge.pmd.benchmark.TimedOperation;
import net.sourceforge.pmd.benchmark.TimedOperationCategory;
import net.sourceforge.pmd.lang.document.TextFile;
import net.sourceforge.pmd.reporting.FileAnalysisListener;
import net.sourceforge.pmd.reporting.GlobalAnalysisListener;
import net.sourceforge.pmd.reporting.ListenerInitializer;
import net.sourceforge.pmd.reporting.Report.ConfigurationError;
import net.sourceforge.pmd.reporting.Report.ProcessingError;
import net.sourceforge.pmd.reporting.Report.SuppressedViolation;
import net.sourceforge.pmd.reporting.RuleViolation;

/**
 * Wraps the listener of a renderer to measure the time spent in it
 * as {@link TimedOperationCategory#REPORTING}.
 */
final class TimedRendererListener implements GlobalAnalysisListener {

    private final GlobalAnalysisListener delegate;
    private final AnalysisTimer timer;

    TimedRendererListener(GlobalAnalysisListener delegate, AnalysisTimer timer) {
        this.delegate = delegate;
        this.timer = timer;
    }

    private TimedOperation startReporting() {
        return timer.startOperation(TimedOperationCategory.REPORTING);
    }

    @Override
    public ListenerInitializer initializer() {
        return delegate.initializer();
    }

    @Override
    public FileAnalysisListener startFileAnalysis(TextFile file) {
        try (TimedOperation ignored = startReporting()) {
            return new TimedFileListener(delegate.startFileAnalysis(file));
        }
    }

    @Override
    public void onConfigError(ConfigurationError error) {
        try (TimedOperation ignored = startReporting()) {
            delegate.onConfigError(error);
        }
    }

    @Override
    public void close() throws Exception {
        try (TimedOperation ignored = startReporting()) {
            delegate.close();
        }
    }

    @Override
    public String toString() {
        return "TimedRendererListener[" + delegate + "]";
    }

    private final class TimedFileListener implements FileAnalysisListener {

        private final FileAnalysisListener fileDelegate;

        TimedFileListener(FileAnalysisListener fileDelegate) {
            this.fileDelegate = fileDelegate;
        }

        @Override
        public void onRuleViolation(RuleViolation violation) {
            try (TimedOperation ignored = startReporting()) {
                fileDelegate.onRuleViolation(violation);
            }
        }

        @Override
        public void onSuppressedRuleViolation(SuppressedViolation violation) {
            try (TimedOperation ignored = startReporting()) {
                fileDelegate.onSuppressedRuleViolation(violation);
            }
        }

        @Override
        public void onError(ProcessingError error) {
            try (TimedOperation ignored = startReporting()) {
                fileDelegate.onError(error);
            }
        }

        @Override
        public void close() throws Exception {
            try (TimedOperation ignored = startReporting()) {
                fileDelegate.close();
            }
        }

        @Override
        public String toString() {
            return "TimedFileListener[" + fileDelegate + "]";
        }
    }
}
