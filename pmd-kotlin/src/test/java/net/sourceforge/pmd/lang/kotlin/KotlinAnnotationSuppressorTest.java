/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.PMDConfiguration;
import net.sourceforge.pmd.PmdAnalysis;
import net.sourceforge.pmd.lang.LanguageRegistry;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.rule.Rule;
import net.sourceforge.pmd.lang.rule.RuleSet;
import net.sourceforge.pmd.lang.rule.impl.UnnecessaryPmdSuppressionRule;
import net.sourceforge.pmd.lang.rule.xpath.XPathRule;
import net.sourceforge.pmd.lang.rule.xpath.XPathVersion;
import net.sourceforge.pmd.reporting.Report;
import net.sourceforge.pmd.util.internal.AuxClasspathUtil;

class KotlinAnnotationSuppressorTest {

    private static Report run(String xpath, String code) {
        return run(xpath, code, false);
    }

    private static Report run(String xpath, String code, boolean withAuxClasspath) {
        return analyze(newConfig(withAuxClasspath), code, newTestRule(xpath));
    }

    private static PMDConfiguration newConfig(boolean withAuxClasspath) {
        PMDConfiguration config = new PMDConfiguration();
        config.setIgnoreIncrementalAnalysis(true);
        if (withAuxClasspath) {
            config.setAuxClasspath(AuxClasspathUtil.toRawClasspath(AuxClasspathUtil.getRuntimeClasspath()));
        }
        config.setDefaultLanguageVersion(LanguageRegistry.PMD.getLanguageById("kotlin").getDefaultVersion());
        return config;
    }

    private static XPathRule newTestRule(String xpath) {
        XPathRule rule = new XPathRule(XPathVersion.DEFAULT, xpath);
        rule.setLanguage(LanguageRegistry.PMD.getLanguageById("kotlin"));
        rule.setMessage("test");
        rule.setName("TestRule");
        return rule;
    }

