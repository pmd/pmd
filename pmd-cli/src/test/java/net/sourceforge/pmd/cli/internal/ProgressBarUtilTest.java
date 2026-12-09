/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.cli.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import me.tongfei.progressbar.ProgressBarConsumer;

class ProgressBarUtilTest {

    @Test
    void concurrentAcceptDoesNotThrowWhenOutputIsNotInteractive() throws Exception {
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        ProgressBarConsumer consumer = ProgressBarUtil.createConsoleConsumer(
                new PrintStream(captured, true, "UTF-8"));

        int threads = 8;
        int callsPerThread = 5_000;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Callable<Throwable>> tasks = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            tasks.add(() -> {
                Throwable first = null;
                for (int i = 0; i < callsPerThread; i++) {
                    try {
                        consumer.accept("Processing files  50% [=====      ] 346/692 (0:00:06) Violations:1440, Errors:0");
                    } catch (Throwable e) {
                        if (first == null) {
                            first = e;
                        }
                    }
                }
                return first;
            });
        }

        List<Future<Throwable>> futures = pool.invokeAll(tasks);
        pool.shutdown();
        assertTrue(pool.awaitTermination(2, TimeUnit.MINUTES));

        List<Throwable> failures = new ArrayList<>();
        for (Future<Throwable> future : futures) {
            try {
                Throwable failure = future.get();
                if (failure != null) {
                    failures.add(failure);
                }
            } catch (ExecutionException e) {
                failures.add(e);
            }
        }

        assertTrue(failures.isEmpty(), "Concurrent progress-bar updates failed: " + failures);
        assertFalse(captured.toString().isEmpty(), "Expected progress-bar output");
    }
}
