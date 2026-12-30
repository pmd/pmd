/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd;

import static net.sourceforge.pmd.util.CollectionUtil.setOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import net.sourceforge.pmd.benchmark.TimeTracker;
import net.sourceforge.pmd.benchmark.TimeTracker.TimedResult;
import net.sourceforge.pmd.benchmark.TimedOperationCategory;
import net.sourceforge.pmd.benchmark.TimingReport;
import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.rule.MockRule;
import net.sourceforge.pmd.lang.rule.Rule;
import net.sourceforge.pmd.lang.rule.RuleSet;
import net.sourceforge.pmd.reporting.RuleContext;
import net.sourceforge.pmd.util.log.PmdReporter;

/**
 * Tests the benchmarking API of {@link PmdAnalysis}. This only uses the API
 * that is available outside the benchmark package.
 */
class PmdAnalysisBenchmarkTest {

    @Test
    void disabledByDefault() {
        PMDConfiguration config = newConfig(1);
        assertFalse(config.isBenchmark());
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            analyse(pmd, "SomeRule", 1);
            assertFalse(pmd.getTimer().isEnabled());
            assertNull(pmd.getTimingReport());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void measuresAllPhases(int threads) {
        PMDConfiguration config = newConfig(threads);
        config.setBenchmark(true);
        config.addRuleSet("rulesets/dummy/basic.xml");
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            assertTrue(pmd.getTimer().isEnabled());
            analyse(pmd, "SomeRule", 3);

            TimingReport report = pmd.getTimingReport();
            assertNotNull(report);
            assertEquals(1, report.getUnlabeledMeasurements(TimedOperationCategory.COLLECT_FILES).getCallCount());
            assertEquals(1, report.getUnlabeledMeasurements(TimedOperationCategory.LOAD_RULES).getCallCount());
            assertEquals(3, report.getUnlabeledMeasurements(TimedOperationCategory.FILE_PROCESSING).getCallCount());
            assertEquals(3, report.getUnlabeledMeasurements(TimedOperationCategory.PARSER).getCallCount());
            assertEquals(3, report.getUnlabeledMeasurements(TimedOperationCategory.RULE_AST_INDEXATION).getCallCount());

            TimedResult rule = report.getLabeledMeasurements(TimedOperationCategory.RULE).get("SomeRule");
            assertEquals(3, rule.getCallCount());
            assertEquals(3, rule.getCounter(), "one node per file");
            assertFalse(rule.getTotalTime().isNegative());
            assertTrue(rule.getSelfTime().compareTo(rule.getTotalTime()) <= 0);

            TimedResult unaccounted = report.getUnlabeledMeasurements(TimedOperationCategory.UNACCOUNTED);
            assertEquals(0, unaccounted.getCallCount());
            assertEquals(unaccounted.getSelfTime(), unaccounted.getTotalTime());
        }
    }

