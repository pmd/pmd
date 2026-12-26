/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.internal;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

import org.checkerframework.checker.nullness.qual.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.sourceforge.pmd.lang.JvmLanguagePropertyBundle;
import net.sourceforge.pmd.lang.LanguageVersion;
import net.sourceforge.pmd.lang.LanguageVersionHandler;
import net.sourceforge.pmd.lang.ast.Parser;
import net.sourceforge.pmd.lang.impl.BatchLanguageProcessor;
import net.sourceforge.pmd.lang.java.ast.JavaParser;
import net.sourceforge.pmd.lang.java.internal.JavaLanguageProperties.InferenceLoggingVerbosity;
import net.sourceforge.pmd.lang.java.rule.xpath.internal.BaseContextNodeTestFun;
import net.sourceforge.pmd.lang.java.rule.xpath.internal.GetCommentOnFunction;
import net.sourceforge.pmd.lang.java.rule.xpath.internal.GetModifiersFun;
import net.sourceforge.pmd.lang.java.rule.xpath.internal.MatchesSignatureFunction;
import net.sourceforge.pmd.lang.java.rule.xpath.internal.MetricFunction;
import net.sourceforge.pmd.lang.java.rule.xpath.internal.NodeIsFunction;
import net.sourceforge.pmd.lang.java.types.InternalApiBridge;
import net.sourceforge.pmd.lang.java.types.TypeSystem;
import net.sourceforge.pmd.lang.java.types.internal.infer.TypeInferenceLogger;
import net.sourceforge.pmd.lang.java.types.internal.infer.TypeInferenceLogger.SimpleLogger;
import net.sourceforge.pmd.lang.java.types.internal.infer.TypeInferenceLogger.VerboseLogger;
import net.sourceforge.pmd.lang.metrics.LanguageMetricsProvider;
import net.sourceforge.pmd.lang.rule.xpath.impl.XPathHandler;
import net.sourceforge.pmd.reporting.ViolationDecorator;
import net.sourceforge.pmd.reporting.ViolationSuppressor;
import net.sourceforge.pmd.util.AuxClasspathLoader;
import net.sourceforge.pmd.util.designerbindings.DesignerBindings;
import net.sourceforge.pmd.util.internal.AuxClasspathUtil;
import net.sourceforge.pmd.util.log.internal.LogUtil;

/**
 * @author Clément Fournier
 */
