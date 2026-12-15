/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.cs.cpd;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;

import org.checkerframework.checker.nullness.qual.NonNull;
import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.cpd.CPDConfiguration;
import net.sourceforge.pmd.cpd.CpdAnalysis;
import net.sourceforge.pmd.cpd.CpdLanguageProperties;
import net.sourceforge.pmd.lang.ast.LexException;
import net.sourceforge.pmd.lang.cs.CsLanguageModule;
import net.sourceforge.pmd.lang.test.cpd.CpdTextComparisonTest;
import net.sourceforge.pmd.lang.test.cpd.LanguagePropertyConfig;

class CsCpdLexerTest extends CpdTextComparisonTest {

    CsCpdLexerTest() {
        super("cs", ".cs");
    }

    @Test
    void testSimpleClass() {
        doTest("simpleClass");
    }

    @Test
    void testSimpleClassMethodMultipleLines() {
        doTest("simpleClassMethodMultipleLines");
    }

    @Test
    void testStrings() {
        doTest("strings");
    }

    @Test
    void testOpenString() {
        assertThrows(LexException.class, () -> doTest("unlexable_string"));
    }

    @Test
    void testCommentsIgnored1() {
        doTest("comments");
    }

    @Test
    void testIgnoreBetweenSpecialComments() {
        doTest("specialComments");
    }

    @Test
    void testOperators() {
        doTest("operatorsAndStuff");
    }


    @Test
    void testLineNumberAfterMultilineString() {
        doTest("strings");
    }

    @Test
    void testDoNotIgnoreUsingDirectives() {
        doTest("usingDirectives");
    }

    @Test
    void testIgnoreUsingDirectives() {
        doTest("usingDirectives", "_ignored", ignoreUsings());
    }

    @Test
    void testTabWidth() {
        doTest("tabWidth");
    }

    @Test
    void testLongListsOfNumbersAreNotIgnored() {
        doTest("listOfNumbers");
    }

    @Test
    void testLongListsOfNumbersAreIgnored() {
        doTest("listOfNumbers", "_ignored", skipLiteralSequences());
    }

    @Test
    void testCSharp7And8Additions() {
        doTest("csharp7And8Additions");
    }

    @Test
    void testAttributesAreNotIgnored() {
        doTest("attributes");
    }

    @Test
    void testAttributesAreIgnored() {
        doTest("attributes", "_ignored", skipAttributes());
    }

    @Test
    void testIgnoreOptionsConfigureCSharp() throws IOException {
        CsLanguageModule language = CsLanguageModule.getInstance();

        CPDConfiguration usingsConfig = csharpConfig(language);
        usingsConfig.setIgnoreUsings(true);
        try (CpdAnalysis ignored = CpdAnalysis.create(usingsConfig)) {
            // create() applies the configuration to the language properties
        }
        assertTrue(usingsConfig.getLanguageProperties(language)
                .getProperty(CpdLanguageProperties.CPD_IGNORE_IMPORTS));

        CPDConfiguration importsConfig = csharpConfig(language);
        importsConfig.setIgnoreImports(true);
        try (CpdAnalysis ignored = CpdAnalysis.create(importsConfig)) {
            // --ignore-imports also covers C#
        }
        assertTrue(importsConfig.getLanguageProperties(language)
                .getProperty(CpdLanguageProperties.CPD_IGNORE_IMPORTS));

        CPDConfiguration defaultConfig = csharpConfig(language);
        try (CpdAnalysis ignored = CpdAnalysis.create(defaultConfig)) {
            // imports are kept by default
        }
        assertFalse(defaultConfig.getLanguageProperties(language)
                .getProperty(CpdLanguageProperties.CPD_IGNORE_IMPORTS));
    }

    private static CPDConfiguration csharpConfig(CsLanguageModule language) {
        CPDConfiguration config = new CPDConfiguration();
        config.setOnlyRecognizeLanguage(language);
        config.setMinimumTileSize(10);
        return config;
    }

    private LanguagePropertyConfig ignoreUsings() {
        return properties(true, false, false);
    }

    private LanguagePropertyConfig skipLiteralSequences() {
        return properties(false, true, false);
    }

    private LanguagePropertyConfig skipAttributes() {
        return properties(false, false, true);
    }

    @Override
    public @NonNull LanguagePropertyConfig defaultProperties() {
        return properties(false, false, false);
    }

    private LanguagePropertyConfig properties(boolean ignoreUsings, boolean ignoreLiteralSequences, boolean ignoreAttributes) {
        return properties -> {
            properties.setProperty(CpdLanguageProperties.CPD_IGNORE_IMPORTS, ignoreUsings);
            properties.setProperty(CpdLanguageProperties.CPD_IGNORE_LITERAL_SEQUENCES, ignoreLiteralSequences);
            properties.setProperty(CpdLanguageProperties.CPD_IGNORE_METADATA, ignoreAttributes);
        };
    }
}
