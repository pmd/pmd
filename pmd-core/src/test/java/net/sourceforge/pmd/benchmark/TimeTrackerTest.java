/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.benchmark;

import static net.sourceforge.pmd.util.CollectionUtil.setOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.PMDConfiguration;
import net.sourceforge.pmd.PmdAnalysis;
import net.sourceforge.pmd.benchmark.TimeTracker.TimedResult;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.rule.MockRule;
import net.sourceforge.pmd.lang.rule.RuleSet;
import net.sourceforge.pmd.util.log.PmdReporter;

@SuppressWarnings("deprecation") // tests the deprecated static methods, which must still work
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

    @Test
    void operationsOfUnboundThreadUseLastStartedSession() throws Exception {
        TimeTracker.startGlobalTracking();
        Thread worker = new Thread(() -> TimeTracker.bench("other thread", () -> { }));
        worker.start();
        worker.join();
        TimingReport report = TimeTracker.stopGlobalTracking();
        assertNotNull(report.getLabeledMeasurements(TimedOperationCategory.LANGUAGE_SPECIFIC_PROCESSING).get("other thread"));
    }

    @Test
    void stopFromOtherThreadStopsLastStartedSession() throws Exception {
        TimeTracker.startGlobalTracking();
        TimingReport[] report = new TimingReport[1];
        Thread other = new Thread(() -> report[0] = TimeTracker.stopGlobalTracking());
        other.start();
        other.join();
        assertNotNull(report[0]);
        // already stopped
        assertNull(TimeTracker.stopGlobalTracking());
    }

    /**
     * Two sessions on different threads, which overlap in time.
     * See <a href="https://github.com/pmd/pmd/issues/6018">#6018</a>.
     */
    @Test
    void parallelSessionsAreIndependent() throws Exception {
        CyclicBarrier allStarted = new CyclicBarrier(2);
        CountDownLatch firstStopped = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<TimingReport> first = executor.submit(() -> {
                TimeTracker.startGlobalTracking();
                allStarted.await();
                TimeTracker.bench("first", () -> { });
                TimingReport report = TimeTracker.stopGlobalTracking();
                firstStopped.countDown();
                return report;
            });
            Future<TimingReport> second = executor.submit(() -> {
                TimeTracker.startGlobalTracking();
                allStarted.await();
                firstStopped.await();
                // the other session is stopped, but this one must still track
                TimeTracker.bench("second", () -> { });
                return TimeTracker.stopGlobalTracking();
            });

            assertOnlyLabel("first", first.get(1, TimeUnit.MINUTES));
            assertOnlyLabel("second", second.get(1, TimeUnit.MINUTES));
        } finally {
            executor.shutdownNow();
        }
    }

    private static void assertOnlyLabel(String label, TimingReport report) {
        assertNotNull(report);
        Map<String, TimedResult> measurements = report.getLabeledMeasurements(TimedOperationCategory.LANGUAGE_SPECIFIC_PROCESSING);
        assertEquals(setOf(label), measurements.keySet());
        assertEquals(1, measurements.get(label).callCount.get());
    }

    /**
     * Two analyses running in parallel in the same JVM, each tracked in its own
     * session, like maven-pmd-plugin does in a parallel build.
     * See <a href="https://github.com/pmd/pmd/issues/6018">#6018</a>.
     */
    @Test
    void parallelAnalysesAreTrackedIndependently() throws Exception {
        CyclicBarrier allAnalysed = new CyclicBarrier(2);
        CountDownLatch firstStopped = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<TimingReport> first = executor.submit(() -> {
                TimeTracker.startGlobalTracking();
                runAnalysis("FirstRule", 3);
                allAnalysed.await();
                TimingReport report = TimeTracker.stopGlobalTracking();
                firstStopped.countDown();
                return report;
            });
            Future<TimingReport> second = executor.submit(() -> {
                TimeTracker.startGlobalTracking();
                runAnalysis("SecondRule", 5);
                allAnalysed.await();
                firstStopped.await();
                return TimeTracker.stopGlobalTracking();
            });

            assertAnalysisReport("FirstRule", 3, first.get(1, TimeUnit.MINUTES));
            assertAnalysisReport("SecondRule", 5, second.get(1, TimeUnit.MINUTES));
        } finally {
            executor.shutdownNow();
        }
    }

    private static void runAnalysis(String ruleName, int numFiles) {
        PMDConfiguration config = new PMDConfiguration();
        config.setThreads(2);
        config.setIgnoreIncrementalAnalysis(true);
        config.setReporter(PmdReporter.quiet());
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            pmd.addRuleSet(RuleSet.forSingleRule(new MockRule(ruleName, "desc", "msg", "ruleset")));
            for (int i = 0; i < numFiles; i++) {
                pmd.files().addSourceFile(FileId.fromPathLikeString(ruleName + i + ".dummy"), "some source");
            }
            pmd.performAnalysis();
        }
    }

    private static void assertAnalysisReport(String ruleName, int numFiles, TimingReport report) {
        assertNotNull(report);
        Map<String, TimedResult> rules = report.getLabeledMeasurements(TimedOperationCategory.RULE);
        assertEquals(setOf(ruleName), rules.keySet());
        assertEquals(numFiles, rules.get(ruleName).callCount.get());
        assertEquals(numFiles, report.getUnlabeledMeasurements(TimedOperationCategory.PARSER).callCount.get());
        assertEquals(numFiles, report.getUnlabeledMeasurements(TimedOperationCategory.FILE_PROCESSING).callCount.get());
    }
}
