/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.Map;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.PMDConfiguration;
import net.sourceforge.pmd.PmdAnalysis;
import net.sourceforge.pmd.benchmark.TimeTracker.TimedResult;
import net.sourceforge.pmd.benchmark.TimedOperationCategory;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.rule.RuleSet;
import net.sourceforge.pmd.util.log.PmdReporter;

class JavaBenchmarkTest {

    @Test
    void processingStagesAreMeasured() {
        PMDConfiguration config = new PMDConfiguration();
        config.setBenchmark(true);
        config.setIgnoreIncrementalAnalysis(true);
        config.setReporter(PmdReporter.quiet());
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            FooRule rule = new FooRule();
            rule.setLanguage(JavaLanguageModule.getInstance());
            pmd.addRuleSet(RuleSet.forSingleRule(rule));
            pmd.files().addSourceFile(FileId.fromPathLikeString("Foo.java"), "class Foo {}");
            pmd.performAnalysis();

            Map<String, TimedResult> stages = pmd.getTimingReport()
                .getLabeledMeasurements(TimedOperationCategory.LANGUAGE_SPECIFIC_PROCESSING);
            assertNotNull(stages.get("Symbol resolution"));
            assertEquals(1, stages.get("Symbol resolution").getCallCount());
            assertNotNull(stages.get("Override resolution"));
        }
    }
}
