/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.cpd;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import net.sourceforge.pmd.lang.Language;
import net.sourceforge.pmd.lang.LanguageVersion;
import net.sourceforge.pmd.lang.document.FileId;

class MarkdownRendererTest {

    @Test
    void testMultipleDuplicates() throws IOException {
        LanguageVersion java25 = mock();
        Language java = mock();
        when(java25.getLanguage()).thenReturn(java);
        when(java.getId()).thenReturn("java");

        CPDReportRenderer renderer = new MarkdownRenderer();
        CpdTestUtils.CpdReportBuilder builder = new CpdTestUtils.CpdReportBuilder();

        FileId foo = CpdTestUtils.FOO_FILE_ID;
        FileId bar = CpdTestUtils.BAR_FILE_ID;

        builder.setFileContent(foo, java25).setFileContent(bar, java25);

        int lineCount1 = 6;
        Mark mark1 = builder.createMark("public", foo, 48, lineCount1);
        Mark mark2 = builder.createMark("void", foo, 73, lineCount1);
        builder.addMatch(new Match(75, mark1, mark2));

        int lineCount2 = 5;
        Mark mark3 = builder.createMark("void", bar, 49, lineCount2);
        Mark mark4 = builder.createMark("stuff", bar, 74, lineCount2);
        builder.addMatch(new Match(50, mark3, mark4));

        StringWriter sw = new StringWriter();
        renderer.render(builder.build(), sw);
        String report = sw.toString();
        String fooPath = foo.getAbsolutePath().replace("\\", "\\\\");
        String barPath = bar.getAbsolutePath().replace("\\", "\\\\");
        String expectedReport = "Found a 6 line (75 tokens) duplication in the following files:\n"
                + "* Starting at line 48 of " + fooPath + "\n"
                + "* Starting at line 73 of " + fooPath + "\n"
                + "\n"
                + "```java\n"
                + "47_47_47_47_47_47_47_47_47_47_\n"
                + "48_48_48_48_48_48_48_48_48_48_\n"
                + "49_49_49_49_49_49_49_49_49_49_\n"
                + "50_50_50_50_50_50_50_50_50_50_\n"
                + "51_51_51_51_51_51_51_51_51_51_\n"
                + "52_52_52_52_52_52_52_52_52_52_\n"
                + "```\n"
                + "\n"
                + "---\n"
                + "\n"
                + "Found a 5 line (50 tokens) duplication in the following files:\n"
                + "* Starting at line 49 of " + barPath + "\n"
                + "* Starting at line 74 of " + barPath + "\n"
                + "\n"
                + "```java\n"
                + "48_48_48_48_48_48_48_48_48_48_\n"
                + "49_49_49_49_49_49_49_49_49_49_\n"
                + "50_50_50_50_50_50_50_50_50_50_\n"
                + "51_51_51_51_51_51_51_51_51_51_\n"
                + "52_52_52_52_52_52_52_52_52_52_\n"
                + "```\n";

        assertEquals(expectedReport, report);
    }

    /**
     * File names are attacker-controlled (GHSA-g9qq-q6c7-6pfr). They must not be able to inject
     * raw HTML, Markdown links/images, code fences or new block-level content into the report.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
        "html tag        | <img src=x onerror=alert(1)>.java | \\<img src=x onerror=alert\\(1\\)\\>.java",
        "markdown link   | [x](javascript:alert(1)).java     | \\[x\\]\\(javascript:alert\\(1\\)\\).java",
        "emphasis        | *a*_b_~~c~~.java                  | \\*a\\*\\_b\\_\\~\\~c\\~\\~.java"
    })
    @DisabledOnOs(OS.WINDOWS) // invalid characters in filenames: *, <, :
    void escapeMarkdownInFilenamesUnix(String description, String maliciousName, String expectedEscapedName) throws IOException {
        String absoluteMaliciousName = Paths.get("/path/to/src/" + maliciousName).toAbsolutePath().toString();
        List<String> listItems = renderListItems(absoluteMaliciousName);

        String path = Paths.get("/path/to/src/" + expectedEscapedName).toAbsolutePath().toString();
        assertThat(listItems, hasItem("* Starting at line 48 of " + path));
    }

    /**
     * File names are attacker-controlled (GHSA-g9qq-q6c7-6pfr). They must not be able to inject
     * raw HTML, Markdown links/images, code fences or new block-level content into the report.
     * 
     * These are the file names, that are valid both on Unix and Windows.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
        "markdown image  | ![t](x.png).java                  | \\!\\[t\\]\\(x.png\\).java",
        "code fence      | ```evil.java                      | \\`\\`\\`evil.java",
        "html entity     | baz&lt;1.java                     | baz\\&lt;1.java",
        "plain name      | bar.java                          | bar.java"
    })
    void escapeMarkdownInFilenames(String description, String maliciousName, String expectedEscapedName) throws IOException {
        String prefix = "/path/to/src";
        String prefixPath = Paths.get(prefix).toAbsolutePath().toString() + File.separator;
        String absoluteMaliciousName = prefixPath + maliciousName;
        List<String> listItems = renderListItems(absoluteMaliciousName);

        String expectedAbsoluteName = prefixPath.replace("\\", "\\\\") + expectedEscapedName;
        assertThat(listItems, hasItem("* Starting at line 48 of " + expectedAbsoluteName));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS) // on Windows \n is an invalid character in a file name
    void newlinesInFilenamesCannotStartNewBlocks() throws IOException {
        String maliciousName = "a\n# Owned\r\n<script>alert(1)</script>\r.java";

        List<String> listItems = renderListItems("/path/to/src/" + maliciousName);

        assertThat(listItems, hasItem("* Starting at line 48 of /path/to/src/a \\# Owned \\<script\\>alert\\(1\\)\\</script\\> .java"));
    }

    /**
     * Renders a report with one duplication between the given file and a benign one,
     * and returns all lines between the "Found a ..." header and the code fence.
     * Asserts that exactly one list item per mark was produced, i.e. that the file
     * name did not break out of its list item.
     */
    private List<String> renderListItems(String fileName) throws IOException {
        CpdTestUtils.CpdReportBuilder builder = new CpdTestUtils.CpdReportBuilder();
        FileId malicious = FileId.fromPathLikeString(fileName);
        FileId benign = FileId.fromPathLikeString(Paths.get(fileName).getParent().resolve("zzz.java").toString());
        Mark mark1 = builder.createMark("public", malicious, 48, 10);
        Mark mark2 = builder.createMark("stuff", benign, 73, 10);
        builder.addMatch(new Match(75, mark1, mark2));

        StringWriter sw = new StringWriter();
        new MarkdownRenderer().render(builder.build(), sw);

        List<String> lines = Arrays.asList(sw.toString().split("\n", -1));
        assertTrue(lines.get(0).startsWith("Found a "), "first line must be the header");
        List<String> listItems = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) {
            if (line.isEmpty() || line.startsWith("```")) {
                break;
            }
            listItems.add(line);
        }

        assertEquals(2, listItems.size(), "expected one list item per mark, got: " + listItems);
        listItems.forEach(item -> assertThat(item, startsWith("* Starting at line ")));
        return listItems;
    }
}
