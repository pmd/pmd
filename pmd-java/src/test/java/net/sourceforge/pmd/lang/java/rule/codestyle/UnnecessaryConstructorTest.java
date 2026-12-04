/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.codestyle;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Collections;

import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.lang.rule.Rule;
import net.sourceforge.pmd.lang.rule.RuleSetLoader;
import net.sourceforge.pmd.test.PmdRuleTst;

class UnnecessaryConstructorTest extends PmdRuleTst {

    @Test
    void loadsRulesetWithDeprecatedIgnoredAnnotations() {
        String ruleset = String.join("\n",
            "<ruleset name='Custom' xmlns='http://pmd.sourceforge.net/ruleset/2.0.0'>",
            "    <description>Custom ruleset</description>",
            "    <rule ref='category/java/codestyle.xml/UnnecessaryConstructor'>",
            "        <properties>",
            "            <property name='ignoredAnnotations' value='java.lang.Deprecated'/>",
            "        </properties>",
            "    </rule>",
            "</ruleset>");
        Rule rule = new RuleSetLoader().loadFromString("custom.xml", ruleset).getRuleByName("UnnecessaryConstructor");

        assertEquals(Collections.singletonList("java.lang.Deprecated"),
                     rule.getProperty(rule.getPropertyDescriptor("ignoredAnnotations")));
    }
}
