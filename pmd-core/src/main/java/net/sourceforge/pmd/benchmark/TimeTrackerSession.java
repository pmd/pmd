/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.benchmark;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;

import net.sourceforge.pmd.annotation.InternalApi;
import net.sourceforge.pmd.benchmark.TimeTracker.TimedOperationKey;
import net.sourceforge.pmd.benchmark.TimeTracker.TimedResult;

/**
 * The state of a single time tracking session. A session is either owned by a
 * {@link net.sourceforge.pmd.PmdAnalysis}, or it is started with
 * {@link TimeTracker#startGlobalTracking()} and ends with {@link TimeTracker#stopGlobalTracking()}.
 * Each session has its own wall clock, its own accumulated results and its own
 * per-thread stack of open operations, so that several sessions don't interfere
 * with each other.
 *
 * <p>This class is thread-safe: operations may be tracked from several threads.
 * Each thread must however close its operations in the reverse order they were opened.
 *
 * @internalApi None of this is published API, and compatibility can be broken anytime! Use this only at your own risk.
 */
@InternalApi
public final class TimeTrackerSession implements AnalysisTimer {

    private final long wallClockStartMillis;
    private final ThreadLocal<Deque<TimerEntry>> timerEntries = ThreadLocal.withInitial(ArrayDeque::new);
    private final ConcurrentMap<TimedOperationKey, TimedResult> accumulatedResults = new ConcurrentHashMap<>();
    private final AtomicBoolean stopRequested = new AtomicBoolean(false);
    private final AtomicBoolean stopped = new AtomicBoolean(false);

    /* package */ TimeTrackerSession() {
        this.wallClockStartMillis = System.currentTimeMillis();
    }

    /**
     * Returns a session that is already stopped and doesn't track anything.
     */
    /* package */ static TimeTrackerSession disabled() {
        TimeTrackerSession session = new TimeTrackerSession();
        session.stopRequested.set(true);
        session.stopped.set(true);
        return session;
    }

    /* package */ boolean isStopped() {
        return stopped.get();
    }

    @Override
    public boolean isEnabled() {
        return !isStopped();
    }

    /**
     * Initialize a thread, starting to track its own time.
     */
    /* package */ void initThread() {
        if (isStopped()) {
            return;
        }
        startOperation(TimedOperationCategory.UNACCOUNTED, null);
    }

    /**
     * Finishes tracking a thread.
     */
    /* package */ void finishThread() {
        finishOperation(0);
    }

    @Override
    public TimedOperation startOperation(final TimedOperationCategory category, final String label) {
        if (isStopped()) {
            return TimeTracker.NOOP_TIMED_OPERATION;
        }

        timerEntries.get().push(new TimerEntry(category, label));
        return new TimedOperationImpl();
    }

    /**
     * Finishes tracking the most recently started operation of the current thread.
     *
     * @param extraDataCounter An optional additional data counter to track along the measurements.
     */
    private void finishOperation(final long extraDataCounter) {
        final Deque<TimerEntry> stack = timerEntries.get();
        final TimerEntry timerEntry = stack.poll();
        if (stack.isEmpty()) {
            // clean up thread-locals in multithread analysis
            timerEntries.remove();
        }
        if (timerEntry == null) {
            // unbalanced call, e.g. the thread was not initialized
            return;
        }
        if (isStopped()) {
            // late operation of another thread: the report has already been produced, don't change it anymore
            return;
        }

        final TimedResult result = accumulatedResults.computeIfAbsent(timerEntry.operation, k -> new TimedResult());

        // Update counters and let next element on the stack ignore the time we spent
        final long delta = result.accumulate(timerEntry.start, timerEntry.inNestedOperationsNanos, extraDataCounter);
        final TimerEntry parent = stack.peek();
        if (parent != null) {
            parent.inNestedOperationsNanos += delta;
        }
    }

    /**
     * Stops this session. Finishes the current thread. All further operations will be treated as NOOP.
     *
     * @return The timed data obtained through the session, or {@code null} if the session was already stopped.
     */
    /* package */ TimingReport stop() {
        if (!stopRequested.compareAndSet(false, true)) {
            return null;
        }

        finishThread(); // finish the thread that started the session
        stopped.set(true);
        return snapshot();
    }

    /**
     * Returns the results of all operations that are finished by now. The report is a copy,
     * it isn't changed by operations that finish later.
     */
    /* package */ TimingReport snapshot() {
        final Map<TimedOperationKey, TimedResult> results = new HashMap<>();
        accumulatedResults.forEach((key, result) -> results.put(key, result.copy()));

        // Fix UNACCOUNTED metric (total time is meaningless as is call count)
        final TimedResult unaccountedResult = results.get(
                new TimedOperationKey(TimedOperationCategory.UNACCOUNTED, null));
        if (unaccountedResult != null) {
            unaccountedResult.totalTimeNanos.set(unaccountedResult.selfTimeNanos.get());
            unaccountedResult.callCount.set(0);
        }

        return new TimingReport(System.currentTimeMillis() - wallClockStartMillis, results);
    }

    /**
     * An entry in the open timers stack. Defines an operation that has started and hasn't finished yet.
     */
    private static final class TimerEntry {
        private final TimedOperationKey operation;
        private final long start;
        private long inNestedOperationsNanos = 0;

        TimerEntry(final TimedOperationCategory category, final String label) {
            this.operation = new TimedOperationKey(category, label);
            this.start = System.nanoTime();
        }

        @Override
        public String toString() {
            return "TimerEntry for " + operation;
        }
    }

    /**
     * A timed operation of this session.
     */
    private final class TimedOperationImpl implements TimedOperation {
        private boolean closed = false;

        @Override
        public void close() {
            close(0);
        }

        @Override
        public void close(int extraDataCounter) {
            if (closed) {
                return;
            }

            closed = true;
            finishOperation(extraDataCounter);
        }
    }
}
