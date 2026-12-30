---
title: Gradle
tags: [userdocs, tools]
permalink: pmd_userdocs_tools_gradle.html
last_updated: September 2026 (7.28.0)
---

The [Gradle Build Tool](https://gradle.org/) provides a [PMD Plugin](https://docs.gradle.org/current/userguide/pmd_plugin.html)
that can be added to your build configuration. Technically it is based on the [Ant Task](pmd_userdocs_tools_ant.html).

## Example

In your `build.gradle` add the following:

```
plugins {
    id 'pmd'
}
```

### Custom ruleset

Configuration of a custom ruleset looks like this:

```
pmd {
    ruleSetFiles = files("custom-pmd-ruleset.xml")
    ruleSets = []
}
```

Note: The `ruleSets` array is explicitly set to empty to avoid using the default configuration.

### Fail the build

If you want to fail the build for pmd violations, you need to set `ignoreFailures`:

```
pmd {
    ignoreFailures = false
}
```

More configuration options are documented on [PMD Extension](https://docs.gradle.org/current/dsl/org.gradle.api.plugins.quality.PmdExtension.html).

### Upgrade PMD version

If you want to use a newer PMD version than the default one provided with Gradle, you can do so
with the property `toolVersion`:

```
pmd {
    toolVersion = "{{ site.pmd.version }}"
}
```

> [!NOTE]
> For PMD 7, at least Gradle 8.6 is needed. See [Support for PMD 7.0](https://github.com/gradle/gradle/issues/24502).

### Aux Classpath

Gradle by default adds all project dependencies to the aux classpath, but not the Java runtime classes
(`lib/jrt-fs.jar`). PMD then uses the Java runtime of the JVM, that executes PMD. Gradle executes PMD with the
JVM of the project's [Java toolchain](https://docs.gradle.org/current/userguide/toolchains.html), or, if no
toolchain is configured, with the JVM that runs Gradle. The JVM can be changed with the property `javaLauncher`
of the Pmd task.

So, if you use a toolchain and compile for the same Java version, PMD uses the Java runtime classes of
the correct Java version without any further configuration.

If you compile for an older Java version than the toolchain (e.g. with `options.release = 17` and a toolchain
for Java 21), then PMD would use the Java runtime classes of the toolchain. In that case, execute PMD
with a JVM of the correct Java version:

```
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

tasks.withType(JavaCompile).configureEach {
    options.release = 17
}

// Execute PMD with Java 17, so that PMD uses the Java API of Java 17
tasks.withType(Pmd).configureEach {
    javaLauncher = javaToolchains.launcherFor {
        languageVersion = JavaLanguageVersion.of(17)
    }
}
```

Alternatively, you can add the Java runtime classes of the correct Java version explicitly to PMD's aux classpath:

```
// Add jrt-fs.jar of Java 17 explicitly on pmdAux classpath, so that
// PMD uses the Java API of Java 17
dependencies {
    pmdAux javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }
            .map { it.metadata.installationPath }
            .map { it.files("lib/jrt-fs.jar") }
}
```

Note, that Gradle's PMD plugin currently doesn't pass the Java version of your project to PMD,
see [gradle/gradle#37158](https://github.com/gradle/gradle/issues/37158). PMD therefore always analyzes
the code with its default Java version, which is the latest Java version supported by PMD. This has two consequences:

* Even with the correct Java runtime classes, PMD logs the warning "The provided auxClasspath doesn't support
  requested java version ...", unless PMD is executed with exactly its default Java version.
  See [Java version of the Java runtime classes](pmd_languages_java.html#java-version-of-the-java-runtime-classes)
  for the details. Once you've made sure, that the correct Java runtime classes are used, you can disable
  the warning with the environment variable `PMD_JAVA_DISABLE_AUX_CLASSPATH_WARNINGS=true`,
  see [Environment Variables](#environment-variables) below.
* PMD can't use the cross-version symbols (`ct.sym`) of a newer JVM to resolve the Java API of an older
  Java version. That's why you need to configure the correct Java runtime as described above.

See [Providing the auxiliary classpath](pmd_languages_java.html#providing-the-auxiliary-classpath).

### Environment Variables

Environment variables are not automatically passed through to Gradle's PMD Plugin. E.g. using any
[Language properties](pmd_languages_configuration.html) with Gradle is not straight forward, as
PMD is called in an isolated worker process without any environment variables.

The following snippets creates a subclass of Gradle's PMD task in order to provide all PMD specific
environment variables. This task needs to be registered and the default tasks "pmdMain" and
"pmdTest" need to be disabled.

```
abstract class PmdWithEnv extends Pmd {
    @Input
    abstract MapProperty<String, String> getPmdEnvironment()

    @Override
    protected void configureForkOptions(JavaForkOptions forkOptions) {
        super.configureForkOptions(forkOptions)
        forkOptions.environment(pmdEnvironment.get())
    }
}

tasks.named('pmdMain') {
    enabled = false
}
tasks.register('pmdMainEnv', PmdWithEnv) {
    source = pmdMain.source
    classpath = pmdMain.classpath
    pmdEnvironment.convention(providers.environmentVariablesPrefixedBy('PMD_'))
}

tasks.named('pmdTest') {
    enabled = false
}
tasks.register('pmdTestEnv', PmdWithEnv) {
    source = pmdTest.source
    classpath = pmdTest.classpath
    pmdEnvironment.convention(providers.environmentVariablesPrefixedBy('PMD_'))
}

tasks.named('check') {
    dependsOn tasks.withType(PmdWithEnv)
}
```

With that configuration, you can call Gradle like that:

```shell
PMD_JAVA_DISABLE_AUX_CLASSPATH_WARNINGS=true ./gradlew check
```

### Complete Example

See <https://github.com/pmd/pmd-examples/tree/main/gradle/simple-project>.

## References

Source code for Gradle's PMD Plugin is available here:

*   [gradle/gradle code-quality](https://github.com/gradle/gradle/tree/master/platforms/jvm/code-quality/src/main/java/org/gradle/api/plugins/quality)
    *   [Pmd.java](https://github.com/gradle/gradle/blob/master/platforms/jvm/code-quality/src/main/java/org/gradle/api/plugins/quality/Pmd.java)
    *   [PmdExtension.java](https://github.com/gradle/gradle/blob/master/platforms/jvm/code-quality/src/main/java/org/gradle/api/plugins/quality/PmdExtension.java)
    *   [PmdPlugin.java](https://github.com/gradle/gradle/blob/master/platforms/jvm/code-quality/src/main/java/org/gradle/api/plugins/quality/PmdPlugin.java)
    *   [PmdInvoker.java](https://github.com/gradle/gradle/blob/master/platforms/jvm/code-quality-workers/src/main/java/org/gradle/api/plugins/quality/internal/PmdInvoker.java)
*   The default PMD version used by Gradle 9.7.1: [DEFAULT_PMD_VERSION](https://github.com/gradle/gradle/blob/v9.7.1/platforms/jvm/code-quality/src/main/java/org/gradle/api/plugins/quality/PmdPlugin.java#L63)
