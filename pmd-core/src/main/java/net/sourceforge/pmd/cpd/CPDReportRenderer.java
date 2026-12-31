/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.cpd;

import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.Charset;

import net.sourceforge.pmd.annotation.Experimental;

/**
 * Render a {@link CPDReport} to a file.
 *
 * @see CSVRenderer
 * @see XMLRenderer
 * @see SimpleRenderer
 * @see VSRenderer
 * @see MarkdownRenderer
 * @see SarifRenderer
 */
public interface CPDReportRenderer {

    /**
     * Configures whether the renderer should include a report timestamp.
     * Renderers without a timestamp may ignore this setting.
     */
    default void setShowTimestamp(boolean showTimestamp) {
        // Most report formats do not include a timestamp.
    }

    /**
     * Write out the contents of the report to the given writer.
     *
     * @param report The report to write
     * @param writer A writer for the report file
     *
     * @throws IOException If the writer throws
     */
    void render(CPDReport report, Writer writer) throws IOException;

    /**
     * The charset in which the report must be written. Whoever creates the writer
     * for {@link #render(CPDReport, Writer)} should use this charset. By default, this is
     * the platform default charset. Renderers for formats that mandate a specific charset
     * should override this method.
     *
     * @since 7.31.0
     * @experimental See <a href="https://github.com/pmd/pmd/pull/7450">[core] Add SARIF renderer for CPD #7450</a>.
     */
    @Experimental
    default Charset getOutputCharset() {
        return Charset.defaultCharset();
    }

    /**
     * Call the other render method on a StringWriter. IO exceptions
     * are rethrown as runtime exceptions.
     */
    default String renderToString(CPDReport report) {
        StringWriter sw = new StringWriter();
        try {
            this.render(report, sw);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return sw.toString();
    }
}
