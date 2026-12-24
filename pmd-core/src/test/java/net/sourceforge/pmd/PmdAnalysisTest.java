/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd;

import static net.sourceforge.pmd.util.CollectionUtil.setOf;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import net.sourceforge.pmd.lang.Dummy2LanguageModule;
import net.sourceforge.pmd.lang.DummyLanguageModule;
import net.sourceforge.pmd.lang.JvmLanguagePropertyBundle;
import net.sourceforge.pmd.lang.Language;
import net.sourceforge.pmd.lang.LanguageProcessor;
import net.sourceforge.pmd.lang.LanguagePropertyBundle;
import net.sourceforge.pmd.lang.LanguageRegistry;
import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.document.SimpleTestTextFile;
import net.sourceforge.pmd.lang.document.TextFile;
import net.sourceforge.pmd.lang.rule.AbstractRule;
import net.sourceforge.pmd.lang.rule.MockRule;
import net.sourceforge.pmd.lang.rule.RuleSet;
import net.sourceforge.pmd.renderers.CodeClimateRenderer;
import net.sourceforge.pmd.renderers.Renderer;
import net.sourceforge.pmd.reporting.FileAnalysisListener;
import net.sourceforge.pmd.reporting.GlobalAnalysisListener;
import net.sourceforge.pmd.reporting.Report;
import net.sourceforge.pmd.reporting.ReportStats;
import net.sourceforge.pmd.reporting.RuleContext;
import net.sourceforge.pmd.util.log.PmdReporter;

/**
 * @author Clément Fournier
 */
class PmdAnalysisTest {

