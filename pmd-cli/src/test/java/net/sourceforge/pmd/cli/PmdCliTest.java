/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.cli;

import static net.sourceforge.pmd.cli.internal.CliExitCode.ERROR;
import static net.sourceforge.pmd.cli.internal.CliExitCode.OK;
import static net.sourceforge.pmd.cli.internal.CliExitCode.RECOVERED_ERRORS_OR_VIOLATIONS;
import static net.sourceforge.pmd.cli.internal.CliExitCode.USAGE_ERROR;
import static net.sourceforge.pmd.cli.internal.CliExitCode.VIOLATIONS_FOUND;
import static net.sourceforge.pmd.util.CollectionUtil.listOf;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static uk.org.webcompere.systemstubs.SystemStubs.restoreSystemProperties;

import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.SystemUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import net.sourceforge.pmd.internal.Slf4jSimpleConfiguration;
import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.dummy.MockRule;
import net.sourceforge.pmd.reporting.RuleContext;

class PmdCliTest extends BaseCliTest {

    private static final String DUMMY_RULESET_WITH_VIOLATIONS = "net/sourceforge/pmd/cli/FakeRuleset2.xml";
    static final String RULESET_WITH_VIOLATION = "net/sourceforge/pmd/cli/RuleSetWithViolations.xml";
    private static final String RULESET_NO_VIOLATIONS = "net/sourceforge/pmd/cli/FakeRuleset.xml";
    private static final String NOT_A_RULESET = "ThisRuleSetDoesNotExist.xml";
    private static final String STRING_TO_REPLACE = "__should_be_replaced__";

    @TempDir
    private Path tempDir;
    private Path srcDir;

    @AfterEach
    void resetLogging() {
        // reset logging in case "--debug" changed the logging properties
        // See also Slf4jSimpleConfigurationForAnt
        Slf4jSimpleConfiguration.reconfigureDefaultLogLevel(null);
    }

    @BeforeEach
    void setup() throws IOException {
        // create a few files
        srcDir = Files.createDirectories(tempRoot().resolve("src"));
        writeString(srcDir.resolve("someSource.dummy"), "dummy text");
    }


    @Test
    void testPreExistingReportFile() throws Exception {
        Path reportFile = tempRoot().resolve("out/reportFile.txt");
        // now we create the file
        Files.createDirectories(reportFile.getParent());
        writeString(reportFile, STRING_TO_REPLACE);

        assertTrue(Files.exists(reportFile), "Report file should exist");

        runCliSuccessfully("-d", srcDir.toString(), "-R", RULESET_NO_VIOLATIONS, "-r", reportFile.toString());

        assertNotEquals(readString(reportFile), STRING_TO_REPLACE);
    }

