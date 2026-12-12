/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.ast;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.lang.ast.ParseException;
import net.sourceforge.pmd.lang.java.BaseJavaTreeDumpTest;
import net.sourceforge.pmd.lang.java.JavaParsingHelper;
import net.sourceforge.pmd.lang.test.ast.BaseParsingHelper;

class Java28PreviewTreeDumpTest extends BaseJavaTreeDumpTest {
    private final JavaParsingHelper java28p =
            JavaParsingHelper.DEFAULT.withDefaultVersion("28-preview")
                    .withResourceContext(Java28PreviewTreeDumpTest.class, "jdkversiontests/java28p/");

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
}
