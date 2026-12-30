/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.benchmark;

/**
 * A timer that doesn't measure anything.
 */
final class NoopAnalysisTimer implements AnalysisTimer {

    static final AnalysisTimer INSTANCE = new NoopAnalysisTimer();

    private NoopAnalysisTimer() {
        // singleton
    }

    @Override
    public TimedOperation startOperation(TimedOperationCategory category, String label) {
        return TimeTracker.NOOP_TIMED_OPERATION;
    }

    @Override
    public boolean isEnabled() {
        return false;
    }
}