    @Test
    void testPreExistingReportFileLongOption() throws Exception {
        Path reportFile = tempRoot().resolve("out/reportFile.txt");
        // now we create the file
        Files.createDirectories(reportFile.getParent());
        writeString(reportFile, STRING_TO_REPLACE);

        assertTrue(Files.exists(reportFile), "Report file should exist");

        runCliSuccessfully("--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS, "--report-file", reportFile.toString());

        assertNotEquals(readString(reportFile), STRING_TO_REPLACE, "Report file should have been overwritten");
    }

    @Test
    void testNonExistentReportFile() throws Exception {
        Path reportFile = tempRoot().resolve("out/reportFile.txt");

        assertFalse(Files.exists(reportFile), "Report file should not exist");

        try {
            runCliSuccessfully("-d", srcDir.toString(), "-R", RULESET_NO_VIOLATIONS, "-r", reportFile.toString());
            assertTrue(Files.exists(reportFile), "Report file should have been created");
        } finally {
            Files.deleteIfExists(reportFile);
        }
    }

    @Test
    void testNonExistentReportFileLongOption() throws Exception {
        Path reportFile = tempRoot().resolve("out/reportFile.txt");

        assertFalse(Files.exists(reportFile), "Report file should not exist");

        runCliSuccessfully("--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS, "--report-file", reportFile.toString());

        assertTrue(Files.exists(reportFile), "Report file should have been created");
    }

    @Test
    void reportsSummaryWithReportFileAndNoViolations() throws Exception {
        Path reportFile = tempRoot().resolve("out/reportFile.txt");

        runCliSuccessfully("--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS, "--report-file", reportFile.toString())
                .verify(result -> {
                    result.checkStdErr(containsString("Found no violations."));
                    result.checkStdOut(emptyString());
                });
    }

    @Test
    void benchmarkReportIsPrintedToStdErr() throws Exception {
        runCliSuccessfully("--benchmark", "--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS)
                .verify(result -> {
                    result.checkStdErr(containsString("Collect Files"));
                    result.checkStdErr(containsString("Load Rules"));
                    result.checkStdErr(containsString("File Processing"));
                    result.checkStdErr(containsString("Wall Clock Time"));
                    result.checkStdOut(emptyString());
                });
    }

    @Test
    void noBenchmarkReportByDefault() throws Exception {
        runCliSuccessfully("--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS)
                .verify(result -> result.checkStdErr(not(containsString("Wall Clock Time"))));
    }

    @Test
    void reportsSummaryWithReportFileAndViolations() throws Exception {
        Path reportFile = tempRoot().resolve("out/reportFile.txt");

        runCli(VIOLATIONS_FOUND, "--dir", srcDir.toString(), "--rulesets", RULESET_WITH_VIOLATION, "--report-file", reportFile.toString())
                .verify(result -> {
                    result.checkStdErr(containsString("Found 1 violation."));
                    result.checkStdOut(emptyString());
                });
        assertThat(readString(reportFile), containsString("Violation from ReportAllRootNodes"));
        assertThat(readString(reportFile), not(containsString("Found 1 violation.")));
    }

    @Test
    void reportsSummaryAfterProgressBarWithReportFile() throws Exception {
        Path reportFile = tempRoot().resolve("out/reportFile.txt");

        runCli(new RunCliArgumentBuilder()
                        .expectedExitCode(VIOLATIONS_FOUND)
                        .resetArgs()
                        .args("check", "--no-cache", "--dir", srcDir.toString(), "--rulesets", RULESET_WITH_VIOLATION, "--report-file", reportFile.toString())
                        .mergeStreams())
                .verify(result -> {
                    String output = result.getOut();
                    assertThat(output, containsString("Processing files"));
                    assertThat(output, containsString("Found 1 violation."));
                    assertTrue(output.lastIndexOf("Found 1 violation.") > output.lastIndexOf("Processing files"),
                               "Summary should be logged after the progressbar has finished");
                });
        assertThat(readString(reportFile), containsString("Violation from ReportAllRootNodes"));
        assertThat(readString(reportFile), not(containsString("Found 1 violation.")));
    }

    @Test
    void testFileCollectionWithUnknownFiles() throws Exception {
        Path reportFile = tempRoot().resolve("out/reportFile.txt");
        Files.createFile(srcDir.resolve("foo.not_analysable"));
        assertFalse(Files.exists(reportFile), "Report file should not exist");

        // restoring system properties: --debug might change logging properties
        restoreSystemProperties(() -> {
            runCliSuccessfully("--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS, "--report-file", reportFile.toString(), "--debug");
        });

        assertTrue(Files.exists(reportFile), "Report file should have been created");
        String reportText = readString(reportFile);
        assertThat(reportText, not(containsStringIgnoringCase("error")));
    }

    @Test
    void testExcludeFile() throws Exception {

        // restoring system properties: --debug might change logging properties
        restoreSystemProperties(() -> {
            runCli(OK,
                    "--dir", srcDir.toString(), "--rulesets", DUMMY_RULESET_WITH_VIOLATIONS, "--exclude", srcDir.toString(), "--debug")
                    .verify(r -> {
                        r.checkStdErr(containsString("[INFO] No files to analyze"));
                        r.checkStdOut(emptyString());
                    });
        });
    }


    /**
     * This tests to create the report file in the current working directory.
     *
     * <p>Note: We can't change the cwd in the running VM, so the file will not be created
     * in the temporary folder, but really in the cwd. The test fails if a file already exists
     * and makes sure to cleanup the file afterwards.
     */
    @Test
    void testRelativeReportFile() throws Exception {
        String reportFile = "reportFile.txt";
        Path absoluteReportFile = FileSystems.getDefault().getPath(reportFile).toAbsolutePath();
        // verify the file doesn't exist yet - we will delete the file at the end!
        assertFalse(Files.exists(absoluteReportFile), "Report file must not exist yet! " + absoluteReportFile);

        try {
            runCliSuccessfully("-d", srcDir.toString(), "-R", RULESET_NO_VIOLATIONS, "-r", reportFile);
            assertTrue(Files.exists(absoluteReportFile), "Report file should have been created");
        } finally {
            Files.deleteIfExists(absoluteReportFile);
        }
    }

    @Test
    void testRelativeReportFileLongOption() throws Exception {
        String reportFile = "reportFile.txt";
        Path absoluteReportFile = FileSystems.getDefault().getPath(reportFile).toAbsolutePath();
        // verify the file doesn't exist yet - we will delete the file at the end!
        assertFalse(Files.exists(absoluteReportFile), "Report file must not exist yet!");

        try {
            runCliSuccessfully("--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS, "--report-file", reportFile);
            assertTrue(Files.exists(absoluteReportFile), "Report file should have been created");
        } finally {
            Files.deleteIfExists(absoluteReportFile);
        }
    }


    @Test
    void testRelativeFileInputs() throws Exception {
        restoreSystemProperties(() -> {
            // change working directory
            System.setProperty("user.dir", srcDir.toString());
            runCli(VIOLATIONS_FOUND, "--dir", ".", "--rulesets", DUMMY_RULESET_WITH_VIOLATIONS)
                .verify(res -> res.checkStdOut(containsString(
                    "./src/test/resources/net/sourceforge/pmd/cli/src/anotherfile.dummy".replace('/', File.separatorChar)
                )));

        });
    }


    @Test
    void debugLogging() throws Exception {
        CliExecutionResult result = runCliSuccessfully("--debug", "--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS);
        result.checkStdErr(containsString("[DEBUG] Log level is at TRACE"));
    }

    @Test
    void defaultLogging() throws Exception {
        CliExecutionResult result = runCliSuccessfully("--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS);
        result.checkStdErr(not(containsString("[DEBUG] Log level is at TRACE")));
    }

    @Test
    void testReportToStdoutNotClosing() throws Exception {
        PrintStream originalOut = System.out;
        PrintStream out = new PrintStream(new FilterOutputStream(originalOut) {
            @Override
            public void close() {
                fail("Stream must not be closed");
            }
        });
        try {
            System.setOut(out);
            runCli(VIOLATIONS_FOUND, "--dir", srcDir.toString(), "--rulesets", "rulesets/dummy/basic.xml");
        } finally {
            System.setOut(originalOut);
        }
    }

    @Test
    void testMissingRuleset() throws Exception {
        CliExecutionResult result = runCli(USAGE_ERROR);
        result.checkStdErr(containsString("Missing required option: '--rulesets=<rulesets>'"));
    }
    
    @Test
    void testMissingSource() throws Exception {
        CliExecutionResult result = runCli(USAGE_ERROR, "--rulesets", RULESET_NO_VIOLATIONS);
        result.checkStdErr(containsString("Please provide a parameter for source root directory"));
    }

    /**
     * @see <a href="https://github.com/pmd/pmd/issues/3427">[core] Stop printing CLI usage text when exiting due to invalid parameters #3427</a>
     */
    @Test
    void testWrongCliOptionsDoPrintUsage() throws Exception {
        runCli(USAGE_ERROR, "--invalid", "--rulesets", RULESET_NO_VIOLATIONS, "-d", srcDir.toString())
                .verify(result -> {
                    result.checkStdErr(containsString("Unknown option: '--invalid'"));
                    result.checkStdErr(containsString("Usage: pmd check"));
                    result.checkStdErr(not(containsStringIgnoringCase("Available report formats and")));
                });
    }

    /**
     * See https://sourceforge.net/p/pmd/bugs/1231/
     */
    @Test
    void testWrongRuleset() throws Exception {
        runCli(ERROR, "-d", srcDir.toString(), "-f", "text", "-R", NOT_A_RULESET)
            .verify(result -> result.checkStdErr(
                containsString("Cannot resolve rule/ruleset reference"
                                   + " '" + NOT_A_RULESET + "'")));
    }

    /**
     * See https://sourceforge.net/p/pmd/bugs/1231/
     */
    @Test
    void testWrongRulesetWithRulename() throws Exception {
        runCli(ERROR, "-d", srcDir.toString(), "-f", "text", "-R", NOT_A_RULESET + "/NotARule")
            .verify(result -> result.checkStdErr(
                containsString("Cannot resolve rule/ruleset reference"
                                   + " '" + NOT_A_RULESET + "/NotARule'")));
    }

    /**
     * See https://sourceforge.net/p/pmd/bugs/1231/
     */
    @Test
    void testWrongRulename() throws Exception {
        runCli(OK, "-d", srcDir.toString(), "-f", "text", "-R", RULESET_NO_VIOLATIONS + "/ThisRuleDoesNotExist")
            .verify(result -> result.checkStdErr(
                containsString(
                    "No rules found. Maybe you misspelled a rule name?"
                        + " (" + RULESET_NO_VIOLATIONS + "/ThisRuleDoesNotExist)"
                )
            ));
    }

    @Test
    void changeSourceVersion() throws Exception {
        runCli(OK, "-d", srcDir.toString(), "-f", "text", "-R", RULESET_NO_VIOLATIONS, "--debug",
               "--use-version", "dummy-1.2")
            .verify(result -> result.checkStdErr(
                containsPattern("Adding file .*\\.dummy \\(lang: dummy 1\\.2\\)"))
            );
    }


    @Test
    void exitStatusWithViolationsAndWithoutFailOnViolations() throws Exception {
        runCli(OK, "-d", srcDir.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION, "--no-fail-on-violation")
            .verify(r -> {
                r.checkStdOut(containsString("Violation from ReportAllRootNodes"));
                r.checkStdErr(containsString("Found 1 violation."));
            });
    }

    @Test
    void exitStatusWithNoViolations() throws Exception {
        runCli(OK, "-d", srcDir.toString(), "-f", "text", "-R", RULESET_NO_VIOLATIONS)
            .verify(r -> {
                r.checkStdOut(equalTo(""));
                r.checkStdErr(containsString("Found no violations."));
            });
    }

    @Test
    void reportsSummaryWithoutPollutingStdoutReport() throws Exception {
        runCli(OK, "-d", srcDir.toString(), "-f", "xml", "-R", RULESET_NO_VIOLATIONS)
            .verify(r -> {
                r.checkStdOut(startsWith("<?xml"));
                r.checkStdOut(not(containsString("Found no violations.")));
                r.checkStdErr(containsString("Found no violations."));
            });
    }

    @Test
    void exitStatusWithViolations() throws Exception {
        runCli(VIOLATIONS_FOUND, "-d", srcDir.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION)
            .verify(r -> {
                r.checkStdOut(containsString("Violation from ReportAllRootNodes"));
                r.checkStdErr(containsString("Found 1 violation."));
            });
    }

    @Test
    void exitStatusWithErrors() throws Exception {
        runCli(RECOVERED_ERRORS_OR_VIOLATIONS, "--use-version", "dummy-parserThrows",
                "-d", srcDir.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION)
            .verify(r -> {
                r.checkStdOut(containsString("someSource.dummy\t-\tParseException: Parse exception: ohio"));
                r.checkStdErr(containsString("An error occurred while executing PMD."));
                r.checkStdErr(containsString("Found no violations. There was 1 processing error."));
            });
    }

    @Test
    void exitStatusWithErrorsNoFail() throws Exception {
        runCli(OK, "--use-version", "dummy-parserThrows",
                "-d", srcDir.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION,
                "--no-fail-on-error")
            .verify(r -> {
                r.checkStdOut(containsString("someSource.dummy\t-\tParseException: Parse exception: ohio"));
                r.checkStdErr(containsString("An error occurred while executing PMD."));
                r.checkStdErr(containsString("Found no violations. There was 1 processing error."));
            });
    }

    @Test
    void testZipFileAsSource() throws Exception {
        Path zipArchive = createTemporaryZipArchive("sources.zip");
        CliExecutionResult result = runCli(VIOLATIONS_FOUND, "--dir", zipArchive.toString(), "--rulesets", "rulesets/dummy/basic.xml");
        result.checkStdErr(not(containsStringIgnoringCase("Cannot open zip file")));
        String reportPath = FilenameUtils.normalize(zipArchive.toString()) + "!/someSource.dummy";
        result.checkStdOut(containsString(reportPath + ":1:\tSampleXPathRule:\tTest Rule 2"));
    }

    @Test
    void testJarFileAsSource() throws Exception {
        Path jarArchive = createTemporaryZipArchive("sources.jar");
        CliExecutionResult result = runCli(VIOLATIONS_FOUND, "--dir", jarArchive.toString(), "--rulesets", "rulesets/dummy/basic.xml");
        result.checkStdErr(not(containsStringIgnoringCase("Cannot open zip file")));
        String reportPath = FilenameUtils.normalize(jarArchive.toString()) + "!/someSource.dummy";
        result.checkStdOut(containsString(reportPath + ":1:\tSampleXPathRule:\tTest Rule 2"));
    }

    private Path createTemporaryZipArchive(String name) throws Exception {
        Path zipArchive = tempRoot().resolve(name);
        try (ZipOutputStream zipOutputStream = new ZipOutputStream(Files.newOutputStream(zipArchive))) {
            ZipEntry zipEntry = new ZipEntry("someSource.dummy");
            zipOutputStream.putNextEntry(zipEntry);
            zipOutputStream.write("dummy text".getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();
        }
        return zipArchive;
    }

    @Test
    void testNoRelativizeWithAbsoluteSrcDir() throws Exception {
        assertTrue(srcDir.isAbsolute(), "srcDir should be absolute");
        runCli(VIOLATIONS_FOUND, "--dir", srcDir.toString(), "--rulesets",
                DUMMY_RULESET_WITH_VIOLATIONS)
                .verify(result -> result.checkStdOut(
                        containsString(srcDir.resolve("someSource.dummy").toString())));
    }

    @Test
    void testNoRelativizeWithRelativeSrcDir() throws Exception {
        // Note, that we can't reliably change the current working directory for the current java process
        // therefore we use the current directory and make sure, we are at the correct place - in pmd-cli
        Path cwd = Paths.get(".").toRealPath();
        assertThat(cwd.toString(), endsWith("pmd-cli"));
        String relativeSrcDir = "src/test/resources/net/sourceforge/pmd/cli/src";
        assertTrue(Files.isDirectory(cwd.resolve(relativeSrcDir)));

        runCli(VIOLATIONS_FOUND, "--dir", relativeSrcDir, "--rulesets",
                DUMMY_RULESET_WITH_VIOLATIONS)
                .verify(result -> result.checkStdOut(
                        containsString("\n" + FilenameUtils.normalize(relativeSrcDir + "/somefile.dummy"))));
    }

    @Test
    void testNoRelativizeWithRelativeSrcDirParent() throws Exception {
        // Note, that we can't reliably change the current working directory for the current java process
        // therefore we use the current directory and make sure, we are at the correct place - in pmd-cli
        Path cwd = Paths.get(".").toRealPath();
        assertThat(cwd.toString(), endsWith("pmd-cli"));
        String relativeSrcDir = "src/test/resources/net/sourceforge/pmd/cli/src";
        assertTrue(Files.isDirectory(cwd.resolve(relativeSrcDir)));

        // use the parent directory
        Path relativeSrcDirWithParent = Paths.get(relativeSrcDir, "..");

        String expectedFile = "\n" + relativeSrcDirWithParent.resolve("src/somefile.dummy");
        runCli(VIOLATIONS_FOUND, "--dir", relativeSrcDirWithParent.toString(), "--rulesets",
               DUMMY_RULESET_WITH_VIOLATIONS)
                .verify(result -> result.checkStdOut(containsString(expectedFile)));
    }

    @Test
    void testRelativizeWithRootRelativeSrcDir() throws Exception {
        // Note, that we can't reliably change the current working directory for the current java process
        // therefore we use the current directory and make sure, we are at the correct place - in pmd-cli
        Path cwd = Paths.get(".").toRealPath();
        assertThat(cwd.toString(), endsWith("pmd-cli"));
        String relativeSrcDir = "src/test/resources/net/sourceforge/pmd/cli/src";
        assertTrue(Files.isDirectory(cwd.resolve(relativeSrcDir)));

        String root = cwd.getRoot().toString();
        String absoluteSrcPath = cwd.resolve(relativeSrcDir).resolve("somefile.dummy").toString();

        runCli(VIOLATIONS_FOUND, "--dir", relativeSrcDir, "--rulesets",
                DUMMY_RULESET_WITH_VIOLATIONS, "--relativize-paths-with", root)
                .verify(result -> result.checkStdOut(
                        containsString("\n" + absoluteSrcPath))
            );
    }

    @Test
    void testRelativizeWith() throws Exception {
        runCli(VIOLATIONS_FOUND, "--dir", srcDir.toString(), "--rulesets",
                DUMMY_RULESET_WITH_VIOLATIONS, "-z", srcDir.getParent().toString())
                .verify(result -> {
                    result.checkStdOut(not(containsString(srcDir.resolve("someSource.dummy").toString())));
                    result.checkStdOut(startsWith(FilenameUtils.normalize("src/someSource.dummy")));
                });
    }

    private static Path createSymlink(Path linkName, Path target) throws IOException {
        assertTrue(Files.isDirectory(target), "Symbolic link target " + target + " is not a directory!");
        try {
            return Files.createSymbolicLink(linkName, target);
        } catch (IOException e) {
            if (SystemUtils.IS_OS_WINDOWS) {
                // Creating symbolic links under Windows requires special permission "SeCreateSymbolicLinkPrivilege".
                // GitHub Actions runners under Windows run with Administrator privileges, which allow to create
                // symlinks. Non-admin users would need to have this privilege added or enable Developer Mode.
                // However, we only need a symlink to a directory, and Windows supports "Directory Junctions"
                // for this - these can be created by ordinary users without special privileges.
                Process process = Runtime.getRuntime().exec(new String[]{"cmd", "/c", "mklink", "/J", linkName.toString(), target.toString()});
                int exitCode;
                try {
                    exitCode = process.waitFor();
                } catch (InterruptedException interrupt) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(interrupt);
                }
                assertEquals(0, exitCode, "Error creating symlink on windows: exit code = " + exitCode);
                assertTrue(Files.exists(linkName), "Symlink (junction) " + linkName + " doesn't exist!");
                return linkName;
            } else {
                throw e;
            }
        }
    }

    @Test
    void testRelativizeWithSymLink() throws Exception {
        // baseDir = /tmp/junit123/base
        Path baseDir = Files.createDirectories(tempRoot().resolve("base"));
        // srcDir = /tmp/junit123/base/src
        srcDir = Files.createDirectories(baseDir.resolve("src"));
        writeString(srcDir.resolve("someSource.dummy"), "dummy text");

        // symlinkedBaseDir = /tmp/junit123/symlink -> /tmp/junit123/base
        Path symlinkedSrcDir = createSymlink(tempRoot().resolve("symlink"), baseDir);
        // pathToAnalyze = /tmp/junit123/symlink/src
        String pathToAnalyze = symlinkedSrcDir.resolve("src").toString();
        runCli(VIOLATIONS_FOUND, "--dir", pathToAnalyze, "--rulesets",
                DUMMY_RULESET_WITH_VIOLATIONS, "-z", pathToAnalyze)
                .verify(result -> {
                    result.checkStdOut(not(containsString(srcDir.resolve("someSource.dummy").toString())));
                    result.checkStdOut(not(containsString(symlinkedSrcDir.resolve("someSource.dummy").toString())));
                    result.checkStdOut(startsWith("someSource.dummy"));
                });
    }

    @Test
    void testRelativizeWithMultiple() throws Exception {
        runCli(VIOLATIONS_FOUND, "--dir", srcDir.toString(), "--rulesets",
                DUMMY_RULESET_WITH_VIOLATIONS, "-z", srcDir.getParent().toString() + "," + srcDir.toString())
                .verify(result -> {
                    result.checkStdOut(not(containsString(srcDir.resolve("someSource.dummy").toString())));
                    result.checkStdOut(startsWith("someSource.dummy"));
                });
    }

    @Test
    void testRelativizeWithFileIsError() throws Exception {
        runCli(USAGE_ERROR, "--dir", srcDir.toString(), "--rulesets",
                DUMMY_RULESET_WITH_VIOLATIONS, "-z", srcDir.resolve("someSource.dummy").toString())
                .verify(result -> result.checkStdErr(
                        containsString(
                                "Expected a directory path for option '--relativize-paths-with', found a file: "
                                        + srcDir.resolve("someSource.dummy"))
                ));
    }

    @Test
    void testFileListOnly() throws Exception {
        Path filelist = tempDir.resolve("filelist.txt");
        writeString(filelist, srcDir.resolve("someSource.dummy") + System.lineSeparator());
        runCli(VIOLATIONS_FOUND, "--file-list", filelist.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION)
                .verify(r -> r.checkStdOut(
                        containsString("Violation from ReportAllRootNodes")
                ));
    }

    @Test
    void minimumPriorityOption() throws Exception {
        runCli(VIOLATIONS_FOUND, "-d", srcDir.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION, "--minimum-priority", "Medium")
                .verify(r -> r.checkStdOut(
                        containsString("Violation from ReportAllRootNodes")
                ));
        runCliSuccessfully("-d", srcDir.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION, "--minimum-priority", "High");
        runCliSuccessfully("-d", srcDir.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION, "--minimum-priority", "medium HIGH");
        runCliSuccessfully("-d", srcDir.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION, "--minimum-priority", "Medium_High");
    }

    @Test
    void minimumPriorityOptionNumeric() throws Exception {
        runCli(VIOLATIONS_FOUND, "-d", srcDir.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION, "--minimum-priority", "3")
                .verify(r -> r.checkStdOut(
                        containsString("Violation from ReportAllRootNodes")
                ));
        runCliSuccessfully("-d", srcDir.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION, "--minimum-priority", "1");
        runCliSuccessfully("-d", srcDir.toString(), "-f", "text", "-R", RULESET_WITH_VIOLATION, "--minimum-priority", "2");
    }

    @Test
    void defaultThreadCount() throws Exception {
        CliExecutionResult result = runCliSuccessfully("--debug", "--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS);
        result.checkStdErr(containsString("[DEBUG] Using " + Runtime.getRuntime().availableProcessors() + " threads for analysis"));
    }

    @Test
    void monoThreadCount() throws Exception {
        CliExecutionResult result = runCliSuccessfully("--debug", "--threads", "0", "--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS);
        result.checkStdErr(containsString("[DEBUG] Using main thread for analysis"));
    }

    @Test
    void oneThreadCount() throws Exception {
        CliExecutionResult result = runCliSuccessfully("--debug", "--threads", "1", "--dir", srcDir.toString(), "--rulesets", RULESET_NO_VIOLATIONS);
        result.checkStdErr(containsString("[DEBUG] Using 1 thread for analysis"));
    }


    // utilities
    private Path tempRoot() {
        return tempDir;
    }


    // available in Files on java 11+
    private static void writeString(Path path, String text) throws IOException {
        ByteBuffer encoded = StandardCharsets.UTF_8.encode(text);
        Files.write(path, encoded.array());
    }


    // available in Files on java 11+
    private static String readString(Path path) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        return StandardCharsets.UTF_8.decode(buf).toString();
    }
    
    @Override
    protected List<String> cliStandardArgs() {
        return listOf(
            "check", "--no-cache", "--no-progress"
        );
    }

    public static class FooRule extends MockRule {
        @Override
        public void apply(Node node, RuleContext ctx) {
            ctx.addViolation(node);
        }
    }
}
