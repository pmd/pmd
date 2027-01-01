/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.internal;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static uk.org.webcompere.systemstubs.SystemStubs.tapSystemErr;
import static uk.org.webcompere.systemstubs.SystemStubs.withEnvironmentVariable;

import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import net.sourceforge.pmd.lang.JvmLanguagePropertyBundle;
import net.sourceforge.pmd.lang.LanguageProcessorRegistry;
import net.sourceforge.pmd.lang.LanguagePropertyBundle;
import net.sourceforge.pmd.lang.LanguageRegistry;
import net.sourceforge.pmd.lang.java.JavaLanguageModule;
import net.sourceforge.pmd.lang.java.symbols.JClassSymbol;
import net.sourceforge.pmd.lang.java.types.TypeSystem;
import net.sourceforge.pmd.util.AuxClasspathLoader;
import net.sourceforge.pmd.util.CollectionUtil;
import net.sourceforge.pmd.util.internal.AuxClasspathUtil;
import net.sourceforge.pmd.util.log.PmdReporter;

class JavaLanguageProcessorTest {

    @TempDir
    private Path tempDir;

    @Test
    void expectAuxClasspathWarning() throws Exception {
        // use a unique classpath, so that a new AuxClasspathLoader is created instead of reusing a cached instance
        String classpath = AuxClasspathUtil.toRawClasspath(AuxClasspathUtil.getRuntimeClasspath(), tempDir);
        JavaLanguageProperties properties =
                (JavaLanguageProperties) JavaLanguageModule.getInstance().newPropertyBundle();
        properties.setProperty(JvmLanguagePropertyBundle.AUX_CLASSPATH, classpath);
        // The current platform is added to the auxClasspath, as it doesn't contain one. Use a version, that
        // the platform can't provide: the maven build is running java 21+ (enforced), which doesn't support
        // Java 7 anymore. The default version (latest) would only work, as long as the build runs on an older JDK.
        properties.setLanguageVersion("1.7");
        String log = tapSystemErr(() -> {
            try (JavaLanguageProcessor processor = new JavaLanguageProcessor(properties)) {
                assertNotNull(processor.getTypeSystem());
            }
        });
        assertThat(log, containsString("doesn't support requested java version 7."));
        assertThat(log, containsString("add the jrt-fs.jar of Java 7 "));
        assertThat(log, containsString("or set the java version of the analyzed code"));
        assertEquals(1, StringUtils.countMatches(log, " WARN "), "expected only one warning: " + log);
    }

    @Test
    void unsupportedJavaVersionShouldBeWarnedOnlyOnceForReusedAuxClasspathLoader() throws Exception {
        // Note: Reuse of AuxClasspathLoaders is enabled for all tests, see RuleTstLauncherSession.
        // use a unique classpath, so that the first processor creates a new AuxClasspathLoader
        String classpath = AuxClasspathUtil.toRawClasspath(AuxClasspathUtil.getRuntimeClasspath(), tempDir);
        JavaLanguageProperties properties =
                (JavaLanguageProperties) JavaLanguageModule.getInstance().newPropertyBundle();
        properties.setProperty(JvmLanguagePropertyBundle.AUX_CLASSPATH, classpath);
        // the maven build is running java 21+ (enforced), which doesn't support Java 7 anymore
        properties.setLanguageVersion("1.7");
        String log = tapSystemErr(() -> {
            try (JavaLanguageProcessor first = new JavaLanguageProcessor(properties);
                 JavaLanguageProcessor second = new JavaLanguageProcessor(properties)) {
                assertNotNull(first.getTypeSystem());
                assertNotNull(second.getTypeSystem());
            }
        });
        assertEquals(1, StringUtils.countMatches(log, "doesn't support requested java version 7"),
                "expected only one warning: " + log);
    }

