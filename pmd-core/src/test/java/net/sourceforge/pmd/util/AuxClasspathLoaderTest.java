/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.util;

import static net.sourceforge.pmd.util.internal.AuxClasspathUtil.getRuntimeClasspath;
import static net.sourceforge.pmd.util.internal.AuxClasspathUtil.toRawClasspath;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.emptyString;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.org.webcompere.systemstubs.SystemStubs.tapSystemErr;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.apache.commons.io.IOUtils;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.platform.suite.api.Suite;
import org.mockito.MockedStatic;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import net.sourceforge.pmd.util.internal.AuxClasspathUtil;

class AuxClasspathLoaderTest {
    @TempDir
    private Path tempDir;

    @Test
    void findResourcesInMultipleJars() throws Exception {
        Path lib1 = createLib1();
        Path lib2 = createLib2();

        try (AuxClasspathLoader classpathLoader = new AuxClasspathLoader(0, lib1 + File.pathSeparator + lib2)) {
            assertResource(classpathLoader, "my/package/MyClass.class", "my.package.MyClass in lib1.jar");
            assertResource(classpathLoader, "my/other/package/Other.class", "my.other.package.Other in lib1.jar");
            assertResource(classpathLoader, "my/package/Other.class", "my.package.Other in lib2.jar");
            assertNull(classpathLoader.findResource("does/not/exist.class"));
        }
    }

    @Test
    void findResourcesInDirectories() throws Exception {
        Path classesDir = createClassesDir();
        Path lib1 = createLib1();

        // first directory "classes", then lib1
        try (AuxClasspathLoader classpathLoader = new AuxClasspathLoader(0, classesDir + File.pathSeparator + lib1)) {
            assertResource(classpathLoader, "my/package/MyClass.class", "my.package.MyClass in classes");
            assertResource(classpathLoader, "OtherResource.class", "OtherResource in classes");
            assertResource(classpathLoader, "my/other/package/Other.class", "my.other.package.Other in lib1.jar");
            assertNull(classpathLoader.findResource("does/not/exist.class"));
        }

        // the other way round: lib1 first, then directory "classes"
        try (AuxClasspathLoader classpathLoader = new AuxClasspathLoader(0, lib1 + File.pathSeparator + classesDir)) {
            assertResource(classpathLoader, "my/package/MyClass.class", "my.package.MyClass in lib1.jar");
            assertResource(classpathLoader, "OtherResource.class", "OtherResource in classes");
            assertResource(classpathLoader, "my/other/package/Other.class", "my.other.package.Other in lib1.jar");
            assertNull(classpathLoader.findResource("does/not/exist.class"));
        }
    }

    @Test
    void skipsNonArchiveClasspathEntries() throws Exception {
        Path lib1 = createLib1();
        Path nativeLib = tempDir.resolve("libsqlite4java-linux-amd64-1.0.392.so");
        Files.write(nativeLib, "not a zip archive".getBytes(StandardCharsets.UTF_8));

        String log = tapSystemErr(() -> {
            try (AuxClasspathLoader classpathLoader = new AuxClasspathLoader(0,
                    nativeLib + File.pathSeparator + lib1)) {
                assertResource(classpathLoader, "my/package/MyClass.class", "my.package.MyClass in lib1.jar");
                assertNull(classpathLoader.findResource("does/not/exist.class"));
                assertNull(classpathLoader.findResource("com.example/module-info.class"));
            }
        });
        assertThat(log, emptyString());
    }

    @Test
    void warnForCorruptZipFilesInClasspath() throws Exception {
        Path lib1 = createLib1();
        Path corruptLib2 = tempDir.resolve("corrupt.jar");
        Files.write(corruptLib2, "PK\003\004 Corrupt ZIP".getBytes(StandardCharsets.US_ASCII));

        String log = tapSystemErr(() -> {
            try (AuxClasspathLoader classpathLoader = new AuxClasspathLoader(0,
                    corruptLib2 + File.pathSeparator + lib1)) {
                assertResource(classpathLoader, "my/package/MyClass.class", "my.package.MyClass in lib1.jar");
                assertNull(classpathLoader.findResource("does/not/exist.class"));
            }
        });
        assertThat(log, containsString("Ignoring corrupt archive on auxClasspath"));
        assertThat(log, containsString(corruptLib2.toString()));
    }

