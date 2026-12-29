/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.renderers.internal.sarif;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;

import net.sourceforge.pmd.PMDVersion;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.document.FileLocation;
import net.sourceforge.pmd.lang.rule.RulePriority;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.ArtifactLocation;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.AssociatedRule;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Component;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Exception;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Invocation;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Location;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Message;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.MultiformatMessage;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.PhysicalLocation;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.PropertyBag;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Region;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.ReportingConfiguration;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.ReportingDescriptor;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Result;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Run;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.Tool;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.ToolConfigurationNotification;
import net.sourceforge.pmd.renderers.internal.sarif.SarifLog.ToolExecutionNotification;
import net.sourceforge.pmd.reporting.Report;
import net.sourceforge.pmd.reporting.RuleViolation;
import net.sourceforge.pmd.util.AssertionUtil;

/**
 * Builds a {@link SarifLog} with a single run. Shared between the PMD and the CPD SARIF renderers.
 */
public class SarifLogBuilder {
    private final Function<FileId, String> fileUriRenderer;
    private final Component driver;
    private final List<ReportingDescriptor> rules = new ArrayList<>();
    private final List<Result> results = new ArrayList<>();
    private final List<ToolConfigurationNotification> toolConfigurationNotifications = new ArrayList<>();
    private final List<ToolExecutionNotification> toolExecutionNotifications = new ArrayList<>();

    /**
     * Creates a builder for a log produced by PMD.
     */
    public SarifLogBuilder(Function<FileId, String> fileUriRenderer) {
        this(fileUriRenderer, getPmdDriverComponent());
    }

    /**
     * Creates a builder for a log produced by the given tool.
     *
     * @param fileUriRenderer determines the URI of a file
     * @param driver          describes the tool. The rules are added by this builder, see {@link #addRule(ReportingDescriptor)}.
     */
    public SarifLogBuilder(Function<FileId, String> fileUriRenderer, Component driver) {
        this.fileUriRenderer = fileUriRenderer;
        this.driver = driver;
    }

    public SarifLogBuilder add(RuleViolation violation) {
        final ReportingDescriptor ruleDescriptor = getReportingDescriptor(violation);
        int ruleIndex = addRule(ruleDescriptor);

        final Location location = createLocation(violation.getLocation());
        return addResult(resultFrom(ruleDescriptor, ruleIndex, location, violation.getRule().getPriority()));
    }

    /**
     * Adds the rule, if it has not been added yet.
     *
     * @return the index of the rule, to be used for {@link Result#getRuleIndex()}
     */
    public int addRule(ReportingDescriptor rule) {
        int ruleIndex = rules.indexOf(rule);
        if (ruleIndex == -1) {
            rules.add(rule);
            ruleIndex = rules.size() - 1;
        }
        return ruleIndex;
    }

    public SarifLogBuilder addResult(Result result) {
        results.add(result);
        return this;
    }

    public SarifLogBuilder addRunTimeError(Report.ProcessingError error) {
        Location location = createLocation(error.getFileId(), null);

        Message message = Message.builder()
                .text(error.getMsg())
                .build();

        Exception exception = Exception.builder()
                .message(error.getDetail())
                .build();

        ToolExecutionNotification toolExecutionNotification = ToolExecutionNotification.builder()
                .locations(Collections.singletonList(location))
                .message(message)
                .exception(exception)
                .build();

        toolExecutionNotifications.add(toolExecutionNotification);

        return this;
    }

    public SarifLogBuilder addConfigurationError(Report.ConfigurationError error) {
        AssociatedRule associatedRule = AssociatedRule.builder()
                .id(error.rule().getName())
                .build();

        Message message = Message.builder().text(error.issue()).build();

        ToolConfigurationNotification toolConfigurationNotification = ToolConfigurationNotification.builder()
                .associatedRule(associatedRule)
                .message(message)
                .build();

        toolConfigurationNotifications.add(toolConfigurationNotification);

        return this;
    }

