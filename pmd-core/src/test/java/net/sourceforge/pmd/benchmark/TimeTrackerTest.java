/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.benchmark.TimeTracker.TimedResult;

class TimeTrackerTest {

    @AfterEach
    void cleanup() {
        // make sure no test leaks an active session
        TimeTracker.stopGlobalTracking();
    }

    @Test
    void notStartedIsNoop() {
        TimedOperation op = TimeTracker.startOperation(TimedOperationCategory.RULE, "rule");
        assertSame(TimeTracker.NOOP_TIMED_OPERATION, op);
        op.close();
        TimeTracker.initThread();
        TimeTracker.finishThread();
        assertNull(TimeTracker.stopGlobalTracking());
    }

    @Test
    void nestedOperations() {
        TimeTracker.startGlobalTracking();

        try (TimedOperation ignored = TimeTracker.startOperation(TimedOperationCategory.FILE_PROCESSING)) {
            TimeTracker.bench("stage", () -> { });
            try (TimedOperation inner = TimeTracker.startOperation(TimedOperationCategory.RULE, "MyRule")) {
                inner.close(5);
            }
        }

        TimingReport report = TimeTracker.stopGlobalTracking();
        assertNotNull(report);
        assertTrue(report.getWallClockMillis() >= 0);

        TimedResult fileProcessing = report.getUnlabeledMeasurements(TimedOperationCategory.FILE_PROCESSING);
        assertNotNull(fileProcessing);
        assertEquals(1, fileProcessing.callCount.get());

        Map<String, TimedResult> rules = report.getLabeledMeasurements(TimedOperationCategory.RULE);
        TimedResult rule = rules.get("MyRule");
        assertNotNull(rule);
        assertEquals(1, rule.callCount.get());
        assertEquals(5, rule.extraDataCounter.get());
        assertEquals(rule.totalTimeNanos.get(), rule.selfTimeNanos.get());

        TimedResult stage = report.getLabeledMeasurements(TimedOperationCategory.LANGUAGE_SPECIFIC_PROCESSING).get("stage");
        assertNotNull(stage);

        // the time of the nested operations is not part of the self time of the outer operation
        assertEquals(rule.totalTimeNanos.get() + stage.totalTimeNanos.get(),
                     fileProcessing.totalTimeNanos.get() - fileProcessing.selfTimeNanos.get());

        TimedResult unaccounted = report.getUnlabeledMeasurements(TimedOperationCategory.UNACCOUNTED);
        assertNotNull(unaccounted);
        assertEquals(0, unaccounted.callCount.get());
        assertEquals(unaccounted.selfTimeNanos.get(), unaccounted.totalTimeNanos.get());
    }

    @Test
    void closingTwiceCountsOnce() {
        TimeTracker.startGlobalTracking();
        TimedOperation op = TimeTracker.startOperation(TimedOperationCategory.PARSER);
        op.close();
        op.close();
        TimingReport report = TimeTracker.stopGlobalTracking();
        assertEquals(1, report.getUnlabeledMeasurements(TimedOperationCategory.PARSER).callCount.get());
    }

    @Test
    void stopTwiceReturnsNull() {
        TimeTracker.startGlobalTracking();
        assertNotNull(TimeTracker.stopGlobalTracking());
        assertNull(TimeTracker.stopGlobalTracking());
    }

    @Test
    void operationsAfterStopAreNoop() {
        TimeTracker.startGlobalTracking();
        TimingReport report = TimeTracker.stopGlobalTracking();
        assertSame(TimeTracker.NOOP_TIMED_OPERATION, TimeTracker.startOperation(TimedOperationCategory.RULE, "late"));
        assertTrue(report.getLabeledMeasurements(TimedOperationCategory.RULE).isEmpty());
    }

    @Test
    void operationStillOpenWhenStoppedDoesNotChangeReport() throws Exception {
        TimeTracker.startGlobalTracking();
        CountDownLatch opened = new CountDownLatch(1);
        CountDownLatch stopped = new CountDownLatch(1);
        Thread worker = new Thread(() -> {
            try (TimedOperation ignored = TimeTracker.startOperation(TimedOperationCategory.PARSER)) {
                opened.countDown();
                stopped.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        worker.start();
        opened.await();
        TimingReport report = TimeTracker.stopGlobalTracking();
        stopped.countDown();
        worker.join();
        assertNull(report.getUnlabeledMeasurements(TimedOperationCategory.PARSER));
    }

    @Test
    void unbalancedFinishThreadDoesNotThrow() {
        TimeTracker.startGlobalTracking();
        TimeTracker.finishThread(); // finishes the main thread
        TimeTracker.finishThread(); // nothing left
        assertNotNull(TimeTracker.stopGlobalTracking());
    }
}
