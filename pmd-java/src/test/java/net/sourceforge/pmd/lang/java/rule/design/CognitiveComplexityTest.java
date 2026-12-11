/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.design;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import net.sourceforge.pmd.test.PmdRuleTst;

class CognitiveComplexityTest extends PmdRuleTst {
    @ParameterizedTest
    @ValueSource(ints = {-1, Integer.MIN_VALUE})
    void rejectsNegativeReportLevels(int reportLevel) {
        CognitiveComplexityRule rule = new CognitiveComplexityRule();
        assertThrows(IllegalArgumentException.class,
                     () -> rule.getPropertyDescriptor("reportLevel").serializer().fromString(Integer.toString(reportLevel)));
    }
}