    @Test
    void findWithClasspathList() throws Exception {
        Path lib1 = createLib1();
        Path lib2 = createLib2();
        Path classesDir = createClassesDir();

        Path classPathList = tempDir.resolve("auxclasspath.cp");
        Files.write(classPathList, CollectionUtil.listOf(
                "# jars",
                lib1.toString(),
                lib2.toString(),
                "# directories",
                classesDir.toString()
        ));

        try (AuxClasspathLoader classpathLoader = new AuxClasspathLoader(0, classPathList.toUri().toString())) {
            assertResource(classpathLoader, "my/package/MyClass.class", "my.package.MyClass in lib1.jar");
            assertResource(classpathLoader, "OtherResource.class", "OtherResource in classes");
            assertResource(classpathLoader, "my/other/package/Other.class", "my.other.package.Other in lib1.jar");
            assertResource(classpathLoader, "my/package/Other.class", "my.package.Other in lib2.jar");
            assertNull(classpathLoader.findResource("does/not/exist.class"));
        }
    }

    @Test
    void loadFromJrtFsCurrent() throws Exception {
        Path javaHome = Paths.get(System.getProperty("java.home"));
        int javaVersion = Integer.parseInt(System.getProperty("java.vm.specification.version"));
        Path jrtfsPath = javaHome.resolve("lib/jrt-fs.jar");
        assertTrue(Files.isRegularFile(jrtfsPath), "java" + javaVersion + " installation is incomplete. " + jrtfsPath + " not found!");
        String classPath = jrtfsPath.toString();

        try (AuxClasspathLoader loader = new AuxClasspathLoader(0, classPath)) {
            assertEquals(javaHome.toString(), loader.getJavaHome());
            try (InputStream stream = loader.findResource("java/lang/Object.class")) {
                assertClassFile(stream, javaVersion);
            }

            // should not fail for resources without a package
            assertNull(loader.findResource("ClassInDefaultPackage.class"));

            // load module java.base
            try (InputStream stream = loader.findResource("java.base/module-info.class")) {
                assertClassFile(stream, javaVersion);
            }
        }
    }

    @Test
    void findModuleInfoFromJar() throws IOException {
        try (AuxClasspathLoader loader = new AuxClasspathLoader(0, toRawClasspath(getRuntimeClasspath()))) {
            // search for module org.junit.platform.suite.api, which should be on the test-classpath in pmd-core...
            // inside a jar
            String junitPlatformSuiteApiModule = "org.junit.platform.suite.api/module-info.class";
            try (InputStream resource = loader.findResource(junitPlatformSuiteApiModule)) {
                assertNotNull(resource, "module " + junitPlatformSuiteApiModule + " not found");
                byte[] fromAuxClasspathLoader = readBytes(resource);

                // org.junit.platform.suite.api.Suite is located in the same JarFile as junitPlatformSuiteApiModule
                URL jarFile = Suite.class.getProtectionDomain().getCodeSource().getLocation();
                URL jarModuleInfoUrl = new URL("jar:" + jarFile.toExternalForm() + "!/module-info.class");
                try (InputStream jarStream = jarModuleInfoUrl.openStream()) {
                    byte[] fromJarStream = readBytes(jarStream);
                    assertArrayEquals(fromAuxClasspathLoader, fromJarStream, "wrong module-info.class loaded");
                }
            }
        }
    }

    @Test
    void findJavaBaseModule() throws IOException {
        try (AuxClasspathLoader loader = new AuxClasspathLoader(0, AuxClasspathUtil.getPlatformClasspath().toString())) {
            try (InputStream resource = loader.findResource("java.base/module-info.class")) {
                assertNotNull(resource);
                byte[] fromAuxClasspathLoader = readBytes(resource);

                FileSystem fs = FileSystems.getFileSystem(URI.create("jrt:/"));
                byte[] fromJrtFilesystem = readBytes(Files.newInputStream(fs.getPath("modules", "java.base", "module-info.class")));
                assertArrayEquals(fromAuxClasspathLoader, fromJrtFilesystem, "wrong module-info.class loaded");
            }
        }
    }