    @Test
    void newerPlatformClassesShouldNotBeVisible() throws Exception {
        JavaLanguageProperties properties =
                (JavaLanguageProperties) JavaLanguageModule.getInstance().newPropertyBundle();
        // the maven build is running java 21+ (enforced)
        properties.setLanguageVersion("1.8");
        try (JavaLanguageProcessor processor = new JavaLanguageProcessor(properties)) {
            assertNotNull(processor.getTypeSystem().getClassSymbol("java.lang.Object"));
            assertNull(processor.getTypeSystem().getClassSymbol("java.lang.Record"));
        }
        properties.setLanguageVersion("17");
        try (JavaLanguageProcessor processor = new JavaLanguageProcessor(properties)) {
            assertNotNull(processor.getTypeSystem().getClassSymbol("java.lang.Record"));
        }
    }

    @Test
    void expectWarningForCorruptJar() throws Exception {
        Path corruptJar = tempDir.resolve("corrupt.jar");
        Files.write(corruptJar, "PK\003\004 Corrupt Jar".getBytes(StandardCharsets.US_ASCII));
        String classpath = AuxClasspathUtil.toRawClasspath(CollectionUtil.listOf(corruptJar), AuxClasspathUtil.getPlatformClasspath());
        JavaLanguageProperties properties =
                (JavaLanguageProperties) JavaLanguageModule.getInstance().newPropertyBundle();
        properties.setProperty(JvmLanguagePropertyBundle.AUX_CLASSPATH, classpath);
        String log = tapSystemErr(() -> {
            try (JavaLanguageProcessor processor = new JavaLanguageProcessor(properties)) {
                assertNotNull(processor.getTypeSystem());
            }
        });
        assertThat(log, containsString("Ignoring corrupt archive on auxClasspath"));
        assertThat(log, containsString(corruptJar.toString()));
        assertThat(log, containsString("PMD_JAVA_DISABLE_AUX_CLASSPATH_WARNINGS"));
    }

    @Test
    void classpathListWithJrtFs() throws Exception {
        String auxClasspath = writeClasspathFile("classpath-with-jrtfs.txt", true);
        String log = tapSystemErr(() -> assertPlatformClassesFound(auxClasspath));
        assertTrue(log.isEmpty(), "unexpected output: " + log);
    }

    @Test
    void classpathListWithoutJrtFs() throws Exception {
        String auxClasspath = writeClasspathFile("classpath-without-jrtfs.txt", false);
        String log = tapSystemErr(() -> assertPlatformClassesFound(auxClasspath));
        assertTrue(log.isEmpty(), "unexpected output: " + log);
    }

    @Test
    void expectNoAuxClasspathWarningViaLanguageProperty() throws Exception {
        String classpath = AuxClasspathUtil.toRawClasspath(AuxClasspathUtil.getRuntimeClasspath());
        JavaLanguageProperties properties =
                (JavaLanguageProperties) JavaLanguageModule.getInstance().newPropertyBundle();
        properties.setProperty(JvmLanguagePropertyBundle.AUX_CLASSPATH, classpath);
        properties.setProperty(JavaLanguageProperties.DISABLE_AUX_CLASSPATH_WARNINGS, true);
        String log = tapSystemErr(() -> {
            try (JavaLanguageProcessor processor = new JavaLanguageProcessor(properties)) {
                assertNotNull(processor.getTypeSystem());
            }
        });
        assertThat(log, is(emptyString()));
    }

