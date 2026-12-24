/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.dist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Runs the shell based test for the unix start script "pmd",
 * see src/test/resources/scripts/pmd_startScript_test.
 */
class StartScriptTest {

    @ParameterizedTest
    @ValueSource(strings = {"sh", "dash", "bash"})
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void unixStartScript(String shell) throws Exception {
        if ("sh".equals(shell)) {
            // sh is the shell of the start script (#!/bin/sh) and is always required,
            // so that this test can't be skipped completely
            assertTrue(isAvailable(shell), "sh is not available on the PATH");
        } else {
            assumeTrue(isAvailable(shell), shell + " is not available");
        }

        // the working directory is the module directory (pmd-dist)
        ProcessBuilder pb = new ProcessBuilder(shell,
                "src/test/resources/scripts/pmd_startScript_test",
                "src/main/resources/scripts/pmd");
        pb.redirectErrorStream(true);
        Process process = pb.start();
        String output = IOUtils.toString(process.getInputStream(), StandardCharsets.UTF_8);
        assertTrue(process.waitFor(2, TimeUnit.MINUTES), "Timeout");

        assertEquals(0, process.exitValue(), () -> "Start script test failed with " + shell + ":\n" + output);
    }

    private static boolean isAvailable(String shell) {
        String path = System.getenv("PATH");
        if (path == null) {
            return false;
        }
        return Arrays.stream(path.split(File.pathSeparator))
                .anyMatch(dir -> !dir.isEmpty() && Files.isExecutable(Paths.get(dir, shell)));
    }
}
