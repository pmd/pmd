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
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarFile;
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
 * using {@code --release} flag. This is only supported with JDK 11+.</p>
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

    private static final Object LOCK = new Object();
    private static @GuardedBy("LOCK") Map<String, AuxClasspathLoader> cache;

    private final AtomicBoolean closeRequested = new AtomicBoolean(false);
    private final int majorJavaVersion;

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

    // TODO: PMD 8: Consider PmdReporter, see also #3816
    private final LogUtil.WarnOrDebugLogger warnOrDebugLogger;
    private final List<Entry> auxClasspath;
    private final @GuardedBy("this") Map<Path, ZipFile> zipFiles = new HashMap<>();
    private final @GuardedBy("this") Set<Path> invalidArchives = new HashSet<>();

    private final String javaHome;
    private final FileSystem fileSystem;
    private final Map<String, Set<String>> packagesDirsToModules;
    private final ZipFile ctSymZip;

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
            ctSymZip = null;
        } else if (jrtJars.size() == 1) {
            Path jrtJarPath = jrtJars.get(0);
            javaHome = jrtJarPath.getParent().getParent().toString();
            fileSystem = initializeJrtFilesystem(javaHome, jrtJarPath);
            packagesDirsToModules = Collections.unmodifiableMap(initializePackagesDirsToModules());
            ctSymZip = resolveCtSymZip();
        } else {
            throw new IllegalStateException("Multiple jrt-fs.jar files on the auxClasspath: " + jrtJars);
        }
    }

    private ZipFile resolveCtSymZip() {
        if (majorJavaVersion <= 0) {
            LOG.debug("Required Java version is not known");
            return null;
        }
        
        int nativeMajorJavaVersion = determineNativeMajorJavaVersion();
        if (nativeMajorJavaVersion == majorJavaVersion) {
            LOG.debug("Exact match for Java Version: {} (javaHome: {})", nativeMajorJavaVersion, javaHome);
            // we don't need ct.sym
            return null;
        }

        if (nativeMajorJavaVersion < 9) {
            throw new IllegalStateException("ct.sym is only available for Java 9+");
        }

        if (nativeMajorJavaVersion < majorJavaVersion) {
            warnOrDebugLogger.log(LOG, "Provided Java Platform {} is too old to support Java {} (javaHome: {})",
                    nativeMajorJavaVersion, majorJavaVersion, javaHome);
            return null;
        }
        
        Path ctSym = Paths.get(javaHome, "lib", "ct.sym");
        if (!Files.isRegularFile(ctSym)) {
            warnOrDebugLogger.log(LOG, "Provided Java Platform {} in javaHome {} doesn't contain ct.sym to support Java {}",
                    nativeMajorJavaVersion, javaHome, majorJavaVersion);
            return null;
        }

        try {
            ZipFile zipFile = new ZipFile(ctSym.toFile());
            // is majorJavaVersion supported in this file?
            // it contains entries like
            // 89ABCDEFGHI/java.base/java/lang/ref/ReferenceQueue.sig
            // 89ABCDEFGHI/java.base/java/time/chrono/JapaneseChronology.sig
            // 89ABCDEFGHI/java.base/java/time/chrono/MinguoChronology.sig
            // 89ABCDEFGHI/java.base/java/time/chrono/ThaiBuddhistChronology.sig
            // ...
            OptionalInt found = zipFile.stream()
                    .map(e -> e.getName().split("/")[0])
                    .filter(dir -> dir.matches("[0-9A-Z]+"))
                    .flatMapToInt(String::chars)
                    .map(c -> Character.digit(c, 36))
                    .filter(i -> i == majorJavaVersion)
                    .findAny();
            if (found.isPresent()) {
                LOG.debug("Using {} from Java {} which supports Java {}", ctSym, nativeMajorJavaVersion, majorJavaVersion);
                return zipFile;
            }
            zipFile.close();
            warnOrDebugLogger.log(LOG, "Java version {} is not supported by {}",
                    majorJavaVersion, javaHome);
            return null;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
    
    private int determineNativeMajorJavaVersion() {
        if (javaHome == null) {
            throw new IllegalStateException("Missing javaHome");
        }
        Path javaHomePath = Paths.get(javaHome);
        if (!Files.isDirectory(javaHomePath)) {
            throw new IllegalStateException("javaHome directory " + javaHome + " does not exist or is not accessible");
        }

        OptionalInt majorJavaVersion = javaVersionFromReleaseFile(javaHomePath);
        if (majorJavaVersion.isPresent()) {
            return majorJavaVersion.getAsInt();
        }

        majorJavaVersion = javaVersionFromJar(javaHomePath);
        if (majorJavaVersion.isPresent()) {
            return majorJavaVersion.getAsInt();
        }

        throw new IllegalStateException("Could not determine javaVersion from " + javaHome);
    }
    
    static OptionalInt javaVersionFromReleaseFile(Path javaHome) {
        Path release = javaHome.resolve("release");
        if (!Files.isRegularFile(release)) {
            return OptionalInt.empty();
        }
        
        
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(release)) {
            props.load(reader);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        String javaVersion = props.getProperty("JAVA_VERSION");
        if (javaVersion == null) {
            return OptionalInt.empty();
        }
        Pattern majorVersionPattern = Pattern.compile("^\"?(?:1\\.)?(\\d+)");
        Matcher matcher = majorVersionPattern.matcher(javaVersion);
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
            String v = jar.getManifest().getMainAttributes().getValue("Specification-Version");
            if (v != null && v.startsWith("1.")) {
                v = v.substring(2);
            }
            return v != null
                    ? OptionalInt.of(Integer.parseInt(v))
                    : OptionalInt.empty();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * @since 7.31.0
     * @experimental See class level comment.
     */
    @Experimental
    public boolean verifyJavaVersion() {
        if (majorJavaVersion <= 0) {
            // can't verify
            return true;
        }

        int nativeMajorJavaVersion = determineNativeMajorJavaVersion();
        // either the java version matches exactly or we found a valid ctSymZip in javaHome.
        // in any other cases, either the nativeMajorJavaVersion is too old to support
        // majorJavaVersion or the ct.sym file doesn't contain majorJavaVersion anymore
        // or doesn't exist at all.
        return nativeMajorJavaVersion == majorJavaVersion || ctSymZip != null;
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
        return new AuxClasspathLoader(majorJavaVersion, rawAuxClasspath, LogUtil.createWarnOrDebugLogger(true, ""));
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
                return cachedAuxClasspathLoader;
            }

            LOG.debug("Creating new AuxClasspathLoader");
            AuxClasspathLoader newAuxClasspathLoader = new AuxClasspathLoader(majorJavaVersion, rawAuxClasspath, warnOrDebugLogger);
            cache.put(cacheKey, newAuxClasspathLoader);
            return newAuxClasspathLoader;
        }
    }

    /**
     * Enables caching of AuxClasspathLoader instances. This is useful for unit tests or IDE plugins,
     * when PMD is executed multiple times within one JVM instance.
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
        if (ctSymZip != null) {
            String symName = name.replace(".class", ".sig");
            final String javaMajorSym = String.valueOf(Character.toUpperCase(Character.forDigit(majorJavaVersion, 36)));
            Optional<? extends ZipEntry> any = ctSymZip.stream()
                    .filter(entry -> {
                        // name e.g. "9A/java.base/java/lang/Object.sig"
                        //             |           {---- classPart ----}
                        //             |- majorVersionPart
                        // we ignore the module, as the full class name includes the package
                        // and a package can be contained in only one module
                        String[] parts = entry.getName().split("/", 3);
                        String majorVersionPart = parts[0];
                        String classPart = parts[2];
                        return classPart.equals(symName) && majorVersionPart.contains(javaMajorSym);
                    })
                    .findAny();
            if (any.isPresent()) {
                try {
                    return ctSymZip.getInputStream(any.get());
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }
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

            int lastSlash = name.lastIndexOf('/');
            String packageName = name.substring(0, Math.max(lastSlash, 0));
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
            if (cache != null && cache.containsValue(this)) {
                LOG.debug("Not closing AuxClasspathLoader as it is cached and might be reused");
                return;
            }
        }

        if (!closeRequested.compareAndSet(false, true)) {
            return; // already closed
        }

        synchronized (this) {
            try {
                IOUtil.ensureClosed(new ArrayList<>(zipFiles.values()), null);
            } catch (Exception e) {
                throw new IOException(e);
            }
            zipFiles.clear();
            if (fileSystem != null) {
                fileSystem.close();
                // jrt created an own classloader to load the JrtFileSystemProvider class out of the
                // jrt-fs.jar. This needs to be closed manually.
                ClassLoader classLoader = fileSystem.getClass().getClassLoader();
                if (classLoader instanceof URLClassLoader) {
                    ((URLClassLoader) classLoader).close();
                }
            }
        }
    }

    String getJavaHome() {
        return javaHome;
    }
}
