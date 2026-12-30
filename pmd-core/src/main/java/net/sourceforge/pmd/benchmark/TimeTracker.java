/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.benchmark;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * A time tracker class to measure time spent on different sections of PMD analysis.
 * The class is thread-aware, allowing to differentiate CPU and wall clock time.
 *
 * <p>The static methods of this class are deprecated. Time tracking belongs to a single analysis now, see
 * {@link net.sourceforge.pmd.PMDConfiguration#setBenchmark(boolean)} and {@link AnalysisTimer}.
 *
 * @author Juan Martín Sotuyo Dodero
 */
public final class TimeTracker {

    /* package */ static final TimedOperation NOOP_TIMED_OPERATION = new TimedOperation() {

        @Override
        public void close() {
            // noop
        }

        @Override
        public void close(final int count) {
         // noop
        }
    };

    /**
     * The session bound to the current thread. {@code null} means the thread
     * is not bound, {@link #DISABLED} means that it is explicitly bound to no session.
     */
    private static final ThreadLocal<TimeTrackerSession> BOUND_SESSION = new ThreadLocal<>();

    /**
     * The most recently started session. This is used by threads that are not
     * bound to a session, e.g. if tracking was started on another thread than
     * the one the analysis runs on.
     */
    private static final AtomicReference<TimeTrackerSession> LAST_STARTED_SESSION = new AtomicReference<>();

    /** Marker for a thread that is explicitly bound to no session. */
    private static final TimeTrackerSession DISABLED = TimeTrackerSession.disabled();

    private TimeTracker() {
        throw new AssertionError("Can't instantiate utility class");
    }

    /**
     * Returns the session operations of the current thread should be tracked in,
     * or null if time is not tracked.
     */
    /* package */ static TimeTrackerSession currentSession() {
        TimeTrackerSession session = BOUND_SESSION.get();
        if (session == null) {
            session = LAST_STARTED_SESSION.get();
        }
        return session == null || session.isStopped() ? null : session;
    }

    /**
     * Binds the given session to the current thread. A null session means,
     * that the thread doesn't track time.
     *
     * @return The previous binding, to be restored with {@link #restoreSession(TimeTrackerSession)}
     */
    /* package */ static TimeTrackerSession bindSession(TimeTrackerSession session) {
        TimeTrackerSession previous = BOUND_SESSION.get();
        BOUND_SESSION.set(session == null ? DISABLED : session);
        return previous;
    }

    /**
     * Restores a binding returned by {@link #bindSession(TimeTrackerSession)}.
     */
    /* package */ static void restoreSession(TimeTrackerSession previous) {
        if (previous == null) {
            BOUND_SESSION.remove();
        } else {
            BOUND_SESSION.set(previous);
        }
    }

    /**
     * Starts global tracking. Allows tracking operations to take place and starts the wall clock.
     * Must be called once PMD starts if tracking is desired, no tracking will be performed otherwise.
     *
     * <p>Each call starts a new, independent session, which is bound to the calling thread.
     * Analyses ({@link net.sourceforge.pmd.PmdAnalysis}) that are run on that thread are tracked
     * in this session, including the work they do on other threads. The session must be stopped
     * with {@link #stopGlobalTracking()} on the same thread. This allows several analyses
     * to be tracked in parallel within the same JVM. A thread that is not bound to a session
     * uses the most recently started session.
     *
     * @deprecated Since 7.32.0. Use {@link net.sourceforge.pmd.PMDConfiguration#setBenchmark(boolean)} instead.
     */
    @Deprecated
    public static void startGlobalTracking() {
        TimeTrackerSession session = new TimeTrackerSession();
        BOUND_SESSION.set(session);
        LAST_STARTED_SESSION.set(session);
        session.initThread(); // init main thread
    }

    /**
     * Stops global tracking. Stops the wall clock. All further operations will be treated as NOOP.
     * This stops the session that was started on the current thread with {@link #startGlobalTracking()},
     * or if there is none, the most recently started session.
     *
     * @return The timed data obtained through the run, or {@code null} if tracking was not started.
     *
     * @deprecated Since 7.32.0. Use {@link net.sourceforge.pmd.PmdAnalysis#getTimingReport()} instead.
     */
    @Deprecated
    public static TimingReport stopGlobalTracking() {
        TimeTrackerSession session = BOUND_SESSION.get();
        BOUND_SESSION.remove();
        if (session == null || session == DISABLED) {
            session = LAST_STARTED_SESSION.get();
        }
        if (session == null) {
            return null;
        }
        LAST_STARTED_SESSION.compareAndSet(session, null);
        return session.stop();
    }

    /**
     * Initialize a thread, starting to track its own time.
     *
     * @deprecated Since 7.32.0. There is no replacement, PMD takes care of the threads of an analysis.
     */
    @Deprecated
    public static void initThread() {
        TimeTrackerSession session = currentSession();
        if (session != null) {
            session.initThread();
        }
    }

    /**
     * Finishes tracking a thread.
     *
     * @deprecated Since 7.32.0. There is no replacement, PMD takes care of the threads of an analysis.
     */
    @Deprecated
    public static void finishThread() {
        TimeTrackerSession session = currentSession();
        if (session != null) {
            session.finishThread();
        }
    }

    /**
     * Starts tracking an operation.
     * @param category The category under which to track the operation.
     * @return The current timed operation being tracked.
     *
     * @deprecated Since 7.32.0. Use {@link AnalysisTimer#startOperation(TimedOperationCategory)} instead. The timer
     *     is available from {@link net.sourceforge.pmd.lang.ast.Parser.ParserTask#getTimer()} or
     *     {@link net.sourceforge.pmd.PmdAnalysis#getTimer()}.
     */
    @Deprecated
    public static TimedOperation startOperation(final TimedOperationCategory category) {
        return startOperation(category, null);
    }

    /**
     * Starts tracking an operation.
     * @param category The category under which to track the operation.
     * @param label A label to be added to the category. Allows to differentiate measures within a single category.
     * @return The current timed operation being tracked.
     *
     * @deprecated Since 7.32.0. Use {@link AnalysisTimer#startOperation(TimedOperationCategory, String)} instead. The timer
     *     is available from {@link net.sourceforge.pmd.lang.ast.Parser.ParserTask#getTimer()} or
     *     {@link net.sourceforge.pmd.PmdAnalysis#getTimer()}.
     */
    @Deprecated
    public static TimedOperation startOperation(final TimedOperationCategory category, final String label) {
        TimeTrackerSession session = currentSession();
        if (session == null) {
            return NOOP_TIMED_OPERATION;
        }
        return session.startOperation(category, label);
    }

    /**
     * Runs the given action and tracks it as {@link TimedOperationCategory#LANGUAGE_SPECIFIC_PROCESSING}.
     *
     * @deprecated Since 7.32.0. Use {@link AnalysisTimer#bench(String, Runnable)} instead. The timer
     *     is available from {@link net.sourceforge.pmd.lang.ast.Parser.ParserTask#getTimer()}.
     */
    @Deprecated
    public static void bench(String label, Runnable runnable) {
        try (TimedOperation ignored = startOperation(TimedOperationCategory.LANGUAGE_SPECIFIC_PROCESSING, label)) {
            runnable.run();
        }
    }

    /**
     * Runs the given action and tracks it as {@link TimedOperationCategory#LANGUAGE_SPECIFIC_PROCESSING}.
     *
     * @deprecated Since 7.32.0. Use {@link AnalysisTimer#bench(String, Supplier)} instead. The timer
     *     is available from {@link net.sourceforge.pmd.lang.ast.Parser.ParserTask#getTimer()}.
     */
    @Deprecated
    public static <T> T bench(String label, Supplier<T> runnable) {
        try (TimedOperation ignored = startOperation(TimedOperationCategory.LANGUAGE_SPECIFIC_PROCESSING, label)) {
            return runnable.get();
        }
    }

    /**
     * Aggregate results for a given category + label.
     */
    public static final class TimedResult {
        /* package */ AtomicLong totalTimeNanos = new AtomicLong();
        /* package */ AtomicLong selfTimeNanos = new AtomicLong();
        /* package */ AtomicInteger callCount = new AtomicInteger();
        /* package */ AtomicLong extraDataCounter = new AtomicLong();

        /* package */ TimedResult() {
            // only created by PMD
        }

        /**
         * Returns the total time spent in the operations, including nested operations. The times
         * of all threads are added up, so this can be longer than the wall clock time.
         *
         * @since 7.32.0
         */
        public Duration getTotalTime() {
            return Duration.ofNanos(totalTimeNanos.get());
        }

        /**
         * Returns the time spent in the operations, without the time spent in nested operations.
         * The times of all threads are added up.
         *
         * @since 7.32.0
         */
        public Duration getSelfTime() {
            return Duration.ofNanos(selfTimeNanos.get());
        }

        /**
         * Returns how many operations have been measured.
         *
         * @since 7.32.0
         */
        public int getCallCount() {
            return callCount.get();
        }

        /**
         * Returns the sum of the extra data counters of the operations, see {@link TimedOperation#close(int)}.
         * E.g. for rules, this is the number of nodes visited.
         *
         * @since 7.32.0
         */
        public long getCounter() {
            return extraDataCounter.get();
        }

        /* package */ TimedResult copy() {
            final TimedResult copy = new TimedResult();
            copy.mergeTimes(this);
            copy.callCount.set(callCount.get());
            copy.extraDataCounter.set(extraDataCounter.get());
            return copy;
        }

        /**
         * Adds a finished operation to the results.
         * @param startNanos The {@link System#nanoTime()} at which the operation started
         * @param inNestedOperationsNanos The time spent in nested operations, which doesn't count as self time
         * @param extraData Any extra data counter to be added
         * @return The delta time transcurred since the operation began in nanos.
         */
        /* package */ long accumulate(final long startNanos, final long inNestedOperationsNanos, final long extraData) {
            final long delta = System.nanoTime() - startNanos;

            totalTimeNanos.getAndAdd(delta);
            selfTimeNanos.getAndAdd(delta - inNestedOperationsNanos);
            callCount.getAndIncrement();
            extraDataCounter.getAndAdd(extraData);

            return delta;
        }

        /**
         * Merges the times (and only the times) from another {@link TimedResult} into self.
         * @param timedResult The {@link TimedResult} to merge
         */
        /* package */ void mergeTimes(final TimedResult timedResult) {
            totalTimeNanos.getAndAdd(timedResult.totalTimeNanos.get());
            selfTimeNanos.getAndAdd(timedResult.selfTimeNanos.get());
        }
    }

    /**
     * A unique identifier for a timed operation
     */
    /* package */ static class TimedOperationKey {
        /* package */ final TimedOperationCategory category;
        /* package */ final String label;

        /* package */ TimedOperationKey(final TimedOperationCategory category, final String label) {
            this.category = category;
            this.label = label;
        }

        @Override
        public int hashCode() {
            final int prime = 31;
            int result = 1;
            result = prime * result + ((category == null) ? 0 : category.hashCode());
            result = prime * result + ((label == null) ? 0 : label.hashCode());
            return result;
        }

        @Override
        public boolean equals(final Object obj) {
            if (this == obj) {
                return true;
            }
            if (obj == null) {
                return false;
            }
            if (getClass() != obj.getClass()) {
                return false;
            }
            TimedOperationKey other = (TimedOperationKey) obj;
            return category == other.category && Objects.equals(label, other.label);
        }

        @Override
        public String toString() {
            return "TimedOperationKey [category=" + category + ", label=" + label + "]";
        }
    }
}
