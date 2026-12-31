/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import java.util.HashMap;
import java.util.List;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.lang.LanguageProcessor;
import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.java.JavaParsingHelper;
import net.sourceforge.pmd.lang.java.ast.ASTCompilationUnit;
import net.sourceforge.pmd.lang.java.ast.JavaNode;
import net.sourceforge.pmd.lang.rule.Rule;
import net.sourceforge.pmd.lang.rule.RuleTargetSelector;
import net.sourceforge.pmd.lang.rule.xpath.XPathRule;
import net.sourceforge.pmd.lang.rule.xpath.XPathVersion;
import net.sourceforge.pmd.lang.rule.xpath.impl.XPathHandler;
import net.sourceforge.pmd.lang.rule.xpath.internal.DeprecatedAttrLogger;
import net.sourceforge.pmd.lang.rule.xpath.internal.SaxonXPathRuleQuery;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.properties.PropertyFactory;
import net.sourceforge.pmd.reporting.Report;
import net.sourceforge.pmd.reporting.RuleViolation;

/**
 * @author daniels
 */
class XPathRuleTest {

    private XPathRule makeXPath(String expression) {
        return JavaParsingHelper.DEFAULT.newXpathRule(expression);
    }

    @Test
    void testImageIsAccessibleAsFormatArgument() {
        XPathRule rule = makeXPath("//VariableId[string-length(@Name) < 3]");
        rule.setMessage("{0}");
        Report report = getReportForTestString(rule, TEST1);
        RuleViolation rv = report.getViolations().get(0);
        assertEquals("a", rv.getDescription());
    }


    @Test
    void testXPathMultiProperty() throws Exception {
        XPathRule rule = makeXPath("//VariableId[@Name=$forbiddenNames]");
        rule.setMessage("Avoid vars");
        PropertyDescriptor<List<String>> varDescriptor
            = PropertyFactory.stringListProperty("forbiddenNames")
                             .desc("Forbidden names")
                             .defaultValues("forbid1", "forbid2")
                             .availableInXPath(true)
                             .build();

        rule.definePropertyDescriptor(varDescriptor);

        Report report = getReportForTestString(rule, TEST3);
        assertEquals(2, report.getViolations().size());
    }


    @Test
    void testVariables() throws Exception {
        XPathRule rule = makeXPath("//VariableId[@Name=$var]");
        rule.setMessage("Avoid vars");
        PropertyDescriptor<String> varDescriptor =
            PropertyFactory.stringProperty("var").desc("Test var").defaultValue("").availableInXPath(true).build();
        rule.definePropertyDescriptor(varDescriptor);
        rule.setProperty(varDescriptor, "fiddle");
        Report report = getReportForTestString(rule, TEST2);
        RuleViolation rv = report.getViolations().get(0);
        assertEquals(3, rv.getBeginLine());
    }

    @Test
    void testFnPrefixOnSaxon() throws Exception {
        XPathRule rule = makeXPath("//VariableId[fn:matches(@Name, 'fiddle')]");
        Report report = getReportForTestString(rule, TEST2);
        RuleViolation rv = report.getViolations().get(0);
        assertEquals(3, rv.getBeginLine());
    }

    @Test
    void testNoFnPrefixOnSaxon() {
        XPathRule rule = makeXPath("//VariableId[matches(@Name, 'fiddle')]");
        Report report = getReportForTestString(rule, TEST2);
        RuleViolation rv = report.getViolations().get(0);
        assertEquals(3, rv.getBeginLine());
    }

    @Test
    void testSimpleQueryIsRuleChain() {
        // ((/)/descendant::element(Q{}VariableId))[matches(convertUntyped(data(@Name)), "fiddle", "")]
        assertIsRuleChain("//VariableId[matches(@Name, 'fiddle')]");
    }

    @Test
    void testSimpleQueryIsRuleChain2() {
        // docOrder(((/)/descendant-or-self::node())/(child::element(ClassType)[typeIs("java.util.Vector")]))
        assertIsRuleChain("//ClassType[pmd-java:typeIs('java.util.Vector')]");
    }

