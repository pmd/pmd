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
        PMDConfiguration config = new PMDConfiguration();
        config.setIgnoreIncrementalAnalysis(true);
        if (withAuxClasspath) {
            config.setAuxClasspath(AuxClasspathUtil.toRawClasspath(AuxClasspathUtil.getRuntimeClasspath()));
        }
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
    void suppressWithUseSiteTarget() {
        assertSuppressed("//PropertyDeclaration",
                "class Foo {\n  @field:Suppress(\"PMD.TestRule\")\n  val x = 1\n}");
    }

    @Test
    void suppressSecondaryConstructor() {
        assertSuppressed("//SecondaryConstructor",
                "class Foo {\n  @Suppress(\"PMD.TestRule\")\n  constructor(x: Int)\n}");
    }

    @Test
    void suppressEnumEntry() {
        assertSuppressed("//EnumEntry",
                "enum class E {\n  @Suppress(\"PMD.TestRule\")\n  A\n}");
    }

    @Test
    void suppressCompanionObjectMember() {
        assertSuppressed("//FunctionDeclaration",
                "class Foo {\n  @Suppress(\"PMD.TestRule\")\n  companion object {\n    fun f() {}\n  }\n}");
    }

    @Test
    void suppressTypeAlias() {
        assertSuppressed("//TypeAlias", "@Suppress(\"PMD.TestRule\")\ntypealias A = String");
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
        Report report = run("//FunctionValueParameter", "fun f(@Suppress(\"PMD.TestRule\") x: Int) {}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressTypeParameter() {
        Report report = run("//TypeParameter", "fun <@Suppress(\"PMD.TestRule\") T> f() {}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressPropertySetter() {
        Report report = run("//Setter", "class Foo {\n  var x: Int = 0\n    @Suppress(\"PMD.TestRule\")\n    set(v) { field = v }\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressExpressionBodyFunction() {
        Report report = run("//CallSuffix", "@Suppress(\"PMD.TestRule\")\nfun f(s: String) = s.trim()");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressTopLevelProperty() {
        Report report = run("//PropertyDeclaration", "@Suppress(\"PMD.TestRule\")\nval x = 1");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressNestedClass() {
        Report report = run("//FunctionDeclaration", "@Suppress(\"PMD.TestRule\")\nclass A {\n  class B {\n    fun f() {}\n  }\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressInterfaceMember() {
        Report report = run("//FunctionDeclaration", "interface I {\n  @Suppress(\"PMD.TestRule\")\n  fun f()\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressAnonymousObject() {
        Report report = run("//ObjectLiteral", "fun g(): Any {\n  @Suppress(\"PMD.TestRule\")\n  val o = object : Any() {\n    fun f() {}\n  }\n  return o\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressForLoopVariable() {
        Report report = run("//ForStatement", "fun f(l: List<Int>) {\n  @Suppress(\"PMD.TestRule\")\n  for (i in l) {}\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressIfStatement() {
        Report report = run("//IfExpression", "fun f(b: Boolean) {\n  @Suppress(\"PMD.TestRule\")\n  if (b) {}\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressLambdaExpression() {
        Report report = run("//LambdaLiteral", "fun f() {\n  @Suppress(\"PMD.TestRule\")\n  val l = { 1 }\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressLambdaParameter() {
        Report report = run("//LambdaParameter//VariableDeclaration", "fun f() {\n  val l = { @Suppress(\"PMD.TestRule\") x: Int -> x }\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressImportDirective() {
        Report report = run("//ImportHeader", "@file:Suppress(\"PMD.TestRule\")\nimport java.util.List\nfun f() {}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressClassInsideFunction() {
        Report report = run("//ClassDeclaration", "fun f() {\n  @Suppress(\"PMD.TestRule\")\n  class Local\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
    }

    @Test
    void suppressMultiLineAnnotatedChain() {
        Report report = run("//CallSuffix", "@Suppress(\"PMD.TestRule\")\nfun f(s: String) {\n  s\n    .trim()\n    .lowercase()\n}");
        assertEquals(0, report.getViolations().size(), "violations");
        assertFalse(report.getSuppressedViolations().isEmpty(), "suppressed violations");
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
