/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ModuleVisitor;
import org.objectweb.asm.Opcodes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.sourceforge.pmd.annotation.Experimental;
import net.sourceforge.pmd.annotation.InternalApi;
import net.sourceforge.pmd.internal.util.IOUtil;
import net.sourceforge.pmd.util.internal.AuxClasspathUtil;
import net.sourceforge.pmd.util.log.internal.LogUtil;

/**
 * This class allows to load resources from a given classpath. Unlike a real classloader
 * like {@link URLClassLoader}, the Jar files on the classpath are not opened with JarFile and
 * their signature is not verified which saves memory. The Jar files are opened directly
 * with {@link ZipFile}. Regular files that are not valid zip archives are ignored
 * with a warning, so a native library on the classpath does not abort analysis.
 *
 * <p>This classpath loader also supports loading platform classes (e.g. {@code java.lang}) from
 * the jrt-fs filesystem. All zip files and the jrt-fs are kept open, until this classpath loader
 * is closed.</p>
 *
 * <p>Since 7.31.0 it also supports loading cross-version symbols from {@code ct.sym}
 * from the JDK installation. This allows to use e.g. JDK 25 to correctly analyze
 * Java 8 code, as long as JDK 25 supports cross-version compilation for Java 8
 * using {@code --release} flag. This is only supported with JDK 11+. Classes, that have been
 * added to the Java API after the requested version, are not found in that case.</p>
 *
 * <p>To create a new instance, use {@link #create(int, String)}. Because verifying the classpath and
 * opening the platform classloader via the jrt-fs filesystem is expensive, it supports a simple
 * caching mechanism. See {@link #enableReuse(int)} and {@link #disableReuse()}.</p>
 *
 * <p>To load resources, use {@link #findResource(String)}.</p>
 *
 * <p>This class is usually not used directly for calling PMD but rather by language implementations
 * such as Java. The auxClasspath should be configured
 * via {@link net.sourceforge.pmd.PMDConfiguration#setAuxClasspath(String)}</p>
 *
 * @since 7.27.0
 * @experimental Replacement for {@link net.sourceforge.pmd.internal.util.ClasspathClassLoader}.
 */