    public SarifLog build() {
        final Component driverWithRules = driver.toBuilder().rules(rules).build();
        final Tool tool = Tool.builder().driver(driverWithRules).build();
        final Invocation invocation = Invocation.builder()
                .toolExecutionNotifications(toolExecutionNotifications)
                .toolConfigurationNotifications(toolConfigurationNotifications)
                .executionSuccessful(isExecutionSuccessful())
                .build();
        final Run run = Run.builder()
                .tool(tool)
                .results(results)
                .invocations(Collections.singletonList(invocation))
                .build();

        List<Run> runs = Collections.singletonList(run);

        return SarifLog.builder().runs(runs).build();
    }

    private boolean isExecutionSuccessful() {
        return toolExecutionNotifications.isEmpty() && toolConfigurationNotifications.isEmpty();
    }

    private Result resultFrom(ReportingDescriptor rule, Integer ruleIndex, Location location, RulePriority rulePriority) {
        final Result result = Result.builder()
                .ruleId(rule.getId())
                .ruleIndex(ruleIndex)
                .level(pmdPriorityToSarifSeverityLevel(rulePriority))
                .build();

        final Message message = Message.builder()
                .text(rule.getShortDescription().getText())
                .build();

        result.setMessage(message);
        result.setLocations(Collections.singletonList(location));

        return result;
    }

    public Location createLocation(FileLocation location) {
        Region region = Region.builder()
            .startLine(location.getStartLine())
            .endLine(location.getEndLine())
            .startColumn(location.getStartColumn())
            .endColumn(location.getEndColumn())
            .build();

        return createLocation(location.getFileId(), region);
    }

    private Location createLocation(FileId fileId, Region region) {
        ArtifactLocation artifactLocation = ArtifactLocation.builder()
                .uri(fileUriRenderer.apply(fileId))
                .build();

        PhysicalLocation physicalLocation = PhysicalLocation.builder()
                .artifactLocation(artifactLocation)
                .region(region)
                .build();

        return Location.builder()
            .physicalLocation(physicalLocation)
            .build();
    }

    private ReportingDescriptor getReportingDescriptor(RuleViolation rv) {
        return ReportingDescriptor.builder()
            .id(rv.getRule().getName())
            .shortDescription(new MultiformatMessage(rv.getDescription()))
            .fullDescription(new MultiformatMessage(rv.getRule().getDescription()))
            .helpUri(rv.getRule().getExternalInfoUrl())
            .help(new MultiformatMessage(rv.getRule().getDescription()))
            .properties(getRuleProperties(rv))
            .defaultConfiguration(getDefaultConfigForRuleViolation(rv))
            .build();
    }

    private ReportingConfiguration getDefaultConfigForRuleViolation(RuleViolation rv) {
        return ReportingConfiguration.builder()
                // get pmd level from rv and translate it to sarif level (for the config)
                .level(pmdPriorityToSarifSeverityLevel(rv.getRule().getPriority()))
                .build();
    }

    private PropertyBag getRuleProperties(RuleViolation rv) {
        return PropertyBag.builder()
                .ruleset(rv.getRule().getRuleSetName())
                .priority(rv.getRule().getPriority().getPriority())
                .tags(new HashSet<>(Arrays.asList(rv.getRule().getRuleSetName())))
                .build();
    }

    private static Component getPmdDriverComponent() {
        return Component.builder()
                .name("PMD")
                .version(PMDVersion.VERSION)
                .informationUri("https://docs.pmd-code.org/latest/")
                .build();
    }


    /**
     * Converts PMD's rule priority into the corresponding Sarif severity level.
     * @param rulePriority of a rule violation.
     * @return sarif's severity level.
     * @see net.sourceforge.pmd.lang.rule.RulePriority
     */
    private String pmdPriorityToSarifSeverityLevel(RulePriority rulePriority) {
        switch (rulePriority) {
        case HIGH:
        case MEDIUM_HIGH:
            return "error";
        case MEDIUM:
            return "warning";
        case MEDIUM_LOW:
        case LOW:
            return "note";
        }
        // should not occur, above switch is exhaustive
        throw AssertionUtil.shouldNotReachHere("invalid rule priority " + rulePriority);
    }
}
