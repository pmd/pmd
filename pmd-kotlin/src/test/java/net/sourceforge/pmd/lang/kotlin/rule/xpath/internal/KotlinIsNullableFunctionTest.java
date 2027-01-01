/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.rule.xpath.internal;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.reporting.Report;

class KotlinIsNullableFunctionTest extends BaseKotlinXPathFunctionTest {

    private static final String RESOURCE_DIR =
            "net/sourceforge/pmd/lang/kotlin/rule/xpath/isNullable";

    @Test
    void isNullableMatchesNullableListProperty() {
        Report report = runXPath("//PropertyDeclaration[pmd-kotlin:isNullable()]",
                getResource(RESOURCE_DIR + "/NullableTypes.kt"));
        assertNoErrors(report);
        assertViolationAtLine(report, 3, "Expected violation at line 3 (items: List<String>?)");
    }

    @Test
    void isNullableMatchesNullableStringProperty() {
        Report report = runXPath("//PropertyDeclaration[pmd-kotlin:isNullable()]",
                getResource(RESOURCE_DIR + "/NullableTypes.kt"));
        assertNoErrors(report);
        assertViolationAtLine(report, 15, "Expected violation at line 15 (tag: String?)");
    }

    @Test
    void isNullableDoesNotMatchNonNullableListProperty() {
        Report report = runXPath("//PropertyDeclaration[pmd-kotlin:isNullable()]",
                getResource(RESOURCE_DIR + "/NullableTypes.kt"));
        assertNoErrors(report);
        assertNoViolationAtLine(report, 6, "Did not expect violation at line 6 (names: List<String>)");
    }

    @Test
    void isNullableMatchesNullableReturnType() {
        Report report = runXPath("//FunctionDeclaration[pmd-kotlin:isNullable()]",
                getResource(RESOURCE_DIR + "/NullableTypes.kt"));
        assertNoErrors(report);
        assertViolationAtLine(report, 9, "Expected violation at line 9 (findItem(): String?)");
    }

    @Test
    void isNullableDoesNotMatchNonNullableReturnType() {
        Report report = runXPath("//FunctionDeclaration[pmd-kotlin:isNullable()]",
                getResource(RESOURCE_DIR + "/NullableTypes.kt"));
        assertNoErrors(report);
        assertNoViolationAtLine(report, 12, "Did not expect violation at line 12 (getItem(): String)");
    }

    @Test
    void isNullableMatchesNullableFunctionParameter() {
        Report report = runXPath("//FunctionValueParameter[pmd-kotlin:isNullable()]",
                getResource(RESOURCE_DIR + "/NullableTypes.kt"));
        assertNoErrors(report);
        assertViolationAtLine(report, 18, "Expected violation at line 18 (input: String?)");
    }

    @Test
    void isNullableDoesNotMatchNonNullableFunctionParameter() {
        Report report = runXPath("//FunctionValueParameter[pmd-kotlin:isNullable()]",
                getResource(RESOURCE_DIR + "/NullableTypes.kt"));
        assertNoErrors(report);
        assertNoViolationAtLine(report, 21, "Did not expect violation at line 21 (input: String)");
    }

    @Test
    void isNullableMultipleDeclarations() {
        Report report = runXPath("//PropertyDeclaration[pmd-kotlin:isNullable()]",
                getResource(RESOURCE_DIR + "/NullableTypes.kt"));
        assertNoErrors(report);
        assertNoViolationAt(report, 24, 5,
                "Did not expect violation for nonNullFirst (String) sharing a line with a nullable declaration");
        assertViolationAt(report, 24, 36,
                "Expected violation for nullableSecond (String?) sharing a line with a non-nullable declaration");
    }

    @Test
    void isNullableDoesNotLeakDestructuredComponentOntoWholeDeclaration() {
        Report report = runXPath("//PropertyDeclaration[pmd-kotlin:isNullable()]",
                "fun f(p: Pair<String?, Int>) { val (a, b) = p }");
        assertNoErrors(report);
        assertNoViolationAtLine(report, 1,
                "Whole destructuring PropertyDeclaration must not inherit nullability of component 'a'");
    }

    @Test
    void isNullableMatchesNullableDestructuredComponent() {
        Report report = runXPath("//VariableDeclaration[pmd-kotlin:isNullable()]",
                "fun f(p: Pair<String?, Int>) { val (a, b) = p }");
        assertNoErrors(report);
        assertViolationAtLine(report, 1, "Expected violation on VariableDeclaration 'a' (String?)");
    }

    @Test
    void isNullableDoesNotLeakLoopVariableOntoForStatement() {
        String code = "fun f(items: List<String?>) {\n  for (s in items) { }\n}";
        Report forStatement = runXPath("//ForStatement[pmd-kotlin:isNullable()]", code);
        assertNoErrors(forStatement);
        assertNoViolationAtLine(forStatement, 2,
                "ForStatement must not inherit nullability of loop variable 's' (String?)");

        Report variable = runXPath("//ForStatement/VariableDeclaration[pmd-kotlin:isNullable()]", code);
        assertNoErrors(variable);
        assertViolationAtLine(variable, 2, "Expected violation on loop variable 's' (String?)");
    }
}
