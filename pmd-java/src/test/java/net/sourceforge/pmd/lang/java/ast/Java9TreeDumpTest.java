/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.ast;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.checkerframework.checker.nullness.qual.NonNull;
import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.lang.ast.ParseException;
import net.sourceforge.pmd.lang.java.BaseJavaTreeDumpTest;
import net.sourceforge.pmd.lang.java.JavaParsingHelper;
import net.sourceforge.pmd.lang.test.ast.BaseParsingHelper;

class Java9TreeDumpTest extends BaseJavaTreeDumpTest {

    private final JavaParsingHelper java9 = JavaParsingHelper.DEFAULT
        .withDefaultVersion("9")
        .withResourceContext(Java9TreeDumpTest.class, "jdkversiontests/java9");

    @Test
    void testModule() {
        doTest("jdk9_module_info");
    }

    @Test
    void testAnnotatedModule() {
        doTest("jdk9_module_info_with_annot");
    }

    @Test
    void testModuleRequiresModifiers() {
        doTest("jdk9_module_info_requires_modifiers");
    }

    @Test
    void testModuleRequiresRepeatedModifier() {
        assertThrows(ParseException.class, () -> java9.parse("module a { requires static static b; }"));
        assertThrows(ParseException.class, () -> java9.parse("module a { requires transitive transitive b; }"));
    }

    @Override
    public @NonNull BaseParsingHelper<?, ?> getParser() {
        return java9;
    }
}
