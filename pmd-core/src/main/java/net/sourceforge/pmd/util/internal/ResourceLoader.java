/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.util.internal;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.util.Objects;

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import net.sourceforge.pmd.lang.rule.Rule;
import net.sourceforge.pmd.lang.rule.xpath.InternalApiBridge;
import net.sourceforge.pmd.lang.rule.xpath.XPathRule;

/**
 * @internalApi None of this is published API, and compatibility can be broken anytime! Use this only at your own risk.
 */
public class ResourceLoader {

    public static final int TIMEOUT;

    /**
     * Location of PMD's own resources (e.g. rulesets and categories) on the classpath.
     * Resources that are not found under their given name are looked up under this prefix.
     */
    public static final String PMD_RESOURCE_PREFIX = "META-INF/pmd/";

    static {
        int timeoutProperty = 5000;
        try {
            timeoutProperty = Integer.parseInt(System.getProperty("net.sourceforge.pmd.http.timeout", "5000"));
        } catch (NumberFormatException e) {
            e.printStackTrace();
        }
        TIMEOUT = timeoutProperty;
    }

    private final ClassLoader classLoader;

    /**
     * Constructor for ResourceLoader.
     */
    public ResourceLoader() {
        this(ResourceLoader.class.getClassLoader());
    }

    /**
     * Constructor for ResourceLoader.
     */
    public ResourceLoader(final ClassLoader cl) {
        this.classLoader = Objects.requireNonNull(cl);
    }

    /**
     * Returns the classloader this instance uses to resolve classpath
     * resources and rule classes.
     */
    public ClassLoader getClassLoader() {
        return classLoader;
    }

    /**
     * Attempts to load the resource from file, a URL or the classpath.
     *
     * <p>Caller is responsible for closing the {@link InputStream}.
     *
     * @param name The resource to attempt and load
     *
     * @return InputStream
     */
    public @NonNull InputStream loadResourceAsStream(final String name) throws IOException {
        // Search file locations first
        final File file = new File(name);
        if (file.exists()) {
            try {
                return Files.newInputStream(file.toPath());
            } catch (final IOException e) {
                // if the file didn't exist, we wouldn't be here
                // somehow the file vanished between checking for existence and opening
                throw new IOException("File was checked to exist", e);
            }
        }

        // Maybe it's a URL?
        try {
            final HttpURLConnection connection = (HttpURLConnection) new URL(name).openConnection();
            connection.setConnectTimeout(TIMEOUT);
            connection.setReadTimeout(TIMEOUT);
            InputStream is = connection.getInputStream();
            if (is != null) {
                return is;
            }
        } catch (final Exception e) {
            return loadClassPathResourceAsStreamOrThrow(name);
        }

        throw new IOException("Can't find resource " + name + ". Make sure the resource is a valid file or URL or is on the classpath");
    }

    /**
     * Resolves the given resource name on the classpath. If the resource can't be found
     * under its name, it is looked up again under {@link #PMD_RESOURCE_PREFIX}. This
     * allows to reference e.g. {@code category/java/bestpractices.xml}, while the file
     * is actually located at {@code META-INF/pmd/category/java/bestpractices.xml}. Resources
     * under META-INF are not encapsulated by named modules, so the language modules
     * don't need to open any packages.
     */
    private @Nullable URL findClassPathResource(final String name) {
        // TODO: PMD 8: look up PMD_RESOURCE_PREFIX first, so that PMD's own rulesets can't be
        //  shadowed by resources at the old location (category/, rulesets/) in other jars.
        //  The lookup under the plain name must stay: it is how custom rulesets on the classpath are found.
        URL resource = classLoader.getResource(name);
        if (resource == null) {
            String relativeName = name.startsWith("/") ? name.substring(1) : name;
            resource = classLoader.getResource(PMD_RESOURCE_PREFIX + relativeName);
        }
        return resource;
    }

    public @Nullable InputStream loadClassPathResourceAsStream(final String name) throws IOException {
        /*
         * Don't use getResourceAsStream to avoid reusing connections between threads
         * See https://github.com/pmd/pmd/issues/234
         */
        final URL resource = findClassPathResource(name);
        if (resource == null) {
            // Don't throw RuleSetNotFoundException, keep API compatibility
            return null;
        } else {
            final URLConnection connection = resource.openConnection();
            // This avoids reusing the underlying file, if the resource is loaded from a Jar file.
            // The file is closed with the input stream then thus not leaving a leaked resource behind.
            // See https://github.com/pmd/pmd/issues/364 and https://github.com/pmd/pmd/issues/337
            connection.setUseCaches(false);
            return connection.getInputStream();
        }
    }

    public @NonNull InputStream loadClassPathResourceAsStreamOrThrow(final String name) throws IOException {
        InputStream is = null;
        try {
            is = loadClassPathResourceAsStream(name);
        } catch (final IOException ignored) {
            // ignored
        }

        if (is == null) {
            throw new FileNotFoundException("Can't find resource " + name
                    + ". Make sure the resource is on the classpath");
        }

        return is;
    }

    /**
     * Load the rule from the classloader from resource loader, consistent with the ruleset
     */
    public Rule loadRuleFromClassPath(final String clazz) throws ClassNotFoundException, IllegalAccessException, InstantiationException {
        if (XPathRule.class.getName().equals(clazz)) {
            return InternalApiBridge.newXPathRule();
        }
        return (Rule) classLoader.loadClass(clazz).newInstance();
    }
}
