/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.ast;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.lang.ast.ParseException;
import net.sourceforge.pmd.lang.java.BaseJavaTreeDumpTest;
import net.sourceforge.pmd.lang.java.JavaParsingHelper;
import net.sourceforge.pmd.lang.test.ast.BaseParsingHelper;

class Java28PreviewTreeDumpTest extends BaseJavaTreeDumpTest {
    private final JavaParsingHelper java28p =
            JavaParsingHelper.DEFAULT.withDefaultVersion("28-preview")
                    .withResourceContext(Java28PreviewTreeDumpTest.class, "jdkversiontests/java28p/");
    private final JavaParsingHelper java28 = java28p.withDefaultVersion("28");

    @Override
    public BaseParsingHelper<?, ?> getParser() {
        return java28p;
    }

    /**
     * Primitive types in patterns (JEP 532 in Java 27) have been discontinued with Java 28.
     *
     * @see <a href="https://inside.java/2026/12/08/quality-heads-up/">JDK 28: Discontinued Primitive Pattern Preview</a>
     */
    @Test
    void primitiveTypesInPatternsInstanceofAndSwitchAreNotAvailableInJava28Preview() {
        ParseException thrown = assertThrows(ParseException.class, () -> java28p.parseResource("../java27p/Jep532_PrimitiveTypesInPatternsInstanceofAndSwitch.java"));
        assertThat(thrown.getMessage(), containsString("Primitive types in patterns instanceof and switch is a preview feature of JDKs 23 to 27, you should select your language version accordingly"));
    }

    @Test
    void jep401ValueClasses() {
        doTest("Jep401_ValueClasses");
    }

    @Test
    void jep401ValueClassesBeforeJava28Preview() {
        ParseException thrown = assertThrows(ParseException.class, () -> java28.parseResource("Jep401_ValueClasses.java"));
        assertThat(thrown.getMessage(), containsString("Value classes is a preview feature of JDK 28, you should select your language version accordingly"));
    }

    @Test
    void jep401ValueClassesAreImplicitlyFinal() {
        ASTCompilationUnit root = java28p.parseResource("Jep401_ValueClasses.java");
        ASTClassDeclaration valueClass = root.descendants(ASTClassDeclaration.class).first();
        assertTrue(valueClass.hasModifiers(JModifier.VALUE));
        assertTrue(valueClass.hasModifiers(JModifier.FINAL));
        assertFalse(valueClass.hasExplicitModifiers(JModifier.FINAL));

        ASTFieldDeclaration instanceField = valueClass.descendants(ASTFieldDeclaration.class).first();
        assertEquals("x", instanceField.getVarIds().firstOrThrow().getName());
        assertTrue(instanceField.hasModifiers(JModifier.FINAL));
        ASTFieldDeclaration staticField = valueClass.descendants(ASTFieldDeclaration.class).get(1);
        assertFalse(staticField.hasModifiers(JModifier.FINAL));

        ASTClassDeclaration shape = root.descendants(ASTClassDeclaration.class)
                .filter(c -> "Shape".equals(c.getSimpleName())).firstOrThrow();
        assertFalse(shape.hasModifiers(JModifier.FINAL), "abstract value class is not final");
        ASTClassDeclaration identityClass = java28p.parse("class Foo { int x; }").descendants(ASTClassDeclaration.class).firstOrThrow();
        assertFalse(identityClass.hasModifiers(JModifier.FINAL));
        assertFalse(identityClass.descendants(ASTFieldDeclaration.class).firstOrThrow().hasModifiers(JModifier.FINAL));
    }

    @Test
    void jep401ValueIsRestrictedAsTypeName() {
        ParseException thrown = assertThrows(ParseException.class, () -> java28p.parse("class value {}"));
        assertThat(thrown.getMessage(), containsString("Since Java 28 Preview, 'value' is reserved and cannot be used as a type name"));
        thrown = assertThrows(ParseException.class, () -> java28p.parse("class Foo { value v; } class value {}"));
        assertThat(thrown.getMessage(), containsString("'value' is reserved and cannot be used as a type name"));
    }

    @Test
    void jep401ValueIsAValidTypeNameWithoutPreview() {
        java28.parse("class Foo { value v; } class value {}");
    }
}