    @Test
    void expectNoAuxClasspathWarningViaEnvironmentVariable() throws Exception {
        withEnvironmentVariable("PMD_JAVA_DISABLE_AUX_CLASSPATH_WARNINGS", "true")
                .execute(() -> {
                    String classpath = AuxClasspathUtil.toRawClasspath(AuxClasspathUtil.getRuntimeClasspath());
                    JavaLanguageModule javaLanguageModule = JavaLanguageModule.getInstance();
                    JavaLanguageProperties properties = (JavaLanguageProperties) javaLanguageModule.newPropertyBundle();
                    properties.setProperty(JvmLanguagePropertyBundle.AUX_CLASSPATH, classpath);

                    try (LanguageProcessorRegistry registry =
                                 LanguageProcessorRegistry.create(LanguageRegistry.singleton(javaLanguageModule),
                                         CollectionUtil.mapOf(javaLanguageModule, properties),
                                         PmdReporter.quiet())) {
                        String log = tapSystemErr(() -> {
                            try (JavaLanguageProcessor processor =
                                         (JavaLanguageProcessor) registry.getProcessor(javaLanguageModule)) {
                                assertNotNull(processor.getTypeSystem());
                            }
                        });
                        assertThat(log, is(emptyString()));
                    }
                });
    }

    @Test
    void auxClasspathWithJrtFs() throws Exception {
        String auxClasspath = createRawClasspath(true);
        String log = tapSystemErr(() -> assertPlatformClassesFound(auxClasspath));
        assertTrue(log.isEmpty(), "unexpected output: " + log);
    }

    @Test
    void auxClasspathWithoutJrtFs() throws Exception {
        String auxClasspath = createRawClasspath(false);
        String log = tapSystemErr(() -> assertPlatformClassesFound(auxClasspath));
        assertTrue(log.isEmpty(), "unexpected output: " + log);
    }

    /**
     * This test creates a new AuxClasspathLoader instances for the cache.
     * Need to increase the cache reuse.
     * @throws Exception
     */
    @Test
    void emptyClasspathWithoutJrtFs() throws Exception {
        String log = tapSystemErr(() -> assertPlatformClassesFound(""));
        assertTrue(log.isEmpty(), "unexpected output: " + log);
    }

    /**
     * AuxClasspathLoader uses a static cache. Verify that we use the same classpath
     * as JavaParsingHelper so that we don't create additional new
     * instances the lead to cache eviction and other failing tests.
     *
     * @see net.sourceforge.pmd.lang.java.JavaParsingHelper#TEST_AUX_CLASSPATH_LOADER
     */
    @Test
    void ensureSameClasspath() throws IOException {
        final String javaParsingHelperClasspath = AuxClasspathUtil.toRawClasspath(
                AuxClasspathUtil.getRuntimeClasspath(),
                AuxClasspathUtil.getPlatformClasspath());

        // platform classpath already provided
        String auxClasspath = writeClasspathFile("same-classpath-with-jrtfs.txt", true);
        assertEquals(javaParsingHelperClasspath,
                AuxClasspathUtil.toRawClasspath(AuxClasspathUtil.expandClasspath(auxClasspath)));

        // platform classpath added implicitly
        auxClasspath = writeClasspathFile("same-classpath-test-without-jrtfs.txt", false);
        assertEquals(javaParsingHelperClasspath,
                AuxClasspathUtil.toRawClasspath(AuxClasspathUtil.expandClasspath(auxClasspath), AuxClasspathUtil.getPlatformClasspath()));

        // without a classpath file - platform classes already provided
        auxClasspath = createRawClasspath(true);
        assertEquals(javaParsingHelperClasspath,
                AuxClasspathUtil.toRawClasspath(AuxClasspathUtil.expandClasspath(auxClasspath)));
        // without a classpath file - platform classpath added implicitly
        auxClasspath = createRawClasspath(false);
        assertEquals(javaParsingHelperClasspath,
                AuxClasspathUtil.toRawClasspath(AuxClasspathUtil.expandClasspath(auxClasspath), AuxClasspathUtil.getPlatformClasspath()));
    }

