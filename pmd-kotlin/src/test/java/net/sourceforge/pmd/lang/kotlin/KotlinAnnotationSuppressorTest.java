/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.PMDConfiguration;
import net.sourceforge.pmd.PmdAnalysis;
import net.sourceforge.pmd.lang.LanguageRegistry;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.rule.RuleSet;
import net.sourceforge.pmd.lang.rule.impl.UnnecessaryPmdSuppressionRule;
import net.sourceforge.pmd.lang.rule.xpath.XPathRule;
import net.sourceforge.pmd.lang.rule.xpath.XPathVersion;
import net.sourceforge.pmd.reporting.Report;

class KotlinAnnotationSuppressorTest {

    private static Report run(String xpath, String code) {
        PMDConfiguration config = new PMDConfiguration();
        config.setIgnoreIncrementalAnalysis(true);
        config.setDefaultLanguageVersion(LanguageRegistry.PMD.getLanguageById("kotlin").getDefaultVersion());

        XPathRule rule = new XPathRule(XPathVersion.DEFAULT, xpath);
        rule.setLanguage(LanguageRegistry.PMD.getLanguageById("kotlin"));
        rule.setMessage("test");
        rule.setName("TestRule");

        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            pmd.addRuleSet(RuleSet.forSingleRule(rule));
            pmd.files().addSourceFile(FileId.fromPathLikeString("snippet.kt"), code);
            return pmd.performAnalysisAndCollectReport();
        }
    }

    private static void assertSuppressed(String xpath, String code) {
        Report report = run(xpath, code);
        assertEquals(0, report.getViolations().size(), "violations");
        assertEquals(1, report.getSuppressedViolations().size(), "suppressed violations");
    }

    private static void assertReported(String xpath, String code) {
        Report report = run(xpath, code);
        assertEquals(1, report.getViolations().size(), "violations");
        assertEquals(0, report.getSuppressedViolations().size(), "suppressed violations");
    }

    @Test
    void suppressFunctionByRuleName() {
        assertSuppressed("//FunctionDeclaration",
                "@Suppress(\"PMD.TestRule\")\nfun f() {}");
    }

    @Test
    void suppressFunctionByPmd() {
        assertSuppressed("//FunctionDeclaration",
                "@Suppress(\"PMD\")\nfun f() {}");
    }

    @Test
    void suppressFunctionByAll() {
        assertSuppressed("//FunctionDeclaration",
                "@Suppress(\"all\")\nfun f() {}");
    }

    @Test
    void suppressWithSeveralArguments() {
        assertSuppressed("//FunctionDeclaration",
                "@Suppress(\"UNCHECKED_CAST\", \"PMD.TestRule\")\nfun f() {}");
    }

    @Test
    void suppressWithSuppressWarningsAlias() {
        assertSuppressed("//FunctionDeclaration",
                "@SuppressWarnings(\"PMD.TestRule\")\nfun f() {}");
    }

    @Test
    void doNotSuppressOtherRule() {
        assertReported("//FunctionDeclaration",
                "@Suppress(\"PMD.OtherRule\")\nfun f() {}");
    }

    @Test
    void doNotSuppressNonPmdValue() {
        assertReported("//FunctionDeclaration",
                "@Suppress(\"UNCHECKED_CAST\")\nfun f() {}");
    }

    @Test
    void doNotSuppressWithoutAnnotation() {
        assertReported("//FunctionDeclaration", "fun f() {}");
    }

    @Test
    void doNotResolveConstants() {
        assertReported("//FunctionDeclaration",
                "const val RULE = \"PMD.TestRule\"\n@Suppress(RULE)\nfun f() {}");
    }

    @Test
    void suppressNestedViolationFromClass() {
        assertSuppressed("//FunctionDeclaration",
                "@Suppress(\"PMD.TestRule\")\nclass Foo {\n  fun f() {}\n}");
    }

    @Test
    void suppressNestedViolationFromObject() {
        assertSuppressed("//FunctionDeclaration",
                "@Suppress(\"PMD.TestRule\")\nobject Foo {\n  fun f() {}\n}");
    }

    @Test
    void suppressProperty() {
        assertSuppressed("//PropertyDeclaration",
                "class Foo {\n  @Suppress(\"PMD.TestRule\")\n  private val unused = 1\n}");
    }

    @Test
    void suppressConstructorParameter() {
        assertSuppressed("//ClassParameter",
                "class Foo(@Suppress(\"PMD.TestRule\") val x: Int)");
    }

    @Test
    void suppressLocalVariable() {
        assertSuppressed("//PropertyDeclaration",
                "fun f() {\n  @Suppress(\"PMD.TestRule\")\n  val x = 1\n}");
    }

    @Test
    void doNotSuppressSiblingOfAnnotatedLocalVariable() {
        Report report = run("//PropertyDeclaration",
                "fun f() {\n  @Suppress(\"PMD.TestRule\")\n  val x = 1\n  val y = 2\n}");
        assertEquals(1, report.getViolations().size(), "violations");
        assertEquals(1, report.getSuppressedViolations().size(), "suppressed violations");
        assertEquals(4, report.getViolations().get(0).getBeginLine());
    }

    @Test
    void suppressWholeFileByFileAnnotation() {
        assertSuppressed("//FunctionDeclaration",
                "@file:Suppress(\"PMD.TestRule\")\n\nfun f() {}");
    }

    @Test
    void unusedSuppressionIsReported() {
        Report report = runWithUnnecessarySuppressionRule("@Suppress(\"PMD.TestRule\")\nfun f() {}", "//ClassDeclaration");
        assertEquals(1, report.getViolations().size());
        assertEquals("Unnecessary @Suppress annotation",
                report.getViolations().get(0).getDescription());
    }

    @Test
    void usedSuppressionIsNotReported() {
        Report report = runWithUnnecessarySuppressionRule("@Suppress(\"PMD.TestRule\")\nfun f() {}", "//FunctionDeclaration");
        assertEquals(0, report.getViolations().size());
        assertEquals(1, report.getSuppressedViolations().size());
    }

    @Test
    void nonPmdSuppressionIsNotReportedAsUnnecessary() {
        Report report = runWithUnnecessarySuppressionRule("@Suppress(\"UNCHECKED_CAST\")\nfun f() {}", "//ClassDeclaration");
        assertEquals(0, report.getViolations().size());
    }

    private static Report runWithUnnecessarySuppressionRule(String code, String xpath) {
        PMDConfiguration config = new PMDConfiguration();
        config.setIgnoreIncrementalAnalysis(true);
        config.setDefaultLanguageVersion(LanguageRegistry.PMD.getLanguageById("kotlin").getDefaultVersion());

        XPathRule rule = new XPathRule(XPathVersion.DEFAULT, xpath);
        rule.setLanguage(LanguageRegistry.PMD.getLanguageById("kotlin"));
        rule.setMessage("test");
        rule.setName("TestRule");

        UnnecessaryPmdSuppressionRule unnecessary = new UnnecessaryPmdSuppressionRule();
        unnecessary.setLanguage(LanguageRegistry.PMD.getLanguageById("kotlin"));
        unnecessary.setName("UnnecessaryPmdSuppression");
        unnecessary.setMessage("unnecessary");

        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            pmd.addRuleSet(RuleSet.forSingleRule(rule));
            pmd.addRuleSet(RuleSet.forSingleRule(unnecessary));
            pmd.files().addSourceFile(FileId.fromPathLikeString("snippet.kt"), code);
            return pmd.performAnalysisAndCollectReport();
        }
    }
}