    private void assertIsRuleChain(String xpath) {
        XPathRule rule = makeXPath(xpath);
        try (LanguageProcessor proc = JavaParsingHelper.DEFAULT.newProcessor()) {
            rule.initialize(proc);
            assertNotSame(rule.getTargetSelector(), RuleTargetSelector.forRootOnly(), "Not recognized as a rulechain query: " + xpath);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }


    /**
     * Following sibling check: See https://sourceforge.net/p/pmd/bugs/1209/
     *
     * @throws Exception any error
     */
    @Test
    void testFollowingSibling() throws Exception {
        final String source = "public interface dummy extends Foo, Bar, Baz {}";
        ASTCompilationUnit cu = JavaParsingHelper.DEFAULT.parse(source);

        String xpath = "//ExtendsList/ClassType/following-sibling::ClassType";


        SaxonXPathRuleQuery xpathRuleQuery = new SaxonXPathRuleQuery(xpath,
                                                                     XPathVersion.DEFAULT,
                                                                     new HashMap<>(),
                                                                     XPathHandler.noFunctionDefinitions(),
                                                                     DeprecatedAttrLogger.noop());
        List<Node> nodes = xpathRuleQuery.evaluate(cu);
        assertEquals(2, nodes.size());
        assertEquals("Bar", ((JavaNode) nodes.get(0)).getText().toString());
        assertEquals("Baz", ((JavaNode) nodes.get(1)).getText().toString());
    }

    @Test
    void testLoneSurrogatesAreSelectedAsReplacementCharacter() {
        String code = "class Foo { String s = \"\\uD834\\uD834\"; }";

        assertFinds(1, "//StringLiteral[@ConstValue = '\uFFFD\uFFFD']", code);
        assertFinds(1, "//StringLiteral[@ConstValue = codepoints-to-string((65533, 65533))]", code);
        assertFinds(1, "//StringLiteral[@Image = '\"\uFFFD\uFFFD\"']", code);
        assertFinds(0, "//StringLiteral[@ConstValue = '\\uD834\\uD834']", code);
        assertFinds(0, "//StringLiteral[@Image = '\"\\uD834\\uD834\"']", code);
    }

    @Test
    void testLoneSurrogatesInStringValueOfAttribute() {
        String code = "class Foo { String s = \"\\uD834\\uD834\"; }";

        assertFinds(1, "//StringLiteral[string(@ConstValue) = '\uFFFD\uFFFD']", code);
    }

    @Test
    void testFunctionsOnStringValueWithLoneSurrogates() {
        String code = "class Foo { String s = \"\\uD834\\uD834\"; }";

        assertFinds(0, "//StringLiteral[matches(string(@ConstValue), 'x')]", code);
        assertFinds(1, "//StringLiteral[@ConstValue[string-length() = 2]]", code);
    }

    @Test
    void testLoneSurrogatesInFunctionResult() {
        String code = "class Foo { String s; // \\uD834\\uD834\n }";

        assertFinds(1, "//FieldDeclaration[matches(pmd-java:getCommentOn(), '\uFFFD\uFFFD')]", code);
    }

    @Test
    void testSurrogatePairIsSelectedAsOneCharacter() {
        String code = "class Foo { String s = \"\\uD834\\uDD1E\"; }";

        assertFinds(1, "//StringLiteral[@ConstValue = '\uD834\uDD1E']", code);
        assertFinds(1, "//StringLiteral[string-length(@ConstValue) = 1]", code);
        assertFinds(0, "//StringLiteral[contains(@ConstValue, '\uFFFD')]", code);
    }

    private void assertFinds(int numViolations, String xpath, String code) {
        Report report = getReportForTestString(makeXPath(xpath), code);
        assertEquals(numViolations, report.getViolations().size(), xpath);
    }

    private static Report getReportForTestString(Rule r, String test) {
        return JavaParsingHelper.DEFAULT.executeRule(r, test);
    }


    private static final String TEST1 = "public class Foo {\n"
        + " int a;\n"
        + "}";

    private static final String TEST2 = "public class Foo {\n"
        + " int faddle;\n"
        + " int fiddle;\n"
        + "}";


    private static final String TEST3 = "public class Foo {\n"
        + " int forbid1; int forbid2; int forbid1$forbid2;\n"
        + "}";

}