    @Test
    void measuresRenderersAndCache(@TempDir Path tempDir) {
        PMDConfiguration config = newConfig(2);
        config.setBenchmark(true);
        config.setIgnoreIncrementalAnalysis(false);
        config.setAnalysisCacheLocation(tempDir.resolve("pmd.cache").toString());
        config.setReportFormat("text");
        config.setReportFile(tempDir.resolve("report.txt"));
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            analyse(pmd, "SomeRule", 2);

            TimingReport report = pmd.getTimingReport();
            // start the renderer, start and close each file, end the renderer
            assertEquals(6, report.getUnlabeledMeasurements(TimedOperationCategory.REPORTING).getCallCount());

            Map<String, TimedResult> cache = report.getLabeledMeasurements(TimedOperationCategory.ANALYSIS_CACHE);
            assertEquals(setOf("load", "validity check", "up-to-date check", "persist"), cache.keySet());
            assertEquals(2, cache.get("up-to-date check").getCallCount());
        }
    }

    @Test
    void reportIsASnapshot() {
        PMDConfiguration config = newConfig(1);
        config.setBenchmark(true);
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            pmd.getTimer().bench("stage", () -> { });
            TimingReport before = pmd.getTimingReport();
            pmd.getTimer().bench("stage", () -> { });

            assertEquals(1, stageCalls(before));
            assertEquals(2, stageCalls(pmd.getTimingReport()));
        }
    }

    private static int stageCalls(TimingReport report) {
        return report.getLabeledMeasurements(TimedOperationCategory.LANGUAGE_SPECIFIC_PROCESSING).get("stage").getCallCount();
    }

    /**
     * Code that still uses the static methods, e.g. third-party language modules or rules,
     * is tracked with the timer of the analysis.
     */
    @Test
    @SuppressWarnings("deprecation")
    void staticTimeTrackerUsesTimerOfAnalysis() {
        PMDConfiguration config = newConfig(2);
        config.setBenchmark(true);
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            pmd.addRuleSet(RuleSet.forSingleRule(new MockRule("Legacy", "desc", "msg", "ruleset") {
                @Override
                public void apply(Node node, RuleContext ctx) {
                    TimeTracker.bench("stage", () -> { });
                }

                @Override
                public Rule deepCopy() {
                    return this;
                }
            }));
            addFiles(pmd, "Legacy", 4);
            pmd.performAnalysis();
            assertEquals(4, stageCalls(pmd.getTimingReport()));
        }
        assertNull(TimeTracker.stopGlobalTracking(), "the static tracking was never started");
    }

    @Test
    void parallelAnalysesAreIndependent() throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(3);
        ExecutorService executor = Executors.newFixedThreadPool(3);
        try {
            Future<TimingReport> first = executor.submit(() -> analyseInParallel(barrier, true, "FirstRule", 3));
            Future<TimingReport> second = executor.submit(() -> analyseInParallel(barrier, true, "SecondRule", 5));
            Future<TimingReport> disabled = executor.submit(() -> analyseInParallel(barrier, false, "ThirdRule", 2));

            assertOnlyRule("FirstRule", 3, first.get(1, TimeUnit.MINUTES));
            assertOnlyRule("SecondRule", 5, second.get(1, TimeUnit.MINUTES));
            assertNull(disabled.get(1, TimeUnit.MINUTES));
        } finally {
            executor.shutdownNow();
        }
    }

    private static TimingReport analyseInParallel(CyclicBarrier barrier, boolean benchmark, String ruleName, int numFiles) throws Exception {
        PMDConfiguration config = newConfig(2);
        config.setBenchmark(benchmark);
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            barrier.await(); // all timers have been created
            analyse(pmd, ruleName, numFiles);
            barrier.await(); // all analyses are finished
            return pmd.getTimingReport();
        }
    }

    private static void assertOnlyRule(String ruleName, int numFiles, TimingReport report) {
        Map<String, TimedResult> rules = report.getLabeledMeasurements(TimedOperationCategory.RULE);
        assertEquals(setOf(ruleName), rules.keySet());
        assertEquals(numFiles, rules.get(ruleName).getCallCount());
    }

    private static PMDConfiguration newConfig(int threads) {
        PMDConfiguration config = new PMDConfiguration();
        config.setThreads(threads);
        config.setIgnoreIncrementalAnalysis(true);
        config.setReporter(PmdReporter.quiet());
        return config;
    }

    private static void analyse(PmdAnalysis pmd, String ruleName, int numFiles) {
        pmd.addRuleSet(RuleSet.forSingleRule(new MockRule(ruleName, "desc", "msg", "ruleset")));
        addFiles(pmd, ruleName, numFiles);
        pmd.performAnalysis();
    }

    private static void addFiles(PmdAnalysis pmd, String prefix, int numFiles) {
        for (int i = 0; i < numFiles; i++) {
            pmd.files().addSourceFile(FileId.fromPathLikeString(prefix + i + ".dummy"), "some source");
        }
    }
}