public class JavaLanguageProcessor extends BatchLanguageProcessor<JavaLanguageProperties>
    implements LanguageVersionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(JavaLanguageProcessor.class);

    /**
     * AuxClasspathLoaders, for which the warning about an unsupported java version has been logged already.
     * If AuxClasspathLoaders are reused (see {@link AuxClasspathLoader#enableReuse(int)}), e.g. in an IDE plugin
     * or in tests, the warning would be the same every time, as the java version and the auxClasspath are the same.
     */
    private static final Set<AuxClasspathLoader> WARNED_UNSUPPORTED_JAVA_VERSION =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private final LanguageMetricsProvider myMetricsProvider = new JavaMetricsProvider();
    private final JavaParser parser;
    private final JavaParser parserWithoutProcessing;
    private final boolean firstClassLombok;
    private TypeSystem typeSystem;
    /** The type system created by this processor. It differs from {@link #typeSystem} if the latter was replaced. */
    private final TypeSystem ownTypeSystem;
    private AuxClasspathLoader auxClasspathLoader;

    public JavaLanguageProcessor(JavaLanguageProperties properties) {
        super(properties);

        initTypeSystem(properties);
        this.ownTypeSystem = typeSystem;

        String suppressMarker = properties.getSuppressMarker();
        this.parser = new JavaParser(suppressMarker, this, true);
        this.parserWithoutProcessing = new JavaParser(suppressMarker, this, false);
        this.firstClassLombok = properties.getProperty(JavaLanguageProperties.FIRST_CLASS_LOMBOK);
    }

    private void initTypeSystem(JavaLanguageProperties properties) {
        ClassLoader externallyConfiguredClassLoader = properties.getExternalClassLoader();
        if (externallyConfiguredClassLoader != null) {
            LOG.debug("Using externally configured classloader as analysis classloader: {}", externallyConfiguredClassLoader);
            this.typeSystem = TypeSystem.usingClassLoaderClasspath(externallyConfiguredClassLoader);
        } else {
            String rawAuxClasspath = properties.getProperty(JvmLanguagePropertyBundle.AUX_CLASSPATH);
            List<Path> auxClasspath = new ArrayList<>(AuxClasspathUtil.expandClasspath(rawAuxClasspath));

            Boolean disableWarnings = properties.getProperty(JavaLanguageProperties.DISABLE_AUX_CLASSPATH_WARNINGS);
            LogUtil.WarnOrDebugLogger warnOrDebugLogger = LogUtil.createWarnOrDebugLogger(!disableWarnings,
                    "Set env var PMD_JAVA_DISABLE_AUX_CLASSPATH_WARNINGS=true to disable this warning.");
            if (!AuxClasspathUtil.containsPlatformClasspath(auxClasspath)) {
                Path platformClasspath = AuxClasspathUtil.getPlatformClasspath();
                // The current runtime could be the wrong java version, but this is checked later.
                LOG.debug("Adding current platform {} to auxClasspath", platformClasspath);
                auxClasspath.add(platformClasspath);
            }
            String expandedAuxClasspath = AuxClasspathUtil.toRawClasspath(auxClasspath);
            LOG.debug("Using auxClasspath as analysis classloader: {}", expandedAuxClasspath);

            // Note: It is enough to check this once and not for every file: all Java files are parsed with
            // the same version, as FileCollector rejects files with a different version than the default.
            // PmdAnalysis makes sure, that the language properties use this version, too.
            LanguageVersion defaultLanguageVersion = properties.getLanguageVersion();
            int requestedMajorJavaVersion = JavaLanguageProperties.getInternalJdkVersion(defaultLanguageVersion);

            this.auxClasspathLoader = AuxClasspathLoader.create(requestedMajorJavaVersion, expandedAuxClasspath, warnOrDebugLogger);
            this.typeSystem = TypeSystem.usingClasspath(name -> auxClasspathLoader.findResource(name));

            if (!auxClasspathLoader.verifyJavaVersion()
                    // a reused instance logs the warning only once. Disabled warnings are always logged at debug level.
                    && (disableWarnings || WARNED_UNSUPPORTED_JAVA_VERSION.add(auxClasspathLoader))) {
                // The requested version might just be the default (latest) version, because no version has
                // been configured. Then adding a jrt-fs.jar doesn't help, but setting the version does.
                warnOrDebugLogger.log(LOG, "The provided auxClasspath doesn't support requested java version {}. "
                                + "Either add the jrt-fs.jar of Java {} explicitly to the auxClasspath, "
                                + "or set the java version of the analyzed code, e.g. with the CLI option --use-version. "
                                + "See https://docs.pmd-code.org/latest/pmd_languages_java.html#providing-the-auxiliary-classpath",
                        requestedMajorJavaVersion, requestedMajorJavaVersion);
            }
        }
    }

    @Override
    public @NonNull LanguageVersionHandler services() {
        return this;
    }

    @Override
    public Parser getParser() {
        return parser;
    }

    public JavaParser getParserWithoutProcessing() {
        return parserWithoutProcessing;
    }

    public TypeSystem getTypeSystem() {
        return typeSystem;
    }

    public boolean hasFirstClassLombokSupport() {
        return firstClassLombok;
    }

    TypeInferenceLogger newTypeInfLogger() {
        InferenceLoggingVerbosity verbosity = getProperties().getProperty(JavaLanguageProperties.INTERNAL_INFERENCE_LOGGING_VERBOSITY);
        if (verbosity == InferenceLoggingVerbosity.VERBOSE) {
            return new VerboseLogger(System.err);
        } else if (verbosity == InferenceLoggingVerbosity.SIMPLE) {
            return new SimpleLogger(System.err);
        } else {
            return TypeInferenceLogger.noop();
        }
    }

    @Override
    public DesignerBindings getDesignerBindings() {
        return JavaDesignerBindings.INSTANCE;
    }

    @Override
    public XPathHandler getXPathHandler() {
        return XPATH_HANDLER;
    }

    @Override
    public List<ViolationSuppressor> getExtraViolationSuppressors() {
        return JavaAnnotationSuppressor.ALL_JAVA_SUPPRESSORS;
    }

    @Override
    public ViolationDecorator getViolationDecorator() {
        return JavaViolationDecorator.INSTANCE;
    }

    @Override
    public LanguageMetricsProvider getLanguageMetricsProvider() {
        return myMetricsProvider;
    }

    private static final XPathHandler XPATH_HANDLER =
        XPathHandler.getHandlerForFunctionDefs(
            BaseContextNodeTestFun.TYPE_IS_EXACTLY,
            BaseContextNodeTestFun.TYPE_IS,
            BaseContextNodeTestFun.HAS_ANNOTATION,
            MatchesSignatureFunction.INSTANCE,
            NodeIsFunction.INSTANCE,
            GetModifiersFun.GET_EFFECTIVE,
            GetModifiersFun.GET_EXPLICIT,
            MetricFunction.INSTANCE,
            GetCommentOnFunction.INSTANCE
        );

    public void setTypeSystem(TypeSystem ts) {
        this.typeSystem = Objects.requireNonNull(ts);
    }

    @Override
    public void close() throws Exception {
        this.typeSystem.logStats();
        // a type system set via setTypeSystem is shared with others, so it must stay usable
        InternalApiBridge.closeTypeSystem(ownTypeSystem);
        if (this.auxClasspathLoader != null) {
            this.auxClasspathLoader.close();
        }
        super.close();
    }
}
