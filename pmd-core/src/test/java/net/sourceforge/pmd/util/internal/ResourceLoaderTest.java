/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.util.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ResourceLoaderTest {

    @TempDir
    private Path tempDir;

    private ResourceLoader loader;

    @BeforeEach
    void setup() throws IOException {
        write("META-INF/pmd/category/foo/bestpractices.xml", "meta-inf");
        write("META-INF/pmd/rulesets/foo/quickstart.xml", "meta-inf");
        // same name at old and new location: old location wins
        write("category/foo/codestyle.xml", "old-location");
        write("META-INF/pmd/category/foo/codestyle.xml", "meta-inf");

        URLClassLoader classLoader = new URLClassLoader(new URL[] {tempDir.toUri().toURL()}, null);
        loader = new ResourceLoader(classLoader);
    }

    private void write(String name, String content) throws IOException {
        Path file = tempDir.resolve(name);
        Files.createDirectories(file.getParent());
        Files.write(file, content.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(InputStream is) throws IOException {
        try (InputStream in = is) {
            return IOUtils.toString(in, StandardCharsets.UTF_8);
        }
    }

    @Test
    void resolvesUnderMetaInfPmd() throws IOException {
        assertEquals("meta-inf", read(loader.loadClassPathResourceAsStreamOrThrow("category/foo/bestpractices.xml")));
        assertEquals("meta-inf", read(loader.loadClassPathResourceAsStreamOrThrow("rulesets/foo/quickstart.xml")));
        assertEquals("meta-inf", read(loader.loadResourceAsStream("category/foo/bestpractices.xml")));
    }

    @Test
    void resolvesWithLeadingSlash() throws IOException {
        assertEquals("meta-inf", read(loader.loadClassPathResourceAsStreamOrThrow("/category/foo/bestpractices.xml")));
    }

    @Test
    void oldLocationTakesPrecedence() throws IOException {
        assertEquals("old-location", read(loader.loadClassPathResourceAsStreamOrThrow("category/foo/codestyle.xml")));
    }

    @Test
    void notFound() throws IOException {
        assertNull(loader.loadClassPathResourceAsStream("category/foo/doesnotexist.xml"));
        assertThrows(FileNotFoundException.class, () -> loader.loadResourceAsStream("category/foo/doesnotexist.xml"));
    }
}
