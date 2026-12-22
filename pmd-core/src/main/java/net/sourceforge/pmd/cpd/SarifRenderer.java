/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.cpd;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

import net.sourceforge.pmd.PMDVersion;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.document.FileLocation;
import net.sourceforge.pmd.renderers.internal.sarif.SarifFileUris;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.ArtifactLocation;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Component;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Exception;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Invocation;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Location;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Message;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.MultiformatMessage;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.PhysicalLocation;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Region;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.ReportingConfiguration;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.ReportingDescriptor;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Result;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Run;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Tool;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.ToolExecutionNotification;
import net.sourceforge.pmd.reporting.Report;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/**
 * Renders the CPD report in the Static Analysis Results Interchange Format (SARIF).
 *
 * <p>Each duplication is reported as one result. The first occurrence of the duplicated
 * code is the location of the result, all other occurrences are reported as related locations
 * and are referenced from the message.
 *
 * @since 7.31.0
 */
public class SarifRenderer implements CPDReportRenderer {

    static final String RULE_ID = "DuplicatedCode";
    private static final String LEVEL = "warning";

    private final Gson gson = new GsonBuilder()
            .disableHtmlEscaping()
            .setPrettyPrinting()
            .create();

    /**
     * SARIF files are always encoded in UTF-8, regardless of the platform default charset.
     */
    @Override
    public Charset getOutputCharset() {
        return StandardCharsets.UTF_8;
    }

    @Override
    public void render(CPDReport report, Writer writer) throws IOException {
        List<Result> results = new ArrayList<>();
        for (Match match : report.getMatches()) {
            results.add(toResult(report, match));
        }

        List<ToolExecutionNotification> notifications = new ArrayList<>();
        for (Report.ProcessingError error : report.getProcessingErrors()) {
            notifications.add(toNotification(report, error));
        }

        Invocation invocation = Invocation.builder()
                .toolExecutionNotifications(notifications)
                .toolConfigurationNotifications(Collections.emptyList())
                .executionSuccessful(notifications.isEmpty())
                .build();

        Run run = Run.builder()
                .tool(Tool.builder().driver(getDriverComponent()).build())
                .results(results)
                .invocations(Collections.singletonList(invocation))
                .build();

        SarifLog log = SarifLog.builder().runs(Collections.singletonList(run)).build();
        writer.write(gson.toJson(log));
        writer.write('\n');
        writer.flush();
    }

    private Result toResult(CPDReport report, Match match) {
        Iterator<Mark> marks = match.iterator();
        Location location = toLocation(report, marks.next(), null);

        StringBuilder text = new StringBuilder();
        text.append("Found a ").append(match.getLineCount()).append(" line (")
            .append(match.getTokenCount()).append(" tokens) duplication.");

        List<Location> relatedLocations = new ArrayList<>();
        int id = 1;
        while (marks.hasNext()) {
            Mark mark = marks.next();
            relatedLocations.add(toLocation(report, mark, id));
            text.append(relatedLocations.size() == 1 ? " Duplicated at " : ", ");
            FileLocation loc = mark.getLocation();
            appendLocationReference(text, report.getDisplayName(loc.getFileId()) + ":" + loc.getStartLine(), id);
            id++;
        }
        if (!relatedLocations.isEmpty()) {
            text.append('.');
        }

        return Result.builder()
                .ruleId(RULE_ID)
                .ruleIndex(0)
                .level(LEVEL)
                .message(Message.builder().text(text.toString()).build())
                .locations(Collections.singletonList(location))
                .relatedLocations(relatedLocations.isEmpty() ? null : relatedLocations)
                .build();
    }

    /**
     * Appends a reference to a related location to the message. Usually this is a SARIF embedded link,
     * see §3.11.6 of the specification: {@code [text](id of related location)}.
     *
     * <p>The specification requires literal square brackets in the link text to be escaped with
     * a backslash, but viewers like the SARIF web component of Microsoft don't recognize such
     * links and display the raw text including the backslashes. Therefore, if the text contains
     * square brackets (e.g. {@code pages/[id].tsx}), it is written as plain text. The location is
     * still available in the related locations of the result.
     */
    private static void appendLocationReference(StringBuilder message, String text, int id) {
        if (text.indexOf('[') >= 0 || text.indexOf(']') >= 0) {
            message.append(text);
        } else {
            message.append('[').append(text).append("](").append(id).append(')');
        }
    }

    private Location toLocation(CPDReport report, Mark mark, Integer id) {
        FileLocation loc = mark.getLocation();
        Region region = Region.builder()
                .startLine(loc.getStartLine())
                .startColumn(loc.getStartColumn())
                .endLine(loc.getEndLine())
                .endColumn(loc.getEndColumn())
                .build();

        PhysicalLocation physicalLocation = PhysicalLocation.builder()
                .artifactLocation(toArtifactLocation(report, loc.getFileId()))
                .region(region)
                .build();

        return Location.builder()
                .id(id)
                .physicalLocation(physicalLocation)
                .build();
    }

    private ArtifactLocation toArtifactLocation(CPDReport report, FileId fileId) {
        return ArtifactLocation.builder()
                .uri(SarifFileUris.determineFileUri(fileId, report.getDisplayName(fileId)))
                .build();
    }

    private ToolExecutionNotification toNotification(CPDReport report, Report.ProcessingError error) {
        Location location = Location.builder()
                .physicalLocation(PhysicalLocation.builder()
                        .artifactLocation(toArtifactLocation(report, error.getFileId()))
                        .build())
                .build();

        return ToolExecutionNotification.builder()
                .locations(Collections.singletonList(location))
                .message(Message.builder().text(error.getMsg()).build())
                .exception(Exception.builder().message(error.getDetail()).build())
                .build();
    }

    private Component getDriverComponent() {
        String description = "Duplicated code detected by the Copy/Paste Detector (CPD).";
        ReportingDescriptor rule = ReportingDescriptor.builder()
                .id(RULE_ID)
                .name(RULE_ID)
                .shortDescription(new MultiformatMessage("Duplicated code"))
                .fullDescription(new MultiformatMessage(description))
                .help(new MultiformatMessage(description))
                .helpUri("https://docs.pmd-code.org/latest/pmd_userdocs_cpd.html")
                .defaultConfiguration(ReportingConfiguration.builder().level(LEVEL).build())
                .build();

        return Component.builder()
                .name("CPD")
                .version(PMDVersion.VERSION)
                .informationUri("https://docs.pmd-code.org/latest/pmd_userdocs_cpd.html")
                .rules(Collections.singletonList(rule))
                .build();
    }
}