@Experimental
public class AuxClasspathLoader implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(AuxClasspathLoader.class);

    private static final String MODULE_INFO_SUFFIX = "module-info.class";
    private static final String MODULE_INFO_SUFFIX_SLASH = "/" + MODULE_INFO_SUFFIX;

    private static final Pattern CT_SYM_VERSIONS = Pattern.compile("[0-9A-Z]+");
    /** Major version in the property JAVA_VERSION of the release file, e.g. {@code "1.8.0_392"} or {@code "21.0.1"}. */
    private static final Pattern RELEASE_FILE_MAJOR_VERSION = Pattern.compile("^\"?(?:1\\.)?(\\d+)");

    private static final Object LOCK = new Object();
    private static @GuardedBy("LOCK") Map<String, AuxClasspathLoader> cache;

    private final AtomicBoolean closeRequested = new AtomicBoolean(false);
    private final int majorJavaVersion;
    /** Number of callers that got this instance via the cache and didn't close it yet. */
    private @GuardedBy("LOCK") int users;

    private static final class Entry {
        private final Path path;
        private final boolean isFile;

        private Entry(Path path, boolean isFile) {
            this.path = path;
            this.isFile = isFile;
        }

        private static Entry create(Path path) {
            if (Files.isRegularFile(path)) {
                return new Entry(path, true);
            } else if (Files.isDirectory(path)) {
                return new Entry(path, false);
            }
            throw new IllegalArgumentException("Path '" + path + "' does not exist");
        }

        public Path getPath() {
            return path;
        }

        public boolean isFile() {
            return isFile;
        }

        @Override
        public boolean equals(Object o) {
            if (o == null || getClass() != o.getClass()) {
                return false;
            }
            Entry entry = (Entry) o;
            return isFile == entry.isFile && Objects.equals(path, entry.path);
        }

        @Override
        public int hashCode() {
            return Objects.hash(path, isFile);
        }

        @Override
        public String toString() {
            return path.toString();
        }
    }

    /**
     * The classes of the requested Java version in {@code ct.sym} of the Java platform.
     * See {@link #indexCtSym(ZipFile, int)}.
     */
    private static final class CtSym {
        /** {@code ct.sym} is not used, e.g. because the Java platform on the auxClasspath already has the requested version. */
        static final CtSym NONE = new CtSym(null, Collections.emptyMap());

        private final @Nullable ZipFile zip;
        /** Maps e.g. {@code java/lang/Object.class} to the entry in {@link #zip}. */
        private final Map<String, String> entries;
        /** All packages of {@link #entries}, e.g. {@code java/lang}. */
        private final Set<String> packages;

        CtSym(@Nullable ZipFile zip, Map<String, String> entries) {
            this.zip = zip;
            this.entries = entries;
            this.packages = entries.keySet().stream()
                    .map(AuxClasspathLoader::getPackageName)
                    .collect(Collectors.toSet());
        }

        boolean isUsed() {
            return zip != null;
        }

        /**
         * @param name e.g. {@code java/lang/Object.class}
         * @return {@code null}, if {@code ct.sym} doesn't contain the class
         */
        @Nullable InputStream findClass(String name) {
            String entry = entries.get(name);
            if (entry == null || zip == null) {
                return null;
            }
            try {
                return zip.getInputStream(zip.getEntry(entry));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /**
         * Whether we can rely on {@code ct.sym} to contain all accessible classes of the given package. In that case,
         * a missing class doesn't exist in the requested Java version.
         *
         * <p>Some packages are not part of {@code ct.sym}, although they exist in the requested Java version. These are
         * internal packages, but also e.g. {@code sun.misc} or {@code javax.smartcardio} for Java 8. If a package is
         * completely missing, we only know for {@code java.*}, that it really doesn't exist.</p>
         *
         * @param packageName e.g. {@code java/lang}
         */
        boolean coversPackage(String packageName) {
            return isUsed() && (packages.contains(packageName) || packageName.startsWith("java/"));
        }
    }

    // TODO: PMD 8: Consider PmdReporter, see also #3816
    private final LogUtil.WarnOrDebugLogger warnOrDebugLogger;
    private final List<Entry> auxClasspath;
    private final @GuardedBy("this") Map<Path, ZipFile> zipFiles = new HashMap<>();
    private final @GuardedBy("this") Set<Path> invalidArchives = new HashSet<>();

    private final String javaHome;
    private final FileSystem fileSystem;
    private final Map<String, Set<String>> packagesDirsToModules;
    /** Major version of the Java platform on the auxClasspath. Empty, if there is none or if it is unknown. */
    private final OptionalInt platformJavaVersion;
    /** The classes of the requested Java version, if they are loaded from {@code ct.sym}. */
    private final CtSym ctSym;

    // this is lazily initialized on first query of a module-info.class
    // Note: access to this field is not synchronized. It might therefore happen, that this field is still null,
    // while a different thread is currently calculating the map. The current thread would then also calculate
    // unnecessarily this map again. Since both calculations only depend on the auxClasspath and we make the
    // assumption, that the auxClasspath content on disk is stable (the actual files are not modified during
    // PMD execution), both calculation result in the same map. The last assignment to the field wins.
    // The resulting map is not modifiable and doesn't need extra synchronization.
    private Map<String, ZipFile> moduleNameToZipFile;

    AuxClasspathLoader(int majorJavaVersion, String rawAuxClasspath) {
        this(majorJavaVersion, rawAuxClasspath, LogUtil.createWarnOrDebugLogger(true, ""));
    }

    AuxClasspathLoader(int majorJavaVersion, String rawAuxClasspath, LogUtil.WarnOrDebugLogger warnOrDebugLogger) {
        LOG.debug("Creating new AuxClasspathLoader for {} (Java {})", rawAuxClasspath, majorJavaVersion);
        this.warnOrDebugLogger = Objects.requireNonNull(warnOrDebugLogger);
        this.majorJavaVersion = majorJavaVersion;
        this.auxClasspath = expandAuxClasspath(rawAuxClasspath);

        List<Path> jrtJars = new ArrayList<>();
        Iterator<Entry> iterator = auxClasspath.iterator();
        while (iterator.hasNext()) {
            Path filePath = iterator.next().getPath().toAbsolutePath();
            if (filePath.endsWith(Paths.get("lib", "jrt-fs.jar"))) {
                jrtJars.add(filePath);
                // don't add jrt-fs.jar to the normal aux classpath
                iterator.remove();
            }
        }

        if (jrtJars.isEmpty()) {
            // no jrt filesystem
            javaHome = null;
            fileSystem = null;
            packagesDirsToModules = null;
            platformJavaVersion = determineJavaVersionFromRtJar(auxClasspath);
            ctSym = CtSym.NONE;
        } else if (jrtJars.size() == 1) {
            Path jrtJarPath = jrtJars.get(0);
            javaHome = jrtJarPath.getParent().getParent().toString();
            fileSystem = initializeJrtFilesystem(javaHome, jrtJarPath);
            try {
                packagesDirsToModules = Collections.unmodifiableMap(initializePackagesDirsToModules());
                platformJavaVersion = determineJavaVersion(Paths.get(javaHome));
                ctSym = resolveCtSym();
            } catch (RuntimeException e) {
                // this instance is not created, so nobody can close the jrt filesystem later
                Exception closeFailure = IOUtil.closeAll(jrtFilesystemResources(fileSystem));
                if (closeFailure != null) {
                    e.addSuppressed(closeFailure);
                }
                throw e;
            }
        } else {
            throw new IllegalStateException("Multiple jrt-fs.jar files on the auxClasspath: " + jrtJars);
        }
    }

    // Note: If the requested Java version is not supported, the reason is only logged at debug level.
    // Callers should use #verifyJavaVersion and issue a warning.
    private CtSym resolveCtSym() {
        if (majorJavaVersion <= 0) {
            LOG.debug("Required Java version is not known");
            return CtSym.NONE;
        }

        if (!platformJavaVersion.isPresent()) {
            LOG.debug("Could not determine the Java version of {}", javaHome);
            return CtSym.NONE;
        }

        int nativeMajorJavaVersion = platformJavaVersion.getAsInt();
        if (nativeMajorJavaVersion == majorJavaVersion) {
            LOG.debug("Exact match for Java Version: {} (javaHome: {})", nativeMajorJavaVersion, javaHome);
            // we don't need ct.sym
            return CtSym.NONE;
        }

        if (nativeMajorJavaVersion < 9) {
            LOG.debug("Provided Java Platform {} doesn't provide ct.sym, which is only available for Java 9+ (javaHome: {})",
                    nativeMajorJavaVersion, javaHome);
            return CtSym.NONE;
        }

        if (nativeMajorJavaVersion < majorJavaVersion) {
            LOG.debug("Provided Java Platform {} is too old to support Java {} (javaHome: {})",
                    nativeMajorJavaVersion, majorJavaVersion, javaHome);
            return CtSym.NONE;
        }

        Path ctSymPath = Paths.get(javaHome, "lib", "ct.sym");
        if (!Files.isRegularFile(ctSymPath)) {
            LOG.debug("Provided Java Platform {} in javaHome {} doesn't contain ct.sym to support Java {}",
                    nativeMajorJavaVersion, javaHome, majorJavaVersion);
            return CtSym.NONE;
        }

        ZipFile zipFile;
        try {
            zipFile = openCtSym(ctSymPath);
        } catch (IOException e) {
            // e.g. a corrupt ct.sym. Then the platform classes are used, like without ct.sym.
            LOG.debug("Could not open {}", ctSymPath, e);
            return CtSym.NONE;
        }

        Map<String, String> entries;
        try {
            entries = indexCtSym(zipFile, majorJavaVersion);
        } catch (RuntimeException e) {
            try {
                zipFile.close();
            } catch (IOException closeFailure) {
                e.addSuppressed(closeFailure);
            }
            throw e;
        }
        if (!entries.isEmpty()) {
            LOG.debug("Using {} from Java {} which supports Java {}", ctSymPath, nativeMajorJavaVersion, majorJavaVersion);
            return new CtSym(zipFile, entries);
        }

        LOG.debug("Java version {} is not supported by {}", majorJavaVersion, javaHome);
        try {
            zipFile.close();
        } catch (IOException e) {
            // Unlike a corrupt ct.sym, this is unexpected. Don't continue silently.
            throw new UncheckedIOException("Could not close " + ctSymPath, e);
        }
        return CtSym.NONE;
    }

    // package-private, so that tests can replace it
    static ZipFile openCtSym(Path ctSymPath) throws IOException {
        return new ZipFile(ctSymPath.toFile());
    }

    /**
     * The resources of the jrt filesystem, that need to be closed: the filesystem itself and the classloader,
     * that jrt created to load the JrtFileSystemProvider class out of the jrt-fs.jar.
     */
    private static List<AutoCloseable> jrtFilesystemResources(FileSystem jrtFilesystem) {
        List<AutoCloseable> resources = new ArrayList<>();
        resources.add(jrtFilesystem);
        ClassLoader classLoader = jrtFilesystem.getClass().getClassLoader();
        if (classLoader instanceof URLClassLoader) {
            resources.add((URLClassLoader) classLoader);
        }
        return resources;
    }

    /**
     * Finds all classes in {@code ct.sym}, that are available for the given Java version.
     *
     * <p>The first directory of an entry lists all Java versions the entry is valid for, one character
     * per version, e.g. "9A" means Java 9 and 10. Since JDK 12, it is followed by the module name:</p>
     * <ul>
     *     <li>JDK 11: {@code 876/java/lang/Object.sig}</li>
     *     <li>JDK 12+: {@code 87/java.base/java/lang/Object.sig}</li>
     * </ul>
     *
     * <p>Other entries, such as {@code META-INF/MANIFEST.MF}, {@code H/system-modules} or
     * the module descriptors, are ignored.</p>
     *
     * @return map from class file name (e.g. {@code java/lang/Object.class}) to the name of the zip entry
     */
    static Map<String, String> indexCtSym(ZipFile ctSym, int majorJavaVersion) {
        final char versionChar = Character.toUpperCase(Character.forDigit(majorJavaVersion, 36));
        final String extension = ".sig";

        Map<String, String> result = new HashMap<>();
        ctSym.stream().map(ZipEntry::getName).forEach(entryName -> {
            int versionsEnd = entryName.indexOf('/');
            if (versionsEnd < 0 || !entryName.endsWith(extension) || entryName.endsWith("/module-info.sig")) {
                return;
            }
            String versions = entryName.substring(0, versionsEnd);
            if (versions.indexOf(versionChar) < 0 || !CT_SYM_VERSIONS.matcher(versions).matches()) {
                return;
            }

            int classStart = versionsEnd + 1;
            int nextSlash = entryName.indexOf('/', classStart);
            // The names of all JDK modules contain a dot, while a package directory never does.
            // We can ignore the module, as a package can be contained in only one module.
            if (nextSlash >= 0 && entryName.substring(classStart, nextSlash).indexOf('.') >= 0) {
                classStart = nextSlash + 1;
            }
            String className = entryName.substring(classStart, entryName.length() - extension.length());
            result.put(className + ".class", entryName);
        });
        return result;
    }

    private static OptionalInt determineJavaVersionFromRtJar(List<Entry> auxClasspath) {
        return auxClasspath.stream()
                .map(entry -> entry.getPath().toAbsolutePath())
                .filter(path -> path.endsWith(Paths.get("lib", "rt.jar")))
                .findFirst()
                .map(path -> determineJavaVersion(path.getParent().getParent()))
                .orElse(OptionalInt.empty());
    }

    private static OptionalInt determineJavaVersion(Path javaHome) {
        OptionalInt version = javaVersionFromReleaseFile(javaHome);
        return version.isPresent() ? version : javaVersionFromJar(javaHome);
    }

    static OptionalInt javaVersionFromReleaseFile(Path javaHome) {
        Path release = javaHome.resolve("release");
        if (!Files.isRegularFile(release)) {
            return OptionalInt.empty();
        }

        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(release)) {
            props.load(reader);
        } catch (IOException | IllegalArgumentException e) {
            // IllegalArgumentException is thrown for a malformed unicode escape in the file.
            // The version is then determined from the jar file, see #determineJavaVersion
            LOG.debug("Could not read {}", release, e);
            return OptionalInt.empty();
        }

        String javaVersion = props.getProperty("JAVA_VERSION");
        if (javaVersion == null) {
            return OptionalInt.empty();
        }
        Matcher matcher = RELEASE_FILE_MAJOR_VERSION.matcher(javaVersion);
        return matcher.find()
                ? OptionalInt.of(Integer.parseInt(matcher.group(1)))
                : OptionalInt.empty();
    }

    static OptionalInt javaVersionFromJar(Path javaHome) {
        Path jarFile = javaHome.resolve("lib/jrt-fs.jar");
        if (!Files.isRegularFile(jarFile)) {
            jarFile = javaHome.resolve("lib/rt.jar");
        }
        if (!Files.isRegularFile(jarFile)) {
            jarFile = javaHome.resolve("jre/lib/rt.jar");
        }
        if (!Files.isRegularFile(jarFile)) {
            return OptionalInt.empty();
        }
        try (JarFile jar = new JarFile(jarFile.toFile())) {
            Manifest manifest = jar.getManifest();
            String version = manifest == null ? null : manifest.getMainAttributes().getValue("Specification-Version");
            if (version == null) {
                return OptionalInt.empty();
            }
            return OptionalInt.of(Integer.parseInt(version.startsWith("1.") ? version.substring(2) : version));
        } catch (IOException | NumberFormatException e) {
            // e.g. a corrupt archive. This is reported when searching for classes, see #openJarFile
            LOG.debug("Could not determine Java version from {}", jarFile, e);
            return OptionalInt.empty();
        }
    }

    /**
     * Checks whether the Java platform on the auxClasspath provides the classes of the requested Java version.
     *
     * @return {@code false}, if the Java platform is known to be the wrong version. {@code true}, if it is
     *         correct or if this can't be verified, because either the requested version or the version of
     *         the platform is not known.
     * @since 7.31.0
     * @experimental See class level comment.
     */
    @Experimental
    public boolean verifyJavaVersion() {
        if (majorJavaVersion <= 0 || !platformJavaVersion.isPresent()) {
            // can't verify
            return true;
        }

        // either the java version matches exactly or we found a valid ct.sym in javaHome.
        // in any other cases, either the platformJavaVersion is too old to support
        // majorJavaVersion or the ct.sym file doesn't contain majorJavaVersion anymore
        // or doesn't exist at all.
        return platformJavaVersion.getAsInt() == majorJavaVersion || ctSym.isUsed();
    }

    /**
     * @deprecated Since 7.31.0. Use {@link #create(int, String)} instead.
     */
    @Deprecated
    public static AuxClasspathLoader create(String rawAuxClasspath) {
        return create(0, rawAuxClasspath, LogUtil.createWarnOrDebugLogger(true, ""));
    }

    /**
     * @param majorJavaVersion Used to verify, that the Java platform is the correct, expected Java version.
     *                         If possible, this version is used to load cross-version symbols for the correct
     *                         Java version from the JDK installation.
     * @param rawAuxClasspath The classpath including Java platform
     * @since 7.31.0
     * @experimental Verifies Java version and supports loading cross-version symbols.
     */
    @Experimental
    public static AuxClasspathLoader create(int majorJavaVersion, String rawAuxClasspath) {
        return create(majorJavaVersion, rawAuxClasspath, LogUtil.createWarnOrDebugLogger(true, ""));
    }

    /**
     * @since 7.28.0
     * @internalApi None of this is published API, and compatibility can be broken anytime! Use this only at your own risk.
     */
    @InternalApi // LogUtil.WarnOrDebugLogger is internal...
    public static AuxClasspathLoader create(int majorJavaVersion, String rawAuxClasspath, LogUtil.WarnOrDebugLogger warnOrDebugLogger) {
        synchronized (LOCK) {
            if (cache == null) {
                return new AuxClasspathLoader(majorJavaVersion, rawAuxClasspath, warnOrDebugLogger);
            }

            final String cacheKey = majorJavaVersion + ":" + rawAuxClasspath;
            AuxClasspathLoader cachedAuxClasspathLoader = cache.get(cacheKey);
            if (cachedAuxClasspathLoader != null) {
                LOG.debug("Reusing previously cached AuxClasspathLoader");
                cachedAuxClasspathLoader.users++;
                return cachedAuxClasspathLoader;
            }

            LOG.debug("Creating new AuxClasspathLoader");
            AuxClasspathLoader newAuxClasspathLoader = new AuxClasspathLoader(majorJavaVersion, rawAuxClasspath, warnOrDebugLogger);
            newAuxClasspathLoader.users++;
            cache.put(cacheKey, newAuxClasspathLoader);
            return newAuxClasspathLoader;
        }
    }

    /**
     * Enables caching of AuxClasspathLoader instances. This is useful for unit tests or IDE plugins,
     * when PMD is executed multiple times within one JVM instance.
     *
     * <p>Every instance created while caching is enabled must be closed exactly once by each caller of
     * {@link #create(int, String)}. An evicted instance that is still in use stays open until its last
     * user closes it.</p>
     *
     * @param count Maximum number of instances to be cached. The oldest instances are
     *              evicted first.
     *
     * @see #disableReuse()
     * @since 7.27.0
     * @experimental
     */
    @Experimental
    public static void enableReuse(int count) {
        if (count < 1) {
            throw new IllegalArgumentException("count must be >= 1");
        }

        synchronized (LOCK) {
            if (cache == null) {
                cache = new LinkedHashMap<String, AuxClasspathLoader>() {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<String, AuxClasspathLoader> eldest) {
                        boolean remove = size() > count;
                        if (remove) {
                            this.remove(eldest.getKey());
                            if (eldest.getValue().users > 0) {
                                LOG.debug("Evicted AuxClasspathLoader is still in use, it is closed later");
                                return false;
                            }
                            try {
                                eldest.getValue().close();
                            } catch (IOException e) {
                                throw new UncheckedIOException(e);
                            }
                        }
                        return false;
                    }
                };
            }
        }
    }

    /**
     * If {@link #enableReuse(int)} is used, then this method can be used to explicitly
     * close the cached auxiliary classpath classloaders.
     *
     * <p>Call this only, when it is known, that PMD is not currently
     * executing (e.g. PmdAnalysis is finished).</p>
     *
     * @since 7.27.0
     * @experimental
     */
    @Experimental
    public static void disableReuse() {
        synchronized (LOCK) {
            if (cache == null) {
                return;
            }

            List<AuxClasspathLoader> toBeClosed = new ArrayList<>(cache.values());
            cache = null; // disable reuse, make sure, we actually close (see #close())
            toBeClosed.forEach(loader -> loader.users = 0);
            try {
                IOUtil.ensureClosed(toBeClosed, null);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    private List<Entry> expandAuxClasspath(String classpath) {
        if (classpath == null) {
            return Collections.emptyList();
        }

        List<Path> paths = AuxClasspathUtil.expandClasspath(classpath);
        return paths.stream()
                        .filter(path -> {
                            boolean exists = Files.exists(path);
                            if (!exists) {
                                LOG.warn("Ignoring not existing auxClasspath entry '{}'", path);
                            }
                            return exists;
                        })
                        .map(Entry::create)
                        .collect(Collectors.toList());
    }

    /**
     * Initializes a Java Runtime Filesystem that will be used to load class files.
     * This allows end users to provide in the aux classpath another Java Runtime version
     * than the one used for executing PMD.
     *
     * @param filePath path to the file "lib/jrt-fs.jar" inside the java installation directory.
     * @see <a href="https://openjdk.org/jeps/220">JEP 220: Modular Run-Time Images</a>
     */
    private FileSystem initializeJrtFilesystem(String javaHome, Path filePath) {
        try {
            LOG.debug("Detected Java Runtime Filesystem Provider in {}", filePath);

            if (fileSystem != null) {
                throw new IllegalStateException("There is already a jrt filesystem. Do you have multiple jrt-fs.jar files on the classpath?");
            }

            if (filePath.getNameCount() < 2) {
                throw new IllegalArgumentException("Can't determine java home from " + filePath + " - please provide a complete path.");
            }

            if (!filePath.getParent().getParent().toString().equals(javaHome)) {
                throw new IllegalArgumentException("Invalid javaHome/jrt-fs.jar file combination. JavaHome=" + javaHome + " jrt-fs.jar=" + filePath);
            }

            try (URLClassLoader loader = new URLClassLoader(new URL[]{filePath.toUri().toURL()})) {
                Map<String, String> env = new HashMap<>();
                // note: providing java.home here is crucial, so that the correct runtime image is loaded.
                // the class loader is only used to provide an implementation of JrtFileSystemProvider, if the current
                // Java runtime doesn't provide one (e.g. if running in Java 8).
                env.put("java.home", javaHome);
                LOG.debug("Creating jrt-fs with env {}", env);
                return FileSystems.newFileSystem(URI.create("jrt:/"), env, loader);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Map<String, Set<String>> initializePackagesDirsToModules() {
        try {
            final Map<String, Set<String>> result = new HashMap<>();
            Path packages = fileSystem.getPath("packages");
            try (Stream<Path> packagesStream = Files.list(packages)) {
                packagesStream.forEach(p -> {
                    String packageName = p.getFileName().toString().replace('.', '/');
                    try (Stream<Path> modulesStream = Files.list(p)) {
                        Set<String> modules = modulesStream
                                .map(Path::getFileName)
                                .map(Path::toString)
                                .collect(Collectors.toSet());
                        result.put(packageName, modules);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
            }
            return result;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static @Nullable String extractModuleName(String name) {
        if (!name.endsWith(MODULE_INFO_SUFFIX_SLASH)) {
            return null;
        }
        return name.substring(0, name.length() - MODULE_INFO_SUFFIX_SLASH.length());
    }

    private static InputStream newInputStreamFromJrtFilesystem(Path path) {
        LOG.trace("Found {}", path);
        try {
            // Note: The input streams from JrtFileSystem are ByteArrayInputStreams and do not
            // need to be closed - we don't need to track these. The filesystem itself needs to be closed at the end.
            // See https://github.com/openjdk/jdk/blob/970cd202049f592946f9c1004ea92dbd58abf6fb/src/java.base/share/classes/jdk/internal/jrtfs/JrtFileSystem.java#L334
            return Files.newInputStream(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Finds the first resource with the given name (e.g. {@code package/A.class})
     * in the jars of the auxClasspath.
     * If there is no match in the jar files, then the Java Runtime Image is searched
     * via the given "jrt-fs.jar". This allows to find e.g. {@code java/lang/Object.class}.
     * If no resource is found, {@code null} is returned.
     *
     * <p>The name is expected to be a valid, relative path name within a jar file without a leading slash, e.g.
     * {@code package/A.class}.</p>
     *
     * <p>In order to load {@code module-info.class} files, which are all at the root of the jar files,
     * these can be referenced by prefixing the module name, e.g. {@code full.module.name/module-info.class}
     * or {@code java.base/module-info.class}.</p>
     *
     * <p>Note: Multi-Release Jars are not handled in a special way. This method does not automatically
     * search for versioned resources.</p>
     *
     * @param name Name of the resource to load, e.g. {@code package/A.class}
     * @return an open {@link InputStream} or {@code null} if the resource is not found.
     *
     * @see <a href="https://openjdk.org/jeps/220">JEP 220: Modular Run-Time Images</a>
     */
    public @Nullable InputStream findResource(String name) {
        assert name != null;
        assert name.charAt(0) != '/' : "not a relative path name: " + name; // assuming only relative paths

        ensureNotClosed();

        String moduleName = extractModuleName(name);
        if (moduleName != null) {
            collectAllModules();
            assert moduleNameToZipFile != null : "Modules should have been detected by collectAllModules()";

            @SuppressWarnings("PMD.CloseResource") // we keep the zip file open and close all at the end, see #close
            // the zip files in #moduleNameToZipFile are the same as in #zipFiles
            ZipFile moduleZipFile = moduleNameToZipFile.get(moduleName);
            if (moduleZipFile != null) {
                ZipEntry moduleZipFileEntry = moduleZipFile.getEntry(MODULE_INFO_SUFFIX);
                try {
                    return moduleZipFile.getInputStream(moduleZipFileEntry);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }


        // always search first in the jars of the aux classpath.
        // this allows to override platform classes (java.lang.*) - which java wouldn't allow
        for (Entry classpathEntry : auxClasspath) {
            if (classpathEntry.isFile()) {
                @SuppressWarnings("PMD.CloseResource") // we keep the zip file open and close all at the end, see #close
                ZipFile jarFile = openJarFile(classpathEntry.getPath());
                if (jarFile == null) {
                    continue;
                }
                ZipEntry entry = jarFile.getEntry(name);
                if (entry != null) {
                    try {
                        return jarFile.getInputStream(entry);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
            } else {
                Path classFile = classpathEntry.getPath().resolve(name);
                if (Files.isRegularFile(classFile)) {
                    try {
                        return Files.newInputStream(classFile);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
            }
        }

        // if we have a ct.sym file, we use this to find old versions of a given Java platform class
        InputStream fromCtSym = ctSym.findClass(name);
        if (fromCtSym != null) {
            return fromCtSym;
        }

        String packageName = getPackageName(name);
        if (ctSym.coversPackage(packageName)) {
            // the class exists only in a different Java version
            return null;
        }

        // then search in jrt-fs, if available
        if (fileSystem != null) {
            if (moduleName != null) {
                LOG.trace("Trying to load module-info.class for module {} in jrt-fs", moduleName);
                Path candidate = fileSystem.getPath("modules", moduleName, MODULE_INFO_SUFFIX);
                if (Files.exists(candidate)) {
                    return newInputStreamFromJrtFilesystem(candidate);
                }
            }

            Set<String> moduleNames = packagesDirsToModules.get(packageName);
            if (moduleNames != null) {
                LOG.trace("Trying to find {} in jrt-fs with packageName={} and modules={}",
                        name, packageName, moduleNames);

                for (String moduleCandidate : moduleNames) {
                    Path candidate = fileSystem.getPath("modules", moduleCandidate, name);
                    if (Files.exists(candidate)) {
                        return newInputStreamFromJrtFilesystem(candidate);
                    }
                }
            }
        }

        return null;
    }

    private static String getPackageName(String resourceName) {
        return resourceName.substring(0, Math.max(resourceName.lastIndexOf('/'), 0));
    }

    private @Nullable ZipFile openJarFile(Path path) {
        synchronized (this) {
            ensureNotClosed();
            if (invalidArchives.contains(path)) {
                return null;
            }
            ZipFile existing = zipFiles.get(path);
            if (existing != null) {
                return existing;
            }
            try {
                ZipFile zipFile = new ZipFile(path.toFile());
                zipFiles.put(path, zipFile);
                return zipFile;
            } catch (IOException e) {
                invalidArchives.add(path);

                // only warn about corrupt ZIP files and ignore other files (like native libs)
                if (hasZipMagicNumber(path)) {
                    warnOrDebugLogger.log(LOG, "Ignoring corrupt archive on auxClasspath: {} ({})", path, e.getMessage(), e);
                } else {
                    LOG.debug("Ignoring non-archive auxClasspath entry: {}", path, e);
                }
                return null;
            }
        }
    }

    private static boolean hasZipMagicNumber(Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            byte[] magic = new byte[4];
            int count = in.read(magic);
            if (count != magic.length) {
                return false;
            }
            ByteBuffer buffer = ByteBuffer.wrap(magic).order(ByteOrder.BIG_ENDIAN);
            int magicNumber = buffer.getInt();
            return magicNumber == 0x504B0304 // "PK\003\004" local file header
                || magicNumber == 0x504B0506; // "PK\005\006" empty archive
        } catch (IOException e) {
            return false;
        }
    }

    private static class ModuleNameExtractor extends ClassVisitor {
        private String moduleName;

        protected ModuleNameExtractor() {
            super(Opcodes.ASM9);
        }

        @Override
        public ModuleVisitor visitModule(String name, int access, String version) {
            moduleName = name;
            return null;
        }

        public String getModuleName() {
            return moduleName;
        }
    }

    private void collectAllModules() {
        if (moduleNameToZipFile != null) {
            return;
        }

        Map<String, ZipFile> allModules = new HashMap<>();
        for (Entry classpathEntry : auxClasspath) {
            if (classpathEntry.isFile()) {
                ZipFile jarFile = openJarFile(classpathEntry.getPath());
                if (jarFile == null) {
                    continue;
                }
                ZipEntry entry = jarFile.getEntry(MODULE_INFO_SUFFIX);
                if (entry != null) {
                    try {
                        ModuleNameExtractor finder = new ModuleNameExtractor();
                        try (InputStream inputStream = jarFile.getInputStream(entry)) {
                            ClassReader classReader = new ClassReader(inputStream);
                            classReader.accept(finder, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                        }
                        allModules.putIfAbsent(finder.getModuleName(), jarFile);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
            }
        }
        LOG.debug("Found {} modules on auxClasspath", allModules.size());
        moduleNameToZipFile = Collections.unmodifiableMap(allModules);
    }

    @Override
    public String toString() {
        return "AuxClasspathLoader [auxClasspath=" + auxClasspath + ", jrt-fs: " + javaHome + ']';
    }

    private void ensureNotClosed() {
        if (closeRequested.get()) {
            throw new IllegalStateException("AuxClasspathLoader is closed");
        }
    }

    @Override
    public void close() throws IOException {
        synchronized (LOCK) {
            users = Math.max(0, users - 1);
            if (cache != null && cache.containsValue(this)) {
                LOG.debug("Not closing AuxClasspathLoader as it is cached and might be reused");
                return;
            }
            if (users > 0) {
                LOG.debug("Not closing evicted AuxClasspathLoader as it is still in use");
                return;
            }
        }

        if (!closeRequested.compareAndSet(false, true)) {
            return; // already closed
        }

        synchronized (this) {
            // Try to close everything, even if closing one of the resources fails. The failures are thrown afterwards.
            List<AutoCloseable> toBeClosed = new ArrayList<>(zipFiles.values());
            zipFiles.clear();
            if (ctSym.zip != null) {
                toBeClosed.add(ctSym.zip);
            }
            if (fileSystem != null) {
                toBeClosed.addAll(jrtFilesystemResources(fileSystem));
            }
            try {
                IOUtil.ensureClosed(toBeClosed, null);
            } catch (Exception e) {
                throw new IOException(e);
            }
        }
    }

    String getJavaHome() {
        return javaHome;
    }
}
