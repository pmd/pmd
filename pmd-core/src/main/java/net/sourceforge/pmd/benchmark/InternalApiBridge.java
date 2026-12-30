/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.benchmark;

import org.checkerframework.checker.nullness.qual.Nullable;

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
     * Returns the time tracking session of the current thread, or null
     * if time is not tracked.
     */
    public static @Nullable TimeTrackerSession currentTimeTrackerSession() {
        return TimeTracker.currentSession();
    }

    /**
     * Binds the given session to the current thread, so that the static
     * methods of {@link TimeTracker} track the operations of this thread
     * in that session. A null session disables time tracking for this thread.
     *
     * @return The previous binding. It must be restored with
     *     {@link #restoreTimeTrackerSession(TimeTrackerSession)} on the same thread.
     */
    public static @Nullable TimeTrackerSession bindTimeTrackerSession(@Nullable TimeTrackerSession session) {
        return TimeTracker.bindSession(session);
    }

    /**
     * Restores the binding of the current thread, that has been returned
     * by {@link #bindTimeTrackerSession(TimeTrackerSession)}.
     */
    public static void restoreTimeTrackerSession(@Nullable TimeTrackerSession previous) {
        TimeTracker.restoreSession(previous);
    }
}
