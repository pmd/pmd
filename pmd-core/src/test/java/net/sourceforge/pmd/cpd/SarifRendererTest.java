/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.cpd;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import net.sourceforge.pmd.PMDVersion;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.reporting.Report;

class SarifRendererTest {

    private static final FileId FOO = FileId.fromPathLikeString("src/Foo.java");
    private static final FileId BAR = FileId.fromPathLikeString("src/Bar [1].java");

    @Test
    void testNoDuplication() throws IOException {
        CpdTestUtils.CpdReportBuilder builder = new CpdTestUtils.CpdReportBuilder();
        builder.setFileContent(FOO);

        assertEquals(expected("empty.sarif.json"), render(builder.build(true)));
    }

    @Test
    void testDuplications() throws IOException {
        CpdTestUtils.CpdReportBuilder builder = new CpdTestUtils.CpdReportBuilder();

        Mark mark1 = builder.createMark("public", FOO, 48, 6, 5, 20);
        Mark mark2 = builder.createMark("void", BAR, 73, 6, 1, 16);
        Mark mark3 = builder.createMark("void", FOO, 10, 6);
        Match match1 = new Match(75, mark1, mark2);
        match1.addMark(mark3.getToken());
        builder.addMatch(match1);

        Mark mark4 = builder.createMark("stuff", BAR, 20, 3);
        Mark mark5 = builder.createMark("stuff", BAR, 30, 3);
        builder.addMatch(new Match(20, mark4, mark5));

        assertEquals(expected("duplications.sarif.json"), render(builder.build(true)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"src/Single[.java", "src/Single].java"})
    void testFileNameWithSingleBracketIsNotLinked(String fileName) throws IOException {
        CpdTestUtils.CpdReportBuilder builder = new CpdTestUtils.CpdReportBuilder();
        Mark mark1 = builder.createMark("public", FOO, 48, 6);
        Mark mark2 = builder.createMark("public", FileId.fromPathLikeString(fileName), 73, 6);
        builder.addMatch(new Match(75, mark1, mark2));

        assertThat(render(builder.build(true)), containsString("Duplicated at " + fileName + ":73.\""));
    }

    @Test
    void testProcessingError() throws IOException {
        CpdTestUtils.CpdReportBuilder builder = new CpdTestUtils.CpdReportBuilder();
        builder.setFileContent(FOO);
        IllegalStateException exception = new IllegalStateException("broken");
        exception.setStackTrace(new StackTraceElement[0]);
        builder.addProcessingError(new Report.ProcessingError(exception, FOO));

        // the line separator is escaped in the json string
        String eol = System.lineSeparator().replace("\r", "\\r").replace("\n", "\\n");
        String expected = expected("error.sarif.json").replace("###EOL###", eol);
        assertEquals(expected, render(builder.build(true)));
    }

    @Test
    void testOutputCharsetIsUtf8() {
        assertEquals(StandardCharsets.UTF_8, new SarifRenderer().getOutputCharset());
    }

    private static String render(CPDReport report) throws IOException {
        StringWriter writer = new StringWriter();
        new SarifRenderer().render(report, writer);
        return writer.toString();
    }

    private static String expected(String name) throws IOException {
        try (InputStream is = SarifRendererTest.class.getResourceAsStream("sarif/" + name)) {
            return IOUtils.toString(is, StandardCharsets.UTF_8)
                    .replace("\r\n", "\n")
                    .replace("###VERSION###", PMDVersion.VERSION);
        }
    }
}