    @Test
    void testPmdAnalysisWithEmptyConfig() {
        PMDConfiguration config = new PMDConfiguration();
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            assertThat(pmd.files().getCollectedFiles(), empty());
            assertThat(pmd.rulesets(), empty());
            assertThat(pmd.renderers(), empty());
            ReportStats stats = pmd.runAndReturnStats();
            assertEquals(0, stats.getNumErrors(), "Errors");
            assertEquals(0, stats.getNumViolations(), "Violations");
        }
    }

    @Test
    void testRendererInteractions() throws IOException {
        PMDConfiguration config = new PMDConfiguration();
        config.addInputPath(Paths.get("sample-source/dummy"));
        Renderer renderer = spy(Renderer.class);
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            pmd.addRenderer(renderer);
            verify(renderer, never()).start();
            pmd.performAnalysis();
        }

        verify(renderer, times(1)).renderFileReport(ArgumentMatchers.<Report>any());
        verify(renderer, times(1)).start();
        verify(renderer, times(1)).end();
        verify(renderer, times(1)).close();
    }

    @Test
    void testRulesetLoading() {
        PMDConfiguration config = new PMDConfiguration();
        config.addRuleSet("rulesets/dummy/basic.xml");
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            assertThat(pmd.rulesets(), hasSize(1));
        }
    }

    @Test
    void testRulesetWhenSomeoneHasAnError() {
        PMDConfiguration config = new PMDConfiguration();
        config.addRuleSet("rulesets/dummy/basic.xml");
        config.addRuleSet("rulesets/xxxe/notaruleset.xml");
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            assertThat(pmd.rulesets(), hasSize(1)); // no failure
            assertThat(pmd.getReporter().numErrors(), equalTo(1));
        }
    }

    @Test
    void testParseException() {
        PMDConfiguration config = new PMDConfiguration();
        config.setThreads(1);
        config.setForceLanguageVersion(DummyLanguageModule.getInstance().getVersionWhereParserThrows());
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            pmd.addRuleSet(RuleSet.forSingleRule(new MockRule()));
            pmd.files().addSourceFile(FileId.fromPathLikeString("file"), "some source");

            ReportStats stats = pmd.runAndReturnStats();
            assertEquals(1, stats.getNumErrors(), "Errors");
            assertEquals(0, stats.getNumViolations(), "Violations");
        }
    }

    @Test
    void testRuleFailureDuringInitialization() {
        PMDConfiguration config = new PMDConfiguration();
        config.setThreads(1);
        PmdReporter mockReporter = spy(PmdReporter.quiet());
        config.setReporter(mockReporter);

        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            pmd.addRuleSet(RuleSet.forSingleRule(new MockRule() {
                @Override
                public void initialize(LanguageProcessor languageProcessor) {
                    throw new IllegalStateException();
                }
            }));

            pmd.files().addSourceFile(FileId.fromPathLikeString("fname1.dummy"), "some source");

            ReportStats stats = pmd.runAndReturnStats();
            // the error number here is only for FileAnalysisException, so
            // the exception during initialization is not counted.
            assertEquals(0, stats.getNumErrors(), "Errors");
            assertEquals(0, stats.getNumViolations(), "Violations");

            verify(mockReporter).errorEx(Mockito.contains("init"), any(IllegalStateException.class));
        }
    }

    @Test
    void testFileWithSpecificLanguage() {
        final Language language = Dummy2LanguageModule.getInstance();
        PMDConfiguration config = new PMDConfiguration();
        config.setIgnoreIncrementalAnalysis(true);
        RuleSet ruleset = RuleSet.forSingleRule(new TestRule());

        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            pmd.addRuleSet(ruleset);
            pmd.files().addFile(Paths.get("src", "test", "resources", "sample-source", "dummy", "foo.txt"), language);
            Report report = pmd.performAnalysisAndCollectReport();
            for (Report.ProcessingError error : report.getProcessingErrors()) {
                System.out.println("error = " + error.getMsg() + ": " + error.getDetail());
            }
            assertEquals(0, report.getProcessingErrors().size());
            assertEquals(1, report.getViolations().size());
        }
    }

    @Test
    void testTextFileWithSpecificLanguage() {
        final Language language = Dummy2LanguageModule.getInstance();
        PMDConfiguration config = new PMDConfiguration();
        config.setIgnoreIncrementalAnalysis(true);
        RuleSet ruleset = RuleSet.forSingleRule(new TestRule());

        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            pmd.addRuleSet(ruleset);
            pmd.files().addFile(new SimpleTestTextFile("test content foo", FileId.fromPathLikeString("foo.txt"), language.getDefaultVersion()));
            Report report = pmd.performAnalysisAndCollectReport();
            for (Report.ProcessingError error : report.getProcessingErrors()) {
                System.out.println("error = " + error.getMsg() + ": " + error.getDetail());
            }
            assertEquals(0, report.getProcessingErrors().size());
            assertEquals(1, report.getViolations().size());
        }
    }

    private static class TestRule extends AbstractRule {
        TestRule() {
            setLanguage(Dummy2LanguageModule.getInstance());
            setMessage("dummy 2 test rule");
        }

        @Override
        public void apply(Node node, RuleContext ctx) {
            ctx.addViolation(node);
        }
    }

    @Test
    void testConfigurationAppliesRenderer() {
        PMDConfiguration config = new PMDConfiguration();
        config.setReportFormat("codeclimate");

        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            assertThat(pmd.renderers(), hasSize(1));
            assertThat(pmd.renderers().get(0), instanceOf(CodeClimateRenderer.class));
        }
    }

    @Test
    void testConfigurationUsesRelativizeRootForDisplayName() {
        PMDConfiguration config = new PMDConfiguration();
        config.addRelativizeRoot(Paths.get("src", "test", "resources"));

        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            FileId sourceFile = FileId.fromPath(Paths.get("src", "test", "resources", "sample-source", "dummy", "foo.txt"));
            assertThat(pmd.fileNameRenderer().getDisplayName(sourceFile),
                       equalTo(Paths.get("sample-source", "dummy", "foo.txt").toString()));
        }
    }

    @Test
    void testConfigurationUsesConfiguredLanguageProperties() {
        PMDConfiguration config = new PMDConfiguration();
        Language language = DummyLanguageModule.getInstance();
        LanguagePropertyBundle configuredBundle = config.getLanguageProperties(language);

        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            assertThat(pmd.getLanguageProperties(language), sameInstance(configuredBundle));
        }
    }

    @Test
    void languagePropertiesShouldUseVersionOfDiscoverer() {
        Language language = DummyLanguageModule.getInstance();
        PMDConfiguration config = new PMDConfiguration();
        // unlike config.setDefaultLanguageVersion, this doesn't change the language properties
        config.getLanguageVersionDiscoverer().setDefaultLanguageVersion(language.getVersion("1.3"));

        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            pmd.files().addSourceFile(FileId.fromPathLikeString("test.dummy"), "dummy source");
            TextFile file = pmd.files().getCollectedFiles().get(0);
            assertEquals("1.3", file.getLanguageVersion().getVersion());
            assertEquals(file.getLanguageVersion(), pmd.getLanguageProperties(language).getLanguageVersion());
        }
    }

    @Test
    void forcedVersionShouldTakePrecedenceOverVersionOfDiscoverer() {
        Language language = DummyLanguageModule.getInstance();
        PMDConfiguration config = new PMDConfiguration();
        config.setDefaultLanguageVersion(language.getVersion("1.3"));
        config.setForceLanguageVersion(language.getVersion("1.4"));

        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            assertEquals("1.4", pmd.getLanguageProperties(language).getLanguageVersion().getVersion());
        }
    }

    @Test
    void testCreateConfigWithCustomClasspath() {
        LanguageRegistry registry = new LanguageRegistry(setOf(new FakeJvmLanguageModule()));
        PMDConfiguration config = new PMDConfiguration(registry);
        config.setClassLoader(this.getClass().getClassLoader());

        assertDoesNotThrow(() -> PmdAnalysis.create(config));
    }

    @Test
    void failureWhileClosingListenersShouldNotHideAnalysisError() {
        assertCloseFailureIsSuppressed(new IOException("close failed"));
    }

    @Test
    void errorWhileClosingListenersShouldNotHideAnalysisError() {
        // e.g. the AssertionError of DeterministicOutputListenerWrapper, when not all files were processed
        assertCloseFailureIsSuppressed(new AssertionError("Closed listener but not all files have been processed"));
    }

    /**
     * The analysis fails with an Error and closing the listeners fails with {@code closeFailure}.
     * The Error of the analysis must be thrown, with {@code closeFailure} added as suppressed.
     */
    private static void assertCloseFailureIsSuppressed(Throwable closeFailure) {
        PMDConfiguration config = new PMDConfiguration();
        config.setThreads(0);
        config.setIgnoreIncrementalAnalysis(true);
        config.setReporter(PmdReporter.quiet());

        Error error = assertThrows(Error.class, () -> {
            try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
                pmd.addRuleSet(RuleSet.forSingleRule(new MockRule() {
                    @Override
                    public void apply(Node node, RuleContext ctx) {
                        throw new Error("analysis error");
                    }
                }));
                pmd.addListener(new GlobalAnalysisListener() {
                    private boolean closed;

                    @Override
                    public FileAnalysisListener startFileAnalysis(TextFile file) {
                        return FileAnalysisListener.noop();
                    }

                    @Override
                    public void close() throws Exception {
                        // PmdAnalysis#close() closes the listeners again: fail only once
                        if (closed) {
                            return;
                        }
                        closed = true;
                        if (closeFailure instanceof Error) {
                            throw (Error) closeFailure;
                        }
                        throw (Exception) closeFailure;
                    }
                });
                pmd.files().addSourceFile(FileId.fromPathLikeString("fname1.dummy"), "some source");
                pmd.performAnalysis();
            }
        });

        assertEquals("analysis error", error.getMessage());
        assertArrayEquals(new Throwable[] {closeFailure}, error.getSuppressed());
    }

    private static class FakeJvmLanguageModule extends DummyLanguageModule {
        @Override
        public LanguagePropertyBundle newPropertyBundle() {
            return new JvmLanguagePropertyBundle(this);
        }
    }
}
