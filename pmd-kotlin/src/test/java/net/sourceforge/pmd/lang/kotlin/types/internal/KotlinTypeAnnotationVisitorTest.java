/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.types.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtCatchBlock;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtClassDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtClassParameter;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtDelegationSpecifier;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtFunctionDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtFunctionValueParameter;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtFunctionValueParameters;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtKotlinFile;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtMultiVariableDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtPropertyDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtSecondaryConstructor;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtSingleAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtUnescapedAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtVariableDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParsingHelper;
import net.sourceforge.pmd.lang.kotlin.ast.KtVariableDeclarationAttributes;
import net.sourceforge.pmd.lang.kotlin.types.KotlinNodeTypeData;
import net.sourceforge.pmd.lang.kotlin.types.KotlinTypeName;

/**
 * Tests that KotlinTypeAnnotationVisitor correctly annotates AST nodes with
 * type data during the parse step driven by KotlinLanguageProcessor.
 * Uses KotlinParsingHelper (which goes through KotlinLanguageProcessor)
 * to match production behaviour as closely as possible.
 */
class KotlinTypeAnnotationVisitorTest {

    private static final KotlinParsingHelper PARSER = KotlinParsingHelper.DEFAULT;

    // --- PropertyDeclaration ---

    @Test
    void propertyTypeNameMatchesKotlinType() {
        KtKotlinFile root = PARSER.parse("val x: String = \"hello\"");
        KtPropertyDeclaration prop = root.descendants(KtPropertyDeclaration.class).first();
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(prop)));
    }

    @Test
    void destructuringDeclarationTypeNameNotLeakedFromFirstComponent() {
        KtKotlinFile root = PARSER.parse("fun f() { val (a, b) = Pair(1, \"x\") }");
        KtPropertyDeclaration prop = root.descendants(KtPropertyDeclaration.class).first();
        // There is no single type for a destructuring declaration as a whole,
        // so no type should be assigned to the PropertyDeclaration node itself
        // (in particular, it must not leak the first component's type, e.g. kotlin.Int).
        assertNull(KotlinNodeTypeData.getType(prop));
    }

    @Test
    void destructuringComponentsHaveOwnTypeName() {
        KtKotlinFile root = PARSER.parse("fun f() { val (a, b) = Pair(1, \"x\") }");
        List<KtVariableDeclaration> vars = root.descendants(KtVariableDeclaration.class).toList();
        assertEquals(2, vars.size());
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(vars.get(0))));
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(vars.get(1))));
    }

    @Test
    void nonDestructuredVariableDeclarationHasOwnTypeNameToo() {
        KtKotlinFile root = PARSER.parse("val x: String = \"hello\"");
        KtVariableDeclaration var = root.descendants(KtVariableDeclaration.class).first();
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(var)));
    }

    @Test
    void forLoopVariableDeclarationHasOwnTypeName() {
        KtKotlinFile root = PARSER.parse("fun f(items: List<String>) { for (item in items) { } }");
        KtVariableDeclaration var = root.descendants(KtVariableDeclaration.class).first();
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(var)));
    }

    @Test
    void destructuredForLoopComponentsHaveOwnTypeName() {
        KtKotlinFile root = PARSER.parse(
                "fun f(pairs: List<Pair<Int, String>>) { for ((a, b) in pairs) { } }");
        List<KtVariableDeclaration> vars = root.descendants(KtVariableDeclaration.class).toList();
        assertEquals(2, vars.size());
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(vars.get(0))));
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(vars.get(1))));
    }

    @Test
    void explicitlyTypedLambdaParameterHasOwnTypeName() {
        KtKotlinFile root = PARSER.parse(
                "fun f(items: List<String>) { items.forEach { item: String -> } }");
        KtVariableDeclaration var = root.descendants(KtVariableDeclaration.class).first();
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(var)));
    }

    @Test
    void inferredLambdaParameterHasOwnTypeName() {
        KtKotlinFile root = PARSER.parse(
                "fun f(numbers: List<Int>) { numbers.forEach { n -> } }");
        KtVariableDeclaration var = root.descendants(KtVariableDeclaration.class).first();
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(var)));
    }

    @Test
    void variableDeclarationDoesNotTakeTypeFromAdjacentLine() {
        // "inferred" must get its own type, not the type of "typed" on the previous line through
        // the +/-1 line tolerance of the declaration index. Before kotlin-type-mapper 0.7.2,
        // inferred lambda parameters had no declaration entry and borrowed the adjacent type.
        KtKotlinFile root = PARSER.parse(
                "fun f(items: List<String>, numbers: List<Int>) {\n"
                + "    items.forEach { typed: String -> }\n"
                + "    numbers.forEach { inferred -> }\n"
                + "}");
        KtVariableDeclaration typed = root.descendants(KtVariableDeclaration.class).get(0);
        assertNotNull(typed);
        assertEquals(2, typed.getBeginLine());
        assertEquals("typed", typed.attributes(KtVariableDeclarationAttributes.class).getIdentifier());
        KtVariableDeclaration inferred = root.descendants(KtVariableDeclaration.class).get(1);
        assertNotNull(inferred);
        assertEquals(3, inferred.getBeginLine());
        assertEquals("inferred", inferred.attributes(KtVariableDeclarationAttributes.class).getIdentifier());
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(inferred)));
    }

    @Test
    void destructuredLambdaParameterComponentsHaveOwnTypeName() {
        KtKotlinFile root = PARSER.parse(
                "fun f(pairs: List<Pair<Int, String>>) { pairs.forEach { (a, b) -> } }");
        List<KtVariableDeclaration> vars = root.descendants(KtVariableDeclaration.class).toList();
        assertEquals(2, vars.size());
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(vars.get(0))));
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(vars.get(1))));
    }

    @Test
    void singleComponentDestructuringHasNoTypeOnPropertyDeclaration() {
        KtKotlinFile root = PARSER.parse("fun f() { val (only) = Pair(1, \"x\") }");
        KtPropertyDeclaration prop = root.descendants(KtPropertyDeclaration.class).first();
        // Same rule as "val (a, b)": no type on the declaration, even with one component
        assertNull(KotlinNodeTypeData.getType(prop));

        KtVariableDeclaration only = root.descendants(KtVariableDeclaration.class).first();
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(only)));
    }

    @Test
    void underscoreComponentDoesNotBorrowNeighbourType() {
        KtKotlinFile root = PARSER.parse("fun f() { val (_, b) = Pair(1, \"x\") }");
        List<KtVariableDeclaration> vars = root.descendants(KtVariableDeclaration.class).toList();
        assertEquals(2, vars.size());
        // "_" must never get b's type. Either null or kotlin.Int is fine,
        // depending on whether kotlin-type-mapper records "_".
        KotlinTypeName underscore = KotlinNodeTypeData.getType(vars.get(0));
        if (underscore != null) {
            assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(underscore));
        }
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(vars.get(1))));
    }

    @Test
    void sameNameOnOneLineResolvedByColumn() {
        KtKotlinFile root = PARSER.parse("fun f() { val x = run { val x = \"s\"; 1 } }");
        List<KtVariableDeclaration> vars = root.descendants(KtVariableDeclaration.class).toList();
        assertEquals(2, vars.size());
        // Outer x comes first in tree order and is Int; inner x is String
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(vars.get(0))));
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(vars.get(1))));
    }

    @Test
    void sameNameLambdaParametersOnOneLineResolvedByColumn() {
        KtKotlinFile root = PARSER.parse(
                "fun f(a: List<Int>, b: List<String>) { a.forEach { v -> b.forEach { v -> } } }");
        List<KtVariableDeclaration> vars = root.descendants(KtVariableDeclaration.class).toList();
        assertEquals(2, vars.size());
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(vars.get(0))));
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(vars.get(1))));
    }

    // --- MultiVariableDeclaration (type of the whole destructured value) ---

    @Test
    void multiVariableDeclarationOfValHasTypeOfWholeValue() {
        KtKotlinFile root = PARSER.parse("fun f() { val (a, b) = Pair(1, \"x\") }");
        KtMultiVariableDeclaration multi = root.descendants(KtMultiVariableDeclaration.class).first();
        assertEquals("kotlin.Pair<kotlin.Int, kotlin.String>",
                KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(multi)));
    }

    @Test
    void multiVariableDeclarationOfForLoopHasTypeOfElement() {
        KtKotlinFile root = PARSER.parse(
                "fun f(pairs: List<Pair<Int, String>>) { for ((a, b) in pairs) { } }");
        KtMultiVariableDeclaration multi = root.descendants(KtMultiVariableDeclaration.class).first();
        assertEquals("kotlin.Pair<kotlin.Int, kotlin.String>",
                KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(multi)));
    }

    @Test
    void multiVariableDeclarationOfLambdaParameterHasTypeOfParameter() {
        KtKotlinFile root = PARSER.parse(
                "fun f(pairs: List<Pair<Int, String>>) { pairs.forEach { (a, b) -> } }");
        KtMultiVariableDeclaration multi = root.descendants(KtMultiVariableDeclaration.class).first();
        assertEquals("kotlin.Pair<kotlin.Int, kotlin.String>",
                KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(multi)));
    }

    @Test
    void multiVariableDeclarationWithSingleOrUnderscoreComponentHasWholeType() {
        KtKotlinFile root = PARSER.parse(
                "fun f() {\n  val (only) = Pair(1, \"x\")\n  val (_, b) = Pair(1, \"x\")\n}");
        List<KtMultiVariableDeclaration> multis = root.descendants(KtMultiVariableDeclaration.class).toList();
        assertEquals(2, multis.size());
        for (KtMultiVariableDeclaration multi : multis) {
            assertEquals("kotlin.Pair<kotlin.Int, kotlin.String>",
                    KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(multi)));
        }
    }

    @Test
    void multiVariableDeclarationsOnOneLineResolvedByColumn() {
        KtKotlinFile root = PARSER.parse(
                "fun f() { val (a, b) = Pair(1, \"x\"); val (c, d) = Pair(\"s\", 2.0) }");
        List<KtMultiVariableDeclaration> multis = root.descendants(KtMultiVariableDeclaration.class).toList();
        assertEquals(2, multis.size());
        assertEquals("kotlin.Pair<kotlin.Int, kotlin.String>",
                KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(multis.get(0))));
        assertEquals("kotlin.Pair<kotlin.String, kotlin.Double>",
                KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(multis.get(1))));
    }

    @Test
    void multiLineMultiVariableDeclarationHasWholeType() {
        KtKotlinFile root = PARSER.parse(
                "fun f() {\n  val (\n    a,\n    b\n  ) = Pair(1, \"x\")\n}");
        KtMultiVariableDeclaration multi = root.descendants(KtMultiVariableDeclaration.class).first();
        assertEquals("kotlin.Pair<kotlin.Int, kotlin.String>",
                KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(multi)));
    }

    // --- FunctionDeclaration ---

    @Test
    void returnTypeNameMatchesKotlinType() {
        KtKotlinFile root = PARSER.parse("fun count(): Int = 42");
        KtFunctionDeclaration fn = root.descendants(KtFunctionDeclaration.class).first();
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getReturnType(fn)));
    }

    @Test
    void secondaryConstructorIsNotMatchedWithAnotherOnSameLine() {
        // The second constructor starts on the line of the first one and ends on a later line.
        KtKotlinFile root = PARSER.parse("class Box { constructor(a: Int) {}; constructor(a: String, b: Int) {\n}}");
        List<KtSecondaryConstructor> constructors = root.descendants(KtSecondaryConstructor.class).toList();
        assertEquals(2, constructors.size());
        assertEquals(Arrays.asList("kotlin.String", "kotlin.Int"), parameterTypes(constructors.get(1)));
    }

    private static List<String> parameterTypes(KtSecondaryConstructor constructor) {
        return constructor.children(KtFunctionValueParameters.class).take(1)
                .children(KtFunctionValueParameter.class)
                .toStream()
                .map(parameter -> KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(parameter)))
                .collect(Collectors.toList());
    }

    @Test
    void annotatedSecondaryConstructorIsNotMatchedWithAnotherOnSameLine() {
        // The node of the second constructor starts before its annotation.
        KtKotlinFile root = PARSER.parse("class Box { constructor(a: Int) {}; @Deprecated(\"\") constructor(a: String, b: Int) {\n}}");
        List<KtSecondaryConstructor> constructors = root.descendants(KtSecondaryConstructor.class).toList();
        assertEquals(2, constructors.size());
        assertEquals(Arrays.asList("kotlin.String", "kotlin.Int"), parameterTypes(constructors.get(1)));
    }

    // --- CatchBlock ---

    @Test
    void catchBlockTypeNameSet() {
        KtKotlinFile root = PARSER.parse(
                "fun f() { try { } catch (e: IllegalArgumentException) { } }");
        KtCatchBlock catchBlock = root.descendants(KtCatchBlock.class).first();
        assertNotNull(catchBlock);
        assertEquals("java.lang.IllegalArgumentException", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(catchBlock)));
    }

    @Test
    void functionParameterTypeNameMatchesListType() {
        KtKotlinFile root = PARSER.parse(
                "fun f(items: List<String>) { for (item in items) { } }");
        KtFunctionValueParameter param = root.descendants(KtFunctionValueParameter.class).first();
        assertNotNull(param);
        assertEquals("kotlin.collections.List<kotlin.String>", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(param)));
    }

    // --- Primary constructor parameters without val/var and secondary constructors ---

    // kotlin-type-mapper reports no declaration for a primary constructor parameter without val/var,
    // so there is no type for it. It must not borrow the type of a neighbouring parameter.
    @Test
    void primaryConstructorParameterWithoutValDoesNotLeakNeighbourType() {
        KtKotlinFile root = PARSER.parse("class Foo(name: String, val id: Int)");
        List<KtClassParameter> params = root.descendants(KtClassParameter.class).toList();
        assertEquals(2, params.size());
        assertNull(KotlinNodeTypeData.getType(params.get(0)));
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(params.get(1))));
    }

    @Test
    void secondaryConstructorParametersHaveTypes() {
        KtKotlinFile root = PARSER.parse(
                "class Foo {\n  constructor(name: String, count: Int)\n}");
        List<KtFunctionValueParameter> params = root.descendants(KtFunctionValueParameter.class).toList();
        assertEquals(2, params.size());
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(params.get(0))));
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(params.get(1))));
    }

    @Test
    void severalSecondaryConstructorsGetTheirOwnParameterTypes() {
        KtKotlinFile root = PARSER.parse(
                "class Foo {\n  constructor(a: String)\n  constructor(b: Int)\n}");
        List<KtFunctionValueParameter> params = root.descendants(KtFunctionValueParameter.class).toList();
        assertEquals(2, params.size());
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(params.get(0))));
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(params.get(1))));
    }

    @Test
    void parametersOfAClassWithoutExplicitConstructorAreNotTouched() {
        KtKotlinFile root = PARSER.parse("class Foo");
        assertEquals(0, root.descendants(KtClassParameter.class).count());
    }

    // --- ClassParameter (primary constructor val/var) ---

    @Test
    void classParameterTypeNameSet() {
        KtKotlinFile root = PARSER.parse("class Foo(val name: String)");
        KtClassParameter param = root.descendants(KtClassParameter.class).first();
        assertNotNull(param);
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(param)));
    }

    // --- ClassDeclaration ---

    @Test
    void classDeclarationTypeNameSetToSimpleName() {
        // No package → simple name only (no FQN)
        KtKotlinFile root = PARSER.parse("class MyService");
        KtClassDeclaration clazz = root.descendants(KtClassDeclaration.class).first();
        assertNotNull(clazz);
        assertEquals("MyService", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(clazz)));
    }

    @Test
    void classDeclarationTypeNameSetToFqnWhenPackageDeclared() {
        KtKotlinFile root = PARSER.parse("package com.example\nclass MyService");
        KtClassDeclaration clazz = root.descendants(KtClassDeclaration.class).first();
        assertNotNull(clazz);
        assertEquals("com.example.MyService", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(clazz)));
    }

    // --- DelegationSpecifier (extends / implements) ---

    @Test
    void delegationSpecifierTypeNameSetForSuperclass() {
        KtKotlinFile root = PARSER.parse("class Foo : Exception(\"msg\")");
        KtDelegationSpecifier spec = root.descendants(KtDelegationSpecifier.class).first();
        assertNotNull(spec);
        assertEquals("java.lang.Exception", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(spec)));
    }

    @Test
    void delegationSpecifierTypeNameSetForInterface() {
        KtKotlinFile root = PARSER.parse("class Foo : java.io.Serializable");
        KtDelegationSpecifier spec = root.descendants(KtDelegationSpecifier.class).first();
        assertNotNull(spec);
        assertEquals("java.io.Serializable", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(spec)));
    }

    // --- Annotation FQN ---

    @Test
    void annotationFqNamesSetOnFunctionDeclaration() {
        KtKotlinFile root = PARSER.parse("@Deprecated(\"use bar\") fun foo() {}");
        KtFunctionDeclaration fn = root.descendants(KtFunctionDeclaration.class).first();
        assertNotNull(fn);
        List<String> annotations = KotlinNodeTypeData.getAnnotationFqNames(fn);
        assertNotNull(annotations);
        assertEquals("kotlin.Deprecated", String.join(",", annotations));
    }

    // --- Multiline and complex constructs: line-number assertions prove ktm and PMD agree ---

    @Test
    void multipleAnnotationsOnSeparateLinesSetOnFunction() {
        // @Deprecated on line 1, @Suppress on line 2, fun on line 3.
        // ktm docs: "for annotated declarations, line = annotation line" → line 1.
        // PMD: KtFunctionDeclaration begins at the first token → line 1.
        // Type must be set without needing the +/-1 fallback.
        KtKotlinFile root = PARSER.parse(
                "@Deprecated(\"use bar\")\n"
                + "@Suppress(\"unused\")\n"
                + "fun foo(): String = \"x\"");
        KtFunctionDeclaration fn = root.descendants(KtFunctionDeclaration.class).first();
        assertNotNull(fn);
        assertEquals(1, fn.getBeginLine(), "PMD node must start on annotation line 1");
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getReturnType(fn)));
        List<String> annotations = KotlinNodeTypeData.getAnnotationFqNames(fn);
        assertNotNull(annotations);
        assertEquals(2, annotations.size());
    }

    @Test
    void multilineFunctionDeclarationReturnTypeSet() {
        // fun keyword on line 1; params on lines 2-3; return type on line 4.
        // Both PMD and ktm should report line 1 for the declaration.
        KtKotlinFile root = PARSER.parse(
                "fun longName(\n"
                + "    param1: String,\n"
                + "    param2: Int\n"
                + "): List<String> = listOf(param1)");
        KtFunctionDeclaration fn = root.descendants(KtFunctionDeclaration.class).first();
        assertNotNull(fn);
        assertEquals(1, fn.getBeginLine(), "PMD node must start on line 1 (fun keyword)");
        assertEquals("kotlin.collections.List<kotlin.String>", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getReturnType(fn)));
    }

    @Test
    void propertyWithLeadingBlankLinesTypeSet() {
        // val on line 3 (after 2 blank lines); both PMD and ktm must agree on line 3.
        KtKotlinFile root = PARSER.parse(
                "\n"
                + "\n"
                + "val x: Int = 42");
        KtPropertyDeclaration prop = root.descendants(KtPropertyDeclaration.class).first();
        assertNotNull(prop);
        assertEquals(3, prop.getBeginLine(), "PMD node must start on line 3");
        assertEquals("kotlin.Int", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(prop)));
    }

    @Test
    void lambdaParameterTypeSetInForEach() {
        // Function parameter on line 1; lambda body on lines 2-4.
        // KtFunctionValueParameter for 'items' is on line 1 in both PMD and ktm.
        KtKotlinFile root = PARSER.parse(
                "fun f(items: List<String>) {\n"
                + "    items.forEach { item ->\n"
                + "        println(item)\n"
                + "    }\n"
                + "}");
        KtFunctionValueParameter param = root.descendants(KtFunctionValueParameter.class).first();
        assertNotNull(param);
        assertEquals(1, param.getBeginLine(), "PMD node must start on line 1");
        assertEquals("kotlin.collections.List<kotlin.String>", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(param)));
    }

    @Test
    void chainedCallPropertyTypeSet() {
        // val on line 1; chained .filter on line 2; .first() on line 3.
        // KtPropertyDeclaration starts on line 1 in both PMD and ktm.
        KtKotlinFile root = PARSER.parse(
                "val result: String = listOf(\"a\", \"b\")\n"
                + "    .filter { it.isNotEmpty() }\n"
                + "    .first()");
        KtPropertyDeclaration prop = root.descendants(KtPropertyDeclaration.class).first();
        assertNotNull(prop);
        assertEquals(1, prop.getBeginLine(), "PMD node must start on line 1");
        assertEquals("kotlin.String", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(prop)));
    }

    // --- Regression: #6891 KtModifiers vs KtModifier in collectAnnotationNodes ---

    @Test
    void unescapedAnnotationOnFunctionHasTypeName() {
        KtKotlinFile root = PARSER.parse("@Deprecated(\"use X\") fun foo(): String = \"\"");
        KtUnescapedAnnotation ann = root.descendants(KtUnescapedAnnotation.class).first();
        assertNotNull(ann);
        assertEquals("kotlin.Deprecated", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(ann)));
    }

    @Test
    void singleAnnotationHasTypeName() {
        KtKotlinFile root = PARSER.parse("@Deprecated(\"use X\") fun foo(): String = \"\"");
        KtSingleAnnotation ann = root.descendants(KtSingleAnnotation.class).first();
        assertNotNull(ann);
        assertEquals("kotlin.Deprecated", KotlinTypeName.displayStringOf(KotlinNodeTypeData.getType(ann)));
    }
}
