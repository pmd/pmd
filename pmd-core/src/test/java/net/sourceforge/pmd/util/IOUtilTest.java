/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;

import net.sourceforge.pmd.internal.util.IOUtil;

class IOUtilTest {

    @Test
    void testCloseQuietly() {
        class Stream extends InputStream {
            private boolean closed = false;

            @Override
            public int read() throws IOException {
                return 0;
            }

            @Override
            public void close() throws IOException {
                closed = true;
                throw new IOException("test");
            }

            public boolean isClosed() {
                return closed;
            }
        }

        Stream stream = new Stream();
        IOUtils.closeQuietly(stream);
        assertTrue(stream.isClosed());
    }

    @Test
    void testReadStreamToString() throws IOException {
        String testString = "testReadStreamToString";
        InputStream stream = new ByteArrayInputStream(testString.getBytes(StandardCharsets.UTF_8));
        assertEquals(testString, IOUtils.toString(stream, StandardCharsets.UTF_8));
    }

    @Test
    void testCreateWriterStdout() throws IOException {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(new FilterOutputStream(data) {
            @Override
            public void close() {
                fail("Stream must not be closed");
            }
        });

        try {
            System.setOut(out);
            Writer writer = IOUtil.createWriter();
            writer.write("Test");
            writer.close();
            assertEquals("Test", data.toString());
        } finally {
            System.setOut(originalOut);
        }
    }

    @Test
    void closeAllClosesEverythingAndThrowsFirstError() {
        List<String> closed = new ArrayList<>();
        Error error1 = new Error("error1");
        Error error2 = new Error("error2");
        IOException exception = new IOException("exception");
        List<AutoCloseable> closeables = Arrays.asList(
            () -> {
                closed.add("1");
                throw error1;
            },
            () -> {
                closed.add("2");
                throw exception;
            },
            () -> {
                closed.add("3");
                throw error2;
            },
            () -> closed.add("4"));

        Error thrown = assertThrows(Error.class, () -> IOUtil.closeAll(closeables));

        assertSame(error1, thrown);
        assertEquals(Arrays.asList("1", "2", "3", "4"), closed);
        assertArrayEquals(new Throwable[] {error2, exception}, thrown.getSuppressed());
    }

    @Test
    void ensureClosedKeepsPendingExceptionWhenClosingThrowsError() {
        Error error = new Error("error");
        Exception pending = new Exception("pending");
        List<AutoCloseable> closeables = Collections.singletonList(() -> {
            throw error;
        });

        Error thrown = assertThrows(Error.class, () -> IOUtil.ensureClosed(closeables, pending));

        assertSame(error, thrown);
        assertArrayEquals(new Throwable[] {pending}, thrown.getSuppressed());
    }

    @Test
    void ensureClosedThrowsCloseExceptionWithoutPendingException() {
        Exception exception = new Exception("close failed");
        List<String> closed = new ArrayList<>();
        List<AutoCloseable> closeables = Arrays.asList(
            () -> {
                closed.add("1");
                throw exception;
            },
            () -> closed.add("2"));

        Exception thrown = assertThrows(Exception.class, () -> IOUtil.ensureClosed(closeables, null));

        assertSame(exception, thrown);
        assertEquals(Arrays.asList("1", "2"), closed, "all should be closed");
    }
}
