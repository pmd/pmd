/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.python.cpd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.checkerframework.checker.nullness.qual.NonNull;
import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.cpd.CPDConfiguration;
import net.sourceforge.pmd.cpd.CpdAnalysis;
import net.sourceforge.pmd.cpd.CpdLanguageProperties;
import net.sourceforge.pmd.cpd.TokenEntry;
import net.sourceforge.pmd.cpd.Tokens;
import net.sourceforge.pmd.lang.python.PythonLanguageModule;
import net.sourceforge.pmd.lang.test.cpd.CpdTextComparisonTest;
import net.sourceforge.pmd.lang.test.cpd.LanguagePropertyConfig;

class PythonCpdLexerTest extends CpdTextComparisonTest {

    PythonCpdLexerTest() {
        super("python", ".py");
    }

    @Test
    void sampleTest() {
        doTest("sample_python");
    }

    @Test
    void specialComments() {
        doTest("special_comments");
    }

    @Test
    void testBackticks() {
        doTest("backticks");
    }

    @Test
    void testUnicode() {
        doTest("sample_unicode");
    }

    @Test
    void testTabWidth() {
        doTest("tabWidth");
    }

    @Test
    void testVarWithDollar() {
        doTest("var_with_dollar");
    }

    @Test
    void testImportsAreKeptByDefault() {
        assertEquals(
                Arrays.asList("import", "os", "from", "pkg", "import", "thing", "x", "=", "1"),
                tokenImages("import os\nfrom pkg import thing\nx = 1\n", defaultProperties()));
    }

    @Test
    void testImportsAreIgnored() {
        String source = "import os\n"
                + "import sys, json\n"
                + "from pkg.sub import (\n"
                + "    one,\n"
                + "    two,\n"
                + "); z = 2\n"
                + "from pkg import thing as t\n"
                + "from pkg import a, \\\n"
                + "    b\n"
                + "def f():\n"
                + "    import os\n"
                + "    return 1\n"
                + "import os; x = 1\n";

        assertEquals(
                Arrays.asList("z", "=", "2", "def", "f", "(", ")", ":", "return", "1", "x", "=", "1"),
                tokenImages(source, ignoreImports()));
    }

    @Test
    void testFromInRaiseAndYieldIsNotAnImport() {
        String source = "def gen():\n"
                + "    yield from items\n"
                + "\n"
                + "def boom():\n"
                + "    raise ValueError() from None\n";

        List<String> images = tokenImages(source, ignoreImports());

        assertEquals(2, Collections.frequency(images, "from"));
        assertEquals(1, Collections.frequency(images, "yield"));
        assertEquals(1, Collections.frequency(images, "raise"));
    }

    @Test
    void testIgnoreImportsOptionConfiguresPythonOnly() throws IOException {
        PythonLanguageModule language = PythonLanguageModule.getInstance();

        CPDConfiguration importsConfig = pythonConfig(language);
        importsConfig.setIgnoreImports(true);
        try (CpdAnalysis ignored = CpdAnalysis.create(importsConfig)) {
            // create() applies the configuration to the language properties
        }
        assertTrue(importsConfig.getLanguageProperties(language)
                .getProperty(CpdLanguageProperties.CPD_IGNORE_IMPORTS));

        CPDConfiguration usingsConfig = pythonConfig(language);
        usingsConfig.setIgnoreUsings(true);
        try (CpdAnalysis ignored = CpdAnalysis.create(usingsConfig)) {
            // --ignore-usings remains C#-only and must not change Python
        }
        assertFalse(usingsConfig.getLanguageProperties(language)
                .getProperty(CpdLanguageProperties.CPD_IGNORE_IMPORTS));
    }

    private static CPDConfiguration pythonConfig(PythonLanguageModule language) {
        CPDConfiguration config = new CPDConfiguration();
        config.setOnlyRecognizeLanguage(language);
        config.setMinimumTileSize(10);
        return config;
    }

    private List<String> tokenImages(String source, LanguagePropertyConfig config) {
        Tokens tokens = tokenize(newCpdLexer(config), sourceCodeOf(source));
        List<String> images = new ArrayList<>();
        for (TokenEntry entry : tokens.getTokens()) {
            if (!entry.isEof()) {
                images.add(entry.getImage(tokens));
            }
        }
        return images;
    }

    private LanguagePropertyConfig ignoreImports() {
        return properties(true);
    }

    @Override
    public @NonNull LanguagePropertyConfig defaultProperties() {
        return properties(false);
    }

    private LanguagePropertyConfig properties(boolean ignoreImports) {
        return props -> props.setProperty(CpdLanguageProperties.CPD_IGNORE_IMPORTS, ignoreImports);
    }

}
