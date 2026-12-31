/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.benchmark;

import java.util.function.Supplier;

import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Measures the time spent on the different sections of a single PMD analysis.
 * The timer belongs to a {@link net.sourceforge.pmd.PmdAnalysis}, analyses
 * running in parallel don't share their timers.
 *
 * <p>Timers are thread-safe: operations can be tracked from several threads.
 * An operation must be closed on the thread that started it, and nested operations
 * must be closed before the enclosing one. Use try-with-resources to ensure that:
 *
 * <pre>{@code
 * try (TimedOperation ignored = timer.startOperation(TimedOperationCategory.PARSER)) {
 *     // the code to measure
 * }
 * }</pre>
 *
 * <p>This interface is not meant to be implemented by clients.
 *
 * @see net.sourceforge.pmd.PMDConfiguration#setBenchmark(boolean)
 * @see net.sourceforge.pmd.PmdAnalysis#getTimingReport()
 * @since 7.32.0
 */
public interface AnalysisTimer {

    /**
     * Starts tracking an operation.
     *
     * @param category The category under which to track the operation.
     *
     * @return The operation, which must be closed when it is finished.
     */
    default TimedOperation startOperation(TimedOperationCategory category) {
        return startOperation(category, null);
    }

    /**
     * Starts tracking an operation.
     *
     * @param category The category under which to track the operation.
     * @param label    A label to be added to the category. Allows to differentiate measures within a single category.
     *
     * @return The operation, which must be closed when it is finished.
     */
    TimedOperation startOperation(TimedOperationCategory category, @Nullable String label);

    /**
     * Returns true if this timer actually measures time.
     */
    boolean isEnabled();

    /**
     * Runs the given action and tracks it as {@link TimedOperationCategory#LANGUAGE_SPECIFIC_PROCESSING}.
     *
     * @param label  The label of the processing stage
     * @param action The action to measure
     */
    default void bench(String label, Runnable action) {
        try (TimedOperation ignored = startOperation(TimedOperationCategory.LANGUAGE_SPECIFIC_PROCESSING, label)) {
            action.run();
        }
    }

    /**
     * Runs the given action and tracks it as {@link TimedOperationCategory#LANGUAGE_SPECIFIC_PROCESSING}.
     *
     * @param label  The label of the processing stage
     * @param action The action to measure
     *
     * @return The result of the action
     */
    default <T> T bench(String label, Supplier<T> action) {
        try (TimedOperation ignored = startOperation(TimedOperationCategory.LANGUAGE_SPECIFIC_PROCESSING, label)) {
            return action.get();
        }
    }

    /**
     * Returns a timer that doesn't measure anything.
     */
    static AnalysisTimer noop() {
        return NoopAnalysisTimer.INSTANCE;
    }
}