    /**
     * Class stubs open their stream eagerly, but only close it when they are parsed. The streams
     * of classes that were looked up but never parsed must be closed together with the processor,
     * otherwise the files stay open (and e.g. locked on Windows) until the JVM exits.
     */
    @Test
    void closeShouldCloseStreamsOfClassesThatWereNeverParsed() throws Exception {
        TrackingClassLoader classLoader = new TrackingClassLoader();
        JavaLanguageProperties properties =
                (JavaLanguageProperties) JavaLanguageModule.getInstance().newPropertyBundle();
        properties.setClassLoader(classLoader);

        try (JavaLanguageProcessor processor = new JavaLanguageProcessor(properties)) {
            TypeSystem ts = processor.getTypeSystem();
            // the stubs of these classes are only parsed lazily, when a member is accessed
            assertNotNull(ts.getClassSymbol("java.util.ArrayList"));
            assertNotNull(ts.getClassSymbol("java.util.HashMap"));
            // this one is parsed, which closes its stream
            assertNotNull(ts.getClassSymbol("java.util.LinkedList").getSuperclass());
        }

        assertThat(classLoader.getOpenResources(), is(empty()));
    }

    /**
     * Same as {@link #closeShouldCloseStreamsOfClassesThatWereNeverParsed()}, but the classes
     * are found via the aux classpath property, i.e. by the {@link AuxClasspathLoader}.
     * The streams handed out by the loader are tracked with a spy, so that this works on every platform.
     */
    @Test
    void closeShouldCloseStreamsFromAuxClasspathLoaderThatWereNeverParsed() throws Exception {
        List<TrackedStream> streams = new CopyOnWriteArrayList<>();
        JavaLanguageProperties properties =
                (JavaLanguageProperties) JavaLanguageModule.getInstance().newPropertyBundle();
        // only the platform classpath (jrt-fs), which is added automatically
        properties.setProperty(JvmLanguagePropertyBundle.AUX_CLASSPATH, "");
        properties.setProperty(JavaLanguageProperties.DISABLE_AUX_CLASSPATH_WARNINGS, true);

        try (MockedStatic<AuxClasspathLoader> loader = mockStatic(AuxClasspathLoader.class, CALLS_REAL_METHODS)) {
            loader.when(() -> AuxClasspathLoader.create(anyInt(), anyString(), any())).thenAnswer(creation -> {
                AuxClasspathLoader spyLoader = spy((AuxClasspathLoader) creation.callRealMethod());
                doAnswer(lookup -> {
                    InputStream stream = (InputStream) lookup.callRealMethod();
                    if (stream == null) {
                        return null;
                    }
                    TrackedStream tracked = new TrackedStream(lookup.getArgument(0), stream);
                    streams.add(tracked);
                    return tracked;
                }).when(spyLoader).findResource(anyString());
                return spyLoader;
            });

            try (JavaLanguageProcessor processor = new JavaLanguageProcessor(properties)) {
                TypeSystem ts = processor.getTypeSystem();
                // only looked up, never parsed: the stream stays open until the processor is closed
                assertNotNull(ts.getClassSymbol("java.util.ArrayList"));
                assertNotNull(ts.getClassSymbol("java.util.HashMap"));
            }
        }

        assertThat(streams, is(not(empty())));
        assertThat(streams.stream().filter(s -> !s.closed).map(s -> s.name).collect(Collectors.toList()), is(empty()));
    }