    private static Report analyze(PMDConfiguration config, String code, Rule... rules) {
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            for (Rule rule : rules) {
                pmd.addRuleSet(RuleSet.forSingleRule(rule));
            }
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

    private static void assertAllSuppressed(String xpath, String code) {
        Report report = run(xpath, code);
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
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
    void doNotSuppressBlankValue() {
        assertReported("//FunctionDeclaration",
                "@Suppress(\"\")\nfun f() {}");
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
    void suppressProperty() {
        Report report = run("//PropertyDeclaration",
                "class Foo {\n  @Suppress(\"PMD.TestRule\")\n  private val unused = 1\n  val other = 2\n}");
        assertEquals(1, report.getSuppressedViolations().size(), "suppressed violations");
        assertEquals(2, report.getSuppressedViolations().get(0).getRuleViolation().getBeginLine());
        assertEquals(1, report.getViolations().size(), "violations");
        assertEquals(4, report.getViolations().get(0).getBeginLine());
    }

    @Test
    void suppressConstructorParameter() {
        assertSuppressed("//ClassParameter",
                "class Foo(@Suppress(\"PMD.TestRule\") val x: Int)");
    }

    @Test
    void suppressLocalVariable() {
        Report report = run("//PropertyDeclaration",
                "fun f() {\n  @Suppress(\"PMD.TestRule\")\n  val x = 1\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertEquals(1, report.getSuppressedViolations().size(), "suppressed violations");
        assertEquals(3, report.getSuppressedViolations().get(0).getRuleViolation().getBeginLine());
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
    void suppressWithFullyQualifiedAnnotationName() {
        assertSuppressed("//FunctionDeclaration", "@kotlin.Suppress(\"PMD.TestRule\")\nfun f() {}");
    }

    @Test
    void suppressWithNamedArrayArgument() {
        assertSuppressed("//FunctionDeclaration", "@Suppress(names = [\"PMD.TestRule\"])\nfun f() {}");
    }

    @Test
    void suppressWithRawStringLiteral() {
        assertSuppressed("//FunctionDeclaration", "@Suppress(\"\"\"PMD.TestRule\"\"\")\nfun f() {}");
    }

    @Test
    void doNotResolveStringTemplates() {
        assertReported("//FunctionDeclaration",
                "val rule = \"TestRule\"\n@Suppress(\"PMD.$rule\")\nfun f() {}");
    }

    @Test
    void suppressPropertyAccessor() {
        assertSuppressed("//PropertyDeclaration//Getter",
                "class Foo {\n  val x: Int\n    @Suppress(\"PMD.TestRule\")\n    get() = 1\n}");
    }

    @Test
    void suppressEnumEntry() {
        assertSuppressed("//EnumEntry",
                "enum class E {\n  @Suppress(\"PMD.TestRule\")\n  A\n}");
    }

    @Test
    void suppressMultipleFileAnnotationsAndPackage() {
        assertSuppressed("//FunctionDeclaration",
                "@file:JvmName(\"X\")\n@file:Suppress(\"PMD.TestRule\")\npackage foo\n\nfun f() {}");
    }

    @Test
    void suppressChainedCallInAnnotatedFunction() {
        Report report = run("//CallSuffix",
                "@Suppress(\"PMD.TestRule\")\nfun f(s: String) {\n  s.trim().lowercase()\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertEquals(2, report.getSuppressedViolations().size(), "suppressed violations");
    }

    @Test
    void suppressChainedCallWithAnnotatedStatement() {
        Report report = run("//PostfixUnaryExpression[.//CallSuffix]",
                "fun f(s: String) {\n  @Suppress(\"PMD.TestRule\")\n  s.trim().lowercase()\n  s.trim().lowercase()\n}");
        assertEquals(1, report.getSuppressedViolations().size(), "suppressed violations");
        assertEquals(1, report.getViolations().size(), "violations");
        assertEquals(4, report.getViolations().get(0).getBeginLine());
    }

    @Test
    void suppressFunctionParameter() {
        assertAllSuppressed("//FunctionValueParameter", "fun f(@Suppress(\"PMD.TestRule\") x: Int) {}");
    }

    @Test
    void suppressTypeParameter() {
        assertAllSuppressed("//TypeParameter", "fun <@Suppress(\"PMD.TestRule\") T> f() {}");
    }

    @Test
    void suppressIfStatement() {
        assertAllSuppressed("//IfExpression", "fun f(b: Boolean) {\n  @Suppress(\"PMD.TestRule\")\n  if (b) {}\n}");
    }

    @Test
    void suppressLambdaParameter() {
        assertAllSuppressed("//LambdaParameter//VariableDeclaration", "fun f() {\n  val l = { @Suppress(\"PMD.TestRule\") x: Int -> x }\n}");
    }

    @Test
    void resolvedKotlinSuppressSuppresses() {
        Report report = run("//FunctionDeclaration", "@Suppress(\"PMD.TestRule\")\nfun f() {}", true);
        assertEquals(0, report.getViolations().size(), "violations");
        assertEquals(1, report.getSuppressedViolations().size(), "suppressed violations");
    }

    @Test
    void resolvedJavaSuppressWarningsSuppresses() {
        Report report = run("//FunctionDeclaration", "@SuppressWarnings(\"PMD.TestRule\")\nfun f() {}", true);
        assertEquals(0, report.getViolations().size(), "violations");
        assertEquals(1, report.getSuppressedViolations().size(), "suppressed violations");
    }

    @Test
    void unresolvedAnnotationFallsBackToName() {
        String code = "package p\n"
                + "annotation class Suppress(vararg val names: String)\n"
                + "@Suppress(\"PMD.TestRule\")\n"
                + "fun f() {}";
        Report report = run("//FunctionDeclaration", code, false);
        assertEquals(0, report.getViolations().size(), "violations");
        assertEquals(1, report.getSuppressedViolations().size(), "suppressed violations");
    }

    @Test
    void suppressPrimaryConstructor() {
        assertSuppressed("//PrimaryConstructor", "class A @Suppress(\"PMD.TestRule\") constructor(x: Int)");
    }

    @Test
    void annotatedLambdaSuppressesOnlyItsBody() {
        Report report = run("//CallSuffix",
                "fun f(l: List<Int>) {\n  l.forEach @Suppress(\"PMD.TestRule\") { it.toString() }\n  l.forEach { it.toString() }\n}");
        assertEquals(1, report.getSuppressedViolations().size(), "suppressed violations");
        assertEquals(2, report.getSuppressedViolations().get(0).getRuleViolation().getBeginLine());
        assertEquals(3, report.getViolations().size(), "violations");
    }

    @Test
    void useSiteTargetCoversWholeDeclaration() {
        assertSuppressed("//Setter",
                "class A {\n  @get:Suppress(\"PMD.TestRule\")\n  var x: Int = 0\n    set(v) { field = v }\n}");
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
        PMDConfiguration config = newConfig(false);
        UnnecessaryPmdSuppressionRule unnecessary = new UnnecessaryPmdSuppressionRule();
        unnecessary.setLanguage(LanguageRegistry.PMD.getLanguageById("kotlin"));
        unnecessary.setName("UnnecessaryPmdSuppression");
        unnecessary.setMessage("unnecessary");
        return analyze(config, code, newTestRule(xpath), unnecessary);
    }
}
