/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.benchmark;

import net.sourceforge.pmd.annotation.InternalApi;

/**
 * Internal API.
 *
 * <p>Acts as a bridge between outer parts of PMD and the restricted access
 * internal API of this package.
 *
 * <p><b>None of this is published API, and compatibility can be broken anytime!</b>
 * Use this only at your own risk.
 *
 * @internalApi None of this is published API, and compatibility can be broken anytime! Use this only at your own risk.
 */
@InternalApi
public final class InternalApiBridge {
    private InternalApiBridge() {}

    /**
     * Creates a new timer. The wall clock starts now.
     */
    public static TimeTrackerSession newTimer() {
        return new TimeTrackerSession();
    }

    /**
     * Returns the results the timer has measured so far.
     */
    public static TimingReport createReport(TimeTrackerSession timer) {
        return timer.snapshot();
    }

    /**
     * Returns the timer that has been started with {@link TimeTracker#startGlobalTracking()}
     * for the current thread, or a noop timer if there is none.
     */
    public static AnalysisTimer currentTimer() {
        TimeTrackerSession session = TimeTracker.currentSession();
        return session == null ? AnalysisTimer.noop() : session;
    }

    /**
     * Tracks the time of the current thread with the given timer, until the returned
     * operation is closed. Time that is not covered by a more specific operation is
     * tracked as {@link TimedOperationCategory#UNACCOUNTED}.
     *
     * <p>Meanwhile, the static methods of {@link TimeTracker} use the given timer as well when
     * they are called on this thread. If the timer is not enabled, they don't track anything.
     *
     * @return An operation that must be closed on the same thread
     */
    public static TimedOperation trackThread(AnalysisTimer timer) {
        TimeTrackerSession session = timer instanceof TimeTrackerSession ? (TimeTrackerSession) timer : null;
        TimeTrackerSession previous = TimeTracker.bindSession(session);
        @SuppressWarnings("PMD.CloseResource") // closed by the returned operation
        TimedOperation unaccounted = timer.startOperation(TimedOperationCategory.UNACCOUNTED);
        return new TimedOperation() {
            @Override
            public void close() {
                close(0);
            }

            @Override
            public void close(int extraDataCounter) {
                unaccounted.close(extraDataCounter);
                TimeTracker.restoreSession(previous);
            }
        };
    }
}