    /**
     * Same as above, but with a class file on the aux classpath and without mocks.
     *
     * <p>This can only be verified where the open files of the process can be listed,
     * i.e. on Linux. On Windows, deleting the file would succeed even if it was still open,
     * because the JDK opens files with {@code FILE_SHARE_DELETE}.
     */
    @Test
    void closeShouldCloseClassFilesFromAuxClasspathThatWereNeverParsed() throws Exception {
        Path procFd = Paths.get("/proc/self/fd");
        assumeTrue(Files.isDirectory(procFd), "needs /proc/self/fd to find out about open files");

        Class<?> someClass = JavaLanguageProcessorTest.class;
        Path classFile = tempDir.resolve(someClass.getName().replace('.', '/') + ".class");
        Files.createDirectories(classFile.getParent());
        try (InputStream in = someClass.getResourceAsStream(someClass.getSimpleName() + ".class")) {
            Files.copy(in, classFile);
        }

        JavaLanguageProperties properties =
                (JavaLanguageProperties) JavaLanguageModule.getInstance().newPropertyBundle();
        // the platform classpath is added automatically
        properties.setProperty(JvmLanguagePropertyBundle.AUX_CLASSPATH, tempDir.toString());
        properties.setProperty(JavaLanguageProperties.DISABLE_AUX_CLASSPATH_WARNINGS, true);

        try (JavaLanguageProcessor processor = new JavaLanguageProcessor(properties)) {
            // only looked up, never parsed: the stream stays open until the processor is closed
            assertNotNull(processor.getTypeSystem().getClassSymbol(someClass.getName()));
            assertThat(listOpenFiles(procFd), hasItem(classFile.toRealPath()));
        }

        assertThat(listOpenFiles(procFd), not(hasItem(classFile.toRealPath())));
    }

    private static List<Path> listOpenFiles(Path procFd) throws IOException {
        List<Path> openFiles = new ArrayList<>();
        try (DirectoryStream<Path> fds = Files.newDirectoryStream(procFd)) {
            for (Path fd : fds) {
                try {
                    openFiles.add(Files.readSymbolicLink(fd));
                } catch (IOException e) {
                    // the file descriptor was closed in the meantime, e.g. the one of this directory stream
                }
            }
        }
        return openFiles;
    }

    private void assertPlatformClassesFound(String auxClasspath) throws Exception {
        LanguagePropertyBundle properties = JavaLanguageModule.getInstance().newPropertyBundle();
        properties.setProperty(JvmLanguagePropertyBundle.AUX_CLASSPATH, auxClasspath);
        properties.setLanguageVersion("21");
        try (JavaLanguageProcessor processor = new JavaLanguageProcessor((JavaLanguageProperties) properties)) {
            JClassSymbol classSymbol = processor.getTypeSystem().getClassSymbol("java.lang.Object");
            assertNotNull(classSymbol);
        }
    }

    private String writeClasspathFile(String name, boolean addPlatformClasspath) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("# classpath file for " + name);
        AuxClasspathUtil.getRuntimeClasspath().forEach(p -> lines.add(p.toString()));
        if (addPlatformClasspath) {
            lines.add(AuxClasspathUtil.getPlatformClasspath().toString());
        }
        Path classpathFile = tempDir.resolve(name);
        Files.write(classpathFile, lines, Charset.defaultCharset());
        return classpathFile.toUri().toString(); // -> file:///.../classpath-with-jrtfs.txt
    }

    private String createRawClasspath(boolean addPlatformClasspath) {
        String rawClasspath = AuxClasspathUtil.getRuntimeClasspath()
                .stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator));
        if (addPlatformClasspath) {
            rawClasspath += File.pathSeparator + AuxClasspathUtil.getPlatformClasspath().toString();
        }
        return rawClasspath;
    }

    /**
     * Remembers the streams it hands out, in order to find out which of them were never closed.
     */
    private static final class TrackingClassLoader extends ClassLoader {
        private final List<TrackedStream> streams = new CopyOnWriteArrayList<>();

        TrackingClassLoader() {
            super(JavaLanguageProcessorTest.class.getClassLoader());
        }

        @Override
        public InputStream getResourceAsStream(String name) {
            InputStream stream = super.getResourceAsStream(name);
            if (stream == null) {
                return null;
            }
            TrackedStream tracked = new TrackedStream(name, stream);
            streams.add(tracked);
            return tracked;
        }

        List<String> getOpenResources() {
            return streams.stream().filter(s -> !s.closed).map(s -> s.name).collect(Collectors.toList());
        }
    }

    private static final class TrackedStream extends FilterInputStream {
        private final String name;
        private volatile boolean closed;

        TrackedStream(String name, InputStream in) {
            super(in);
            this.name = name;
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
