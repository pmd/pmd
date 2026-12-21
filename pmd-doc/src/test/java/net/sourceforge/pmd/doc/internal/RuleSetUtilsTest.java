/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.doc.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Collections;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import net.sourceforge.pmd.lang.rule.RuleSet;

class RuleSetUtilsTest {

    @ParameterizedTest
    @CsvSource({
        // PMD's own rulesets in the source tree
        "/home/foo/pmd/pmd-java/src/main/resources/META-INF/pmd/category/java/bestpractices.xml, category/java/bestpractices.xml",
        "/home/foo/pmd/pmd-java/src/main/resources/META-INF/pmd/rulesets/java/quickstart.xml, rulesets/java/quickstart.xml",
        // rulesets outside of META-INF/pmd, e.g. in test resources
        "/home/foo/pmd/pmd-java/src/test/resources/rulesets/testing/test-rset-1.xml, rulesets/testing/test-rset-1.xml",
        // logical names, as used when loading the rulesets from the classpath
        "category/java/bestpractices.xml, category/java/bestpractices.xml"
    })
    void ruleSetClasspath(String fileName, String expected) {
        RuleSet ruleSet = RuleSet.create("name", "description", fileName,
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        assertEquals(expected, RuleSetUtils.getRuleSetClasspath(ruleSet));
    }
}
