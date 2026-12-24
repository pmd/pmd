/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.test.internal;

import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.sourceforge.pmd.util.AuxClasspathLoader;

/**
 * @since 7.27.0
 */
// Note: The class must be public to be instantiable via java.util.ServiceLoader
public class RuleTstLauncherSession implements LauncherSessionListener {
    private static final Logger LOG = LoggerFactory.getLogger(RuleTstLauncherSession.class);

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        LOG.debug("Enabling AuxClasspathLoader reuse");
        // Note: in tests in pmd-java, we might create multiple different instances.
        // Especially, we might create the instances only once and store them in static fields.
        // If the cache is too small, cache eviction takes place. Instances that are still used, e.g. via
        // static fields, stay open, but need to be created again, when they are requested the next time.
        //
        // New instances are created by
        // - net.sourceforge.pmd.lang.java.JavaParsingHelper#TEST_AUX_CLASSPATH_LOADER
        // - net.sourceforge.pmd.lang.java.symbols.ClassLoadingChildFirstTest#testClassLoading
        // - net.sourceforge.pmd.lang.java.internal.JavaLanguageProcessorTest#emptyClasspathWithoutJrtFs
        // - net.sourceforge.pmd.lang.java.internal.JavaLanguageProcessorTest#expectWarningForCorruptJar
        // - net.sourceforge.pmd.lang.java.internal.JavaLanguageProcessorTest#closeShouldCloseClassFilesFromAuxClasspathThatWereNeverParsed
        //
        // The instances are cached by java version and auxClasspath. Many tests in pmd-java are executed for
        // every supported java version one after the other, so the cache needs to be larger than the number of
        // java versions. Otherwise, the instances are always evicted just before they are needed again, which
        // makes the tests slower.
        AuxClasspathLoader.enableReuse(30);
    }

    @Override
    public void launcherSessionClosed(LauncherSession session) {
        LOG.debug("Closing cache AuxClasspathLoaders");
        AuxClasspathLoader.disableReuse();
    }
}
