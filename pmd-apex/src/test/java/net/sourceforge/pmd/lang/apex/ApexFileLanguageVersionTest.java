/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.apex;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import net.sourceforge.pmd.PMDConfiguration;
import net.sourceforge.pmd.PmdAnalysis;
import net.sourceforge.pmd.lang.apex.ast.ASTApexFile;
import net.sourceforge.pmd.lang.apex.rule.AbstractApexRule;
import net.sourceforge.pmd.lang.rule.RuleSet;
import net.sourceforge.pmd.reporting.GlobalAnalysisListener;
import net.sourceforge.pmd.reporting.Report;
import net.sourceforge.pmd.reporting.RuleContext;

class ApexFileLanguageVersionTest {
    @TempDir
    Path sources;

    @Test
    void selectsRulesByCompanionVersionInOneRun() throws IOException {
        writeClass("Older", "65.0");
        writeClass("Newer", "66.0");
        writeClass("NoMetadata", null);

        ApexLanguageModule apex = ApexLanguageModule.getInstance();
        VersionRule oldRule = new VersionRule();
        oldRule.setName("OldRule");
        oldRule.setMaximumLanguageVersion(apex.getVersion("65"));
        VersionRule newRule = new VersionRule();
        newRule.setName("NewRule");
        newRule.setMinimumLanguageVersion(apex.getVersion("66"));

        assertEquals(Arrays.asList("Newer.cls NewRule 66/66.0", "NoMetadata.cls OldRule 64/unknown",
                                   "Older.cls OldRule 65/65.0"), analyze("64", oldRule, newRule));
    }

    @Test
    void checksMaximumOnlyRuleEvenWhenDefaultVersionIsTooNew() throws IOException {
        writeClass("Example", "65.0");
        VersionRule rule = new VersionRule();
        rule.setName("OldRule");
        rule.setMaximumLanguageVersion(ApexLanguageModule.getInstance().getVersion("65"));
        assertEquals(Arrays.asList("Example.cls OldRule 65/65.0"), analyze("67", rule));

        // Leave the source and cache in place, changing only the companion metadata.
        writeVersion("Example", "66.0");
        assertEquals(0, analyze("67", rule).size());
    }

    private List<String> analyze(String defaultVersion, VersionRule... rules) throws IOException {
        PMDConfiguration config = new PMDConfiguration();
        config.setDefaultLanguageVersion(ApexLanguageModule.getInstance().getVersion(defaultVersion));
        config.setAnalysisCacheLocation(sources.resolve("pmd.cache").toString());
        config.setThreads(0);
        try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
            for (VersionRule rule : rules) {
                pmd.addRuleSet(RuleSet.forSingleRule(rule));
            }
            pmd.files().addDirectory(sources);
            pmd.addListener(GlobalAnalysisListener.exceptionThrower());
            Report report = pmd.performAnalysisAndCollectReport();
            return report.getViolations().stream()
                .map(v -> v.getFileId().getFileName() + " " + v.getRule().getName() + " " + v.getDescription())
                .sorted().collect(Collectors.toList());
        }
    }

    private void writeClass(String name, String apiVersion) throws IOException {
        Files.write(sources.resolve(name + ".cls"), ("public class " + name + " {}").getBytes(StandardCharsets.UTF_8));
        if (apiVersion != null) {
            writeVersion(name, apiVersion);
        }
    }

    private void writeVersion(String name, String apiVersion) throws IOException {
        String xml = "<ApexClass><apiVersion>" + apiVersion + "</apiVersion></ApexClass>";
        Files.write(sources.resolve(name + ".cls-meta.xml"), xml.getBytes(StandardCharsets.UTF_8));
    }

    private static final class VersionRule extends AbstractApexRule {
        VersionRule() {
            setLanguage(ApexLanguageModule.getInstance());
            setMessage("Version");
        }

        @Override
        public Object visit(ASTApexFile node, Object data) {
            String version = node.getAstInfo().getTextDocument().getLanguageVersion().getVersion();
            String metadata = node.getApiVersion().map(Object::toString).orElse("unknown");
            ((RuleContext) data).addViolationWithMessage(node, version + "/" + metadata);
            return null;
        }
    }
}