    private static byte[] readBytes(InputStream stream) throws IOException {
        assertNotNull(stream);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (InputStream inputStream = stream) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = inputStream.read(buffer)) != -1) {
                data.write(buffer, 0, count);
            }
        }
        return data.toByteArray();
    }


    /**
     * Verifies, that we load the class files from the runtime image of the correct java home.
     * This tests multiple versions, in order to avoid that the test accidentally is successful when
     * testing e.g. java17 and running the build with java17. In that case, we might load java.lang.Object
     * from the system classloader and not from jrt-fs.jar.
     *
     * <p>
     *     This test only runs, if you have a folder ${HOME}/openjdk{javaVersion}.
     * </p>
     */
    @ParameterizedTest
    @ValueSource(ints = {11, 17, 21, 25})
    void loadFromJava(int javaVersion) throws IOException {
        Path javaHome = Paths.get(
                Optional.ofNullable(System.getenv("JAVA_HOME_" + javaVersion))
                        .orElse(System.getProperty("user.home") + "/openjdk" + javaVersion));
        assumeTrue(Files.isDirectory(javaHome), "Couldn't find java" + javaVersion + " installation via env JAVA_HOME_" + javaVersion
                + " or in " + System.getProperty("user.home") + "/openjdk" + javaVersion);

        Path jrtfsPath = javaHome.resolve("lib/jrt-fs.jar");
        assertTrue(Files.isRegularFile(jrtfsPath), "java" + javaVersion + " installation is incomplete. " + jrtfsPath + " not found!");
        String classPath = jrtfsPath.toString();

        try (AuxClasspathLoader loader = new AuxClasspathLoader(javaVersion, classPath)) {
            assertTrue(loader.toString().contains("jrt-fs: " + javaHome));
            try (InputStream stream = loader.findResource("java/lang/Object.class")) {
                assertClassFile(stream, javaVersion);
            }

            // should not fail for resources without a package
            assertNull(loader.findResource("ClassInDefaultPackage.class"));

            // load module java.base
            try (InputStream stream = loader.findResource("java.base/module-info.class")) {
                assertClassFile(stream, javaVersion);
            }
        }
    }

    @Test
    void loadFromJavaSymbols() throws IOException {
        Path javaHome = Paths.get(System.getProperty("java.home"));
        Path jrtfsPath = javaHome.resolve("lib/jrt-fs.jar");
        // jrt-fs.jar must exist, as the maven build is running java 21+ (enforced)
        assertTrue(Files.exists(jrtfsPath), "Couldn't find jrt-fs.jar at " + jrtfsPath);
        Path ctSym = javaHome.resolve("lib/ct.sym");
        assertTrue(Files.exists(ctSym), "Couldn't find ct.sym at " + ctSym);
        int javaVersion = Integer.parseInt(System.getProperty("java.vm.specification.version"));

        assertCrossVersionSymbols(javaHome, javaVersion);
    }

    /**
     * The layout of ct.sym differs between the JDK versions, so test this not only with the current runtime.
     */
    @ParameterizedTest
    @ValueSource(ints = {11, 17, 21, 25})
    void loadFromJavaSymbolsOfOtherJdk(int javaVersion) throws IOException {
        Path javaHome = Paths.get(
                Optional.ofNullable(System.getenv("JAVA_HOME_" + javaVersion))
                        .orElse(System.getProperty("user.home") + "/openjdk" + javaVersion));
        assumeTrue(Files.isDirectory(javaHome), "Couldn't find java" + javaVersion + " installation via env JAVA_HOME_" + javaVersion
                + " or in " + System.getProperty("user.home") + "/openjdk" + javaVersion);

        assertCrossVersionSymbols(javaHome, javaVersion);
    }

    private void assertCrossVersionSymbols(Path javaHome, int javaVersion) throws IOException {
        String classPath = javaHome.resolve("lib/jrt-fs.jar").toString();

        try (AuxClasspathLoader loader = new AuxClasspathLoader(8, classPath)) {
            assertTrue(loader.toString().contains("jrt-fs: " + javaHome));
            assertTrue(loader.verifyJavaVersion());
            try (InputStream stream = loader.findResource("java/lang/Object.class")) {
                assertClassFile(stream, javaVersion);
            }
            assertFalse(isDeprecated(loader, "java/lang/Object.class", "finalize"), "finalize is not deprecated in Java 8");
            assertFalse(hasMethod(loader, "java/lang/String.class", "isBlank"), "String#isBlank was added in Java 11");
            assertNull(loader.findResource("does/not/Exist.class"));
            assertNull(loader.findResource("java/lang/Module.class"), "Module was added in Java 9");
            assertNull(loader.findResource("java/lang/Record.class"), "Record was added in Java 16");
            assertNull(loader.findResource("java/net/http/HttpClient.class"), "package java.net.http was added in Java 11");
            try (InputStream stream = loader.findResource("sun/misc/Unsafe.class")) {
                assertNotNull(stream, "sun.misc is not part of ct.sym for Java 8, but it exists");
            }
            try (InputStream stream = loader.findResource("java.base/module-info.class")) {
                assertNotNull(stream);
            }
        }

        try (AuxClasspathLoader loader = new AuxClasspathLoader(9, classPath)) {
            assertTrue(loader.verifyJavaVersion());
            try (InputStream stream = loader.findResource("java/lang/Object.class")) {
                assertClassFile(stream, javaVersion);
            }
            assertTrue(isDeprecated(loader, "java/lang/Object.class", "finalize"), "finalize is deprecated since Java 9");
            try (InputStream stream = loader.findResource("java/lang/Module.class")) {
                assertNotNull(stream, "Module was added in Java 9");
            }
        }
    }

    @Test
    void closeShouldCloseCtSym() throws IOException {
        String classPath = Paths.get(System.getProperty("java.home"), "lib", "jrt-fs.jar").toString();

        InputStream stream;
        try (AuxClasspathLoader loader = new AuxClasspathLoader(8, classPath)) {
            stream = loader.findResource("java/lang/Object.class");
            assertNotNull(stream);
        }
        // closing a zip file closes all input streams that were opened from it
        assertThrows(IOException.class, stream::read, "ct.sym is still open");
    }

    @Test
    void corruptCtSymShouldFallBackToPlatformClasses() throws IOException {
        // a copy of the current JDK, but with a corrupt ct.sym
        Path javaHome = Paths.get(System.getProperty("java.home"));
        Path fakeJavaHome = tempDir.resolve("jdk-with-corrupt-ct-sym");
        Path lib = Files.createDirectories(fakeJavaHome.resolve("lib"));
        try {
            Files.createSymbolicLink(lib.resolve("jrt-fs.jar"), javaHome.resolve("lib/jrt-fs.jar"));
            Files.createSymbolicLink(lib.resolve("modules"), javaHome.resolve("lib/modules"));
        } catch (IOException | UnsupportedOperationException e) {
            // e.g. under Windows without the required privilege
            assumeTrue(false, "Couldn't create symbolic links: " + e);
        }
        Files.copy(javaHome.resolve("release"), fakeJavaHome.resolve("release"));
        Files.write(lib.resolve("ct.sym"), "PK\003\004 Corrupt ZIP".getBytes(StandardCharsets.US_ASCII));

        try (AuxClasspathLoader loader = new AuxClasspathLoader(8, lib.resolve("jrt-fs.jar").toString())) {
            assertFalse(loader.verifyJavaVersion());
            assertTrue(hasMethod(loader, "java/lang/String.class", "isBlank"), "should fall back to the platform classes");
        }
    }

    @Test
    void javaVersionFromMalformedReleaseFile() throws IOException {
        Files.write(tempDir.resolve("release"), "JAVA_VERSION=\"\\uZZZZ\"\n".getBytes(StandardCharsets.US_ASCII));
        assertFalse(AuxClasspathLoader.javaVersionFromReleaseFile(tempDir).isPresent());
    }

    @Test
    void failureToCloseCtSymShouldAbortAndCloseJrtFilesystem() throws IOException {
        String classPath = Paths.get(System.getProperty("java.home"), "lib", "jrt-fs.jar").toString();
        List<FileSystem> jrtFilesystems = new ArrayList<>();
        // ct.sym doesn't contain any classes for the requested version, so it is closed again, which fails
        ZipFile ctSym = ctSymFailingOnClose();

        try (MockedStatic<FileSystems> ignored = captureJrtFilesystems(jrtFilesystems);
             MockedStatic<AuxClasspathLoader> loaderStatics = mockStatic(AuxClasspathLoader.class, CALLS_REAL_METHODS)) {
            loaderStatics.when(() -> AuxClasspathLoader.openCtSym(any())).thenReturn(ctSym);
            when(ctSym.stream()).thenAnswer(invocation -> Stream.empty());

            UncheckedIOException e = assertThrows(UncheckedIOException.class, () -> new AuxClasspathLoader(8, classPath));
            assertThat(e.getMessage(), containsString("ct.sym"));
            verify(ctSym).close();
            assertEquals(1, jrtFilesystems.size());
            assertFalse(jrtFilesystems.get(0).isOpen(), "jrt filesystem should be closed");
        }
    }

    @Test
    void failureToIndexCtSymShouldCloseCtSymAndJrtFilesystem() throws IOException {
        String classPath = Paths.get(System.getProperty("java.home"), "lib", "jrt-fs.jar").toString();
        List<FileSystem> jrtFilesystems = new ArrayList<>();
        ZipFile ctSym = ctSymFailingOnClose();
        IllegalStateException indexFailure = new IllegalStateException("index failed");

        try (MockedStatic<FileSystems> ignored = captureJrtFilesystems(jrtFilesystems);
             MockedStatic<AuxClasspathLoader> loaderStatics = mockStatic(AuxClasspathLoader.class, CALLS_REAL_METHODS)) {
            loaderStatics.when(() -> AuxClasspathLoader.openCtSym(any())).thenReturn(ctSym);
            when(ctSym.stream()).thenThrow(indexFailure);

            IllegalStateException e = assertThrows(IllegalStateException.class, () -> new AuxClasspathLoader(8, classPath));
            assertSame(indexFailure, e);
            verify(ctSym).close();
            assertThat(e.getSuppressed()[0].getMessage(), containsString("close failed"));
            assertEquals(1, jrtFilesystems.size());
            assertFalse(jrtFilesystems.get(0).isOpen(), "jrt filesystem should be closed");
        }
    }

    @Test
    void failureToCloseCtSymShouldStillCloseJrtFilesystem() throws IOException {
        String classPath = Paths.get(System.getProperty("java.home"), "lib", "jrt-fs.jar").toString();
        List<FileSystem> jrtFilesystems = new ArrayList<>();
        ZipFile ctSym = ctSymFailingOnClose();

        try (MockedStatic<FileSystems> ignored = captureJrtFilesystems(jrtFilesystems);
             MockedStatic<AuxClasspathLoader> loaderStatics = mockStatic(AuxClasspathLoader.class, CALLS_REAL_METHODS)) {
            loaderStatics.when(() -> AuxClasspathLoader.openCtSym(any())).thenReturn(ctSym);
            when(ctSym.stream()).thenAnswer(invocation -> Stream.of(new ZipEntry("87/java.base/java/lang/Object.sig")));

            AuxClasspathLoader loader = new AuxClasspathLoader(8, classPath);
            assertTrue(loader.verifyJavaVersion(), "ct.sym should be used");
            assertEquals(1, jrtFilesystems.size());

            IOException e = assertThrows(IOException.class, loader::close);
            assertThat(e.getCause().getMessage(), containsString("close failed"));
            assertFalse(jrtFilesystems.get(0).isOpen(), "jrt filesystem should be closed");
        }
    }

    private static ZipFile ctSymFailingOnClose() throws IOException {
        ZipFile ctSym = mock(ZipFile.class);
        doThrow(new IOException("close failed")).when(ctSym).close();
        return ctSym;
    }

    /**
     * Collects all filesystems, that are created by the AuxClasspathLoader. The real filesystems are created.
     */
    private static MockedStatic<FileSystems> captureJrtFilesystems(List<FileSystem> jrtFilesystems) {
        MockedStatic<FileSystems> fileSystems = mockStatic(FileSystems.class, CALLS_REAL_METHODS);
        fileSystems.when(() -> FileSystems.newFileSystem(any(URI.class), anyMap(), any(ClassLoader.class)))
                .thenAnswer(invocation -> {
                    FileSystem fileSystem = (FileSystem) invocation.callRealMethod();
                    jrtFilesystems.add(fileSystem);
                    return fileSystem;
                });
        return fileSystems;
    }

    @Test
    @SuppressWarnings("PMD.CloseResource") // closed via disableReuse
    void createShouldUseCache() throws IOException {
        String lib1 = createLib1().toString();

        AuxClasspathLoader.enableReuse(5);
        try {
            AuxClasspathLoader loader = AuxClasspathLoader.create(8, lib1);
            assertSame(loader, AuxClasspathLoader.create(8, lib1));
            assertNotSame(loader, AuxClasspathLoader.create(9, lib1), "different java version");

            loader.close();
            loader.close();
            assertResource(loader, "my/package/MyClass.class", "my.package.MyClass in lib1.jar");
            assertSame(loader, AuxClasspathLoader.create(8, lib1), "should still be cached after close");

            AuxClasspathLoader.disableReuse();
            assertClosed(loader); // even if it is in use
        } finally {
            AuxClasspathLoader.disableReuse();
        }
    }

    @Test
    @SuppressWarnings("PMD.CloseResource") // closed explicitly to test the eviction
    void evictionShouldNotCloseLoaderInUse() throws IOException {
        String lib1 = createLib1().toString();
        String lib2 = createLib2().toString();

        AuxClasspathLoader.enableReuse(1);
        try {
            AuxClasspathLoader inUse = AuxClasspathLoader.create(0, lib1);
            assertSame(inUse, AuxClasspathLoader.create(0, lib1)); // second user

            AuxClasspathLoader unused = AuxClasspathLoader.create(0, lib2); // evicts "inUse"
            unused.close();
            assertResource(inUse, "my/package/MyClass.class", "my.package.MyClass in lib1.jar");
            inUse.close();
            assertResource(inUse, "my/package/MyClass.class", "my.package.MyClass in lib1.jar");
            inUse.close();
            assertClosed(inUse);

            assertNotSame(inUse, AuxClasspathLoader.create(0, lib1)); // evicts "unused"
            assertClosed(unused);
        } finally {
            AuxClasspathLoader.disableReuse();
        }
    }

    private static void assertClosed(AuxClasspathLoader loader) {
        assertThrows(IllegalStateException.class, () -> loader.findResource("my/package/MyClass.class"));
    }

    @Test
    void indexCtSymWithoutModules() throws IOException {
        // layout of JDK 11
        Path ctSym = createZip("ct.sym", "META-INF/", "META-INF/MANIFEST.MF", "B/system-modules",
                "876/java/lang/Object.sig", "9A/java/lang/Object.sig", "9A/java/lang/Module.sig",
                "9-modules/java.base/module-info.sig");

        try (ZipFile zip = new ZipFile(ctSym.toFile())) {
            assertEquals(Collections.singletonMap("java/lang/Object.class", "876/java/lang/Object.sig"),
                    AuxClasspathLoader.indexCtSym(zip, 8));
            Map<String, String> java9 = new HashMap<>();
            java9.put("java/lang/Object.class", "9A/java/lang/Object.sig");
            java9.put("java/lang/Module.class", "9A/java/lang/Module.sig");
            assertEquals(java9, AuxClasspathLoader.indexCtSym(zip, 9));
            // 10 = A, 22 = M: must not match META-INF
            assertEquals(java9, AuxClasspathLoader.indexCtSym(zip, 10));
            assertEquals(Collections.emptyMap(), AuxClasspathLoader.indexCtSym(zip, 22));
        }
    }

    @Test
    void indexCtSymWithModules() throws IOException {
        // layout of JDK 12+
        Path ctSym = createZip("ct.sym", "H/", "H/system-modules", "87/java.base/java/lang/Object.sig",
                "9A/java.base/java/lang/Object.sig", "9/java.base/module-info.sig");

        try (ZipFile zip = new ZipFile(ctSym.toFile())) {
            assertEquals(Collections.singletonMap("java/lang/Object.class", "87/java.base/java/lang/Object.sig"),
                    AuxClasspathLoader.indexCtSym(zip, 8));
            assertEquals(Collections.singletonMap("java/lang/Object.class", "9A/java.base/java/lang/Object.sig"),
                    AuxClasspathLoader.indexCtSym(zip, 9));
            assertEquals(Collections.emptyMap(), AuxClasspathLoader.indexCtSym(zip, 17));
        }
    }

    @Test
    void javaVersionNotSupportedByCtSym() throws Exception {
        // the maven build is running java 21+ (enforced), which doesn't support Java 7 anymore
        String classPath = Paths.get(System.getProperty("java.home"), "lib", "jrt-fs.jar").toString();

        String log = tapSystemErr(() -> {
            try (AuxClasspathLoader loader = new AuxClasspathLoader(7, classPath)) {
                assertFalse(loader.verifyJavaVersion());
                // falls back to the classes of the platform
                assertTrue(hasMethod(loader, "java/lang/String.class", "isBlank"));
            }
        });
        assertThat("callers should warn after using verifyJavaVersion", log, emptyString());
    }

    @Test
    void verifyJavaVersionWithRtJar() throws IOException {
        String rtJar = createRtJar("1.8").toString();

        try (AuxClasspathLoader loader = new AuxClasspathLoader(8, rtJar)) {
            assertTrue(loader.verifyJavaVersion());
        }
        try (AuxClasspathLoader loader = new AuxClasspathLoader(17, rtJar)) {
            assertFalse(loader.verifyJavaVersion());
        }
        try (AuxClasspathLoader loader = new AuxClasspathLoader(0, rtJar)) {
            assertTrue(loader.verifyJavaVersion(), "requested version is unknown");
        }
    }

    @Test
    void verifyJavaVersionWithUnknownPlatform() throws IOException {
        try (AuxClasspathLoader loader = new AuxClasspathLoader(8, createRtJar(null).toString())) {
            assertTrue(loader.verifyJavaVersion(), "rt.jar without version");
        }
        try (AuxClasspathLoader loader = new AuxClasspathLoader(8, createLib1().toString())) {
            assertTrue(loader.verifyJavaVersion(), "no platform classpath");
        }
    }

    private Path createRtJar(@Nullable String specificationVersion) throws IOException {
        Path rtJar = Files.createDirectories(tempDir.resolve("jre/lib")).resolve("rt.jar");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(rtJar))) {
            if (specificationVersion != null) {
                writeEntry(zip, "META-INF/MANIFEST.MF",
                        "Manifest-Version: 1.0\r\nSpecification-Version: " + specificationVersion + "\r\n\r\n");
            }
            writeEntry(zip, "java/lang/Object.class", "java.lang.Object in rt.jar");
        }
        return rtJar;
    }

    private Path createZip(String name, String... entries) throws IOException {
        Path file = tempDir.resolve(name);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (String entry : entries) {
                writeEntry(zip, entry, "");
            }
        }
        return file;
    }

    private static boolean hasMethod(AuxClasspathLoader loader, String resource, String methodName) throws IOException {
        AtomicBoolean found = new AtomicBoolean(false);
        visitMethods(loader, resource, methodName, new MethodVisitor(Opcodes.ASM9) {
            @Override
            public void visitEnd() {
                found.set(true);
            }
        });
        return found.get();
    }

    private static boolean isDeprecated(AuxClasspathLoader loader, String resource, String methodName) throws IOException {
        AtomicBoolean found = new AtomicBoolean(false);
        visitMethods(loader, resource, methodName, new MethodVisitor(Opcodes.ASM9) {
            @Override
            public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                if ("Ljava/lang/Deprecated;".equals(descriptor)) {
                    found.set(true);
                }
                return null;
            }
        });
        return found.get();
    }

    private static void visitMethods(AuxClasspathLoader loader, String resource, String methodName, MethodVisitor visitor) throws IOException {
        try (InputStream stream = loader.findResource(resource)) {
            assertNotNull(stream);
            new ClassReader(stream).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                    return methodName.equals(name) ? visitor : null;
                }
            }, ClassReader.SKIP_CODE);
        }
    }

    /**
     * Early indicator, if the ct.sym file is missing at some point.
     * @param javaVersion
     */
    @ParameterizedTest
    @ValueSource(ints = {11, 17, 21, 25})
    void checkThatCtSymIsExisting(int javaVersion) {
        Path javaHome = Paths.get(
                Optional.ofNullable(System.getenv("JAVA_HOME_" + javaVersion))
                        .orElse(System.getProperty("user.home") + "/openjdk" + javaVersion));
        assumeTrue(Files.isDirectory(javaHome), "Couldn't find java" + javaVersion + " installation via env JAVA_HOME_" + javaVersion
            + " or in " + System.getProperty("user.home") + "/openjdk" + javaVersion);

        Path jrtfsPath = javaHome.resolve("lib/jrt-fs.jar");
        assertTrue(Files.isRegularFile(jrtfsPath), "java" + javaVersion + " installation is incomplete. " + jrtfsPath + " not found!");

        Path ctSymPath = javaHome.resolve("lib/ct.sym");
        assertTrue(Files.isRegularFile(ctSymPath), "java" + javaVersion + " installation is incomplete. " + ctSymPath + " not found!");
    }

    private void assertClassFile(InputStream inputStream, int javaVersion) throws IOException {
        assertNotNull(inputStream);
        try (DataInputStream data = new DataInputStream(inputStream)) {
            int magicNumber = data.readInt();
            assertEquals(0xcafebabe, magicNumber);
            data.readUnsignedShort(); // minorVersion
            int majorVersion = data.readUnsignedShort();
            assertEquals(44 + javaVersion, majorVersion);
        }
    }

    private Path createLib1() throws IOException {
        Path lib1 = tempDir.resolve("lib1.jar");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(lib1))) {
            writeEntry(zip, "my/package/MyClass.class", "my.package.MyClass in lib1.jar");
            writeEntry(zip, "my/other/package/Other.class", "my.other.package.Other in lib1.jar");
        }
        return lib1;
    }

    private Path createLib2() throws IOException {
        Path lib2 = tempDir.resolve("lib2.jar");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(lib2))) {
            writeEntry(zip, "my/package/MyClass.class", "my.package.MyClass in lib2.jar");
            writeEntry(zip, "my/package/Other.class", "my.package.Other in lib2.jar");
        }
        return lib2;
    }

    private static void writeEntry(ZipOutputStream zip, String name, String content) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        zip.putNextEntry(entry);
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private Path createClassesDir() throws IOException {
        Path classesDir = Files.createDirectory(tempDir.resolve("classes"));
        Path resource1 = Files.createDirectories(classesDir.resolve("my/package")).resolve("MyClass.class");
        Files.write(resource1, "my.package.MyClass in classes".getBytes(StandardCharsets.UTF_8));
        Path resource2 = classesDir.resolve("OtherResource.class");
        Files.write(resource2, "OtherResource in classes".getBytes(StandardCharsets.UTF_8));
        return classesDir;
    }

    private static void assertResource(AuxClasspathLoader classpathLoader, String name, String expectedContent) throws IOException {
        try (InputStream resource = classpathLoader.findResource(name)) {
            assertNotNull(resource);
            Assertions.assertEquals(expectedContent, IOUtils.toString(resource, StandardCharsets.UTF_8));
        }
    }
}
