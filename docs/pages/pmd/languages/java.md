---
title: Java support
permalink: pmd_languages_java.html
author: Clément Fournier
last_updated: September 2026 (7.28.0)
tags: [languages, PmdCapableLanguage, CpdCapableLanguage]
keywords: [auxclasspath, auxiliary, classpath, type resolution]
summary: "Java-specific features and guidance"
---

{% include language_info.html name='Java' id='java' implementation='java::lang.java.JavaLanguageModule' supports_pmd=true supports_cpd=true since='1.0.0' %}

## Overview of supported Java language versions

Usually the latest non-preview Java Version is the default version.

| Java Version | Alias | Supported by PMD since |
|--------------|-------|------------------------|
| 27-preview   |       | 7.27.0                 |
| 27 (default) |       | 7.27.0                 |
| 26-preview   |       | 7.21.0                 |
| 26           |       | 7.21.0                 |
| 25           |       | 7.16.0                 |
| 24           |       | 7.10.0                 |
| 23           |       | 7.5.0                  |
| 22           |       | 7.0.0                  |
| 21           |       | 7.0.0                  |
| 20           |       | 6.55.0                 |
| 19           |       | 6.48.0                 |
| 18           |       | 6.44.0                 |
| 17           |       | 6.37.0                 |
| 16           |       | 6.32.0                 |
| 15           |       | 6.27.0                 |
| 14           |       | 6.22.0                 |
| 13           |       | 6.18.0                 |
| 12           |       | 6.13.0                 |
| 11           |       | 6.6.0                  |
| 10           | 1.10  | 6.4.0                  |
| 9            | 1.9   | 6.0.0                  |
| 8            | 1.8   | 5.1.0                  |
| 7            | 1.7   | 5.0.0                  |
| 6            | 1.6   | 3.9                    |
| 5            | 1.5   | 3.0                    |
| 1.4          |       | 1.2.2                  |
| 1.3          |       | 1.0.0                  |

## Using Java preview features

In order to analyze a project with PMD that uses preview language features, you'll need to
select the new language version, e.g. `27-preview`:

    pmd check --use-version java-27-preview ...

Note: we only support preview language features for the latest two java versions.

## Language Properties

See [Java language properties](pmd_languages_configuration.html#java-language-properties)

## Type and symbol resolution

Java being a statically typed language, a Java program contains more information than just its syntax tree;
for instance, every expression has a static type, and every method call is bound to a method overload
statically (even if that overload is virtual). In PMD, much of this information is resolved from the AST
by additional passes, which run after parsing, and before rules can inspect the tree. 

The semantic analysis roughly works like so:
1. The first passes resolve *symbols*, which are a model of the named entities that Java programs declare,
   like classes, methods, and variables.
2. Then, each name in the tree is resolved to a symbol, according to the language's scoping rules. This may
   modify the tree to remove *ambiguous names* (names which could be either a type, package, or variable).
3. The last pass resolves the types of expressions, which performs overload resolution on method calls,
   and type inference.

The analyzed code might reference types from other places of the project or even from external
dependencies. If e.g. the code extends a class from an external dependency, then PMD needs to know
this external dependency in order to figure out, that a method is actually an override.

In order to resolve such types, a complete so-called auxiliary classpath need to be provided.
Technically, PMD uses the [ASM framework](https://asm.ow2.io/index.html) to read the bytecode and build
up its own representation to resolve names and types. It also reads the bytecode of the Java runtime
in order to resolve Java API references.

## Providing the auxiliary classpath

The auxiliary classpath (or short "auxClasspath") is configured via the
[Language Property "auxClasspath"](pmd_languages_configuration.html#java-language-properties).
It is a string containing multiple paths separated by either a colon (`:`) under Linux/MacOS
or a semicolon (`;`) under Windows. This property can be provided on the CLI with parameter
[`--aux-classpath`](pmd_userdocs_cli_reference.html#-aux-classpath).

In order to resolve the types of the Java API correctly, the Java Runtime must be on the
auxClasspath as well. As the Java API and Runtime evolves from version to version, it is important
to use the correct Java version, that is being analyzed. This might not necessarily be the
same Java runtime version that is being used to run PMD.

Until Java 8, there exists the jar file `rt.jar` in `${JAVA_HOME}/jre/lib`. It is enough, to include
this jar file in the auxClasspath. Usually, you would add this as the first entry in the auxClasspath.

Beginning with Java 9, the Java platform has been modularized and [Modular Run-Time Images](https://openjdk.org/jeps/220)
have been introduced. The file `${JAVA_HOME}/lib/modules` contains now all the classes, but it is not a jar file
anymore. However, each Java installation provides an implementation to read such Run-Time Images in
`${JAVA_HOME}/lib/jrt-fs.jar`. This is an implementation of the `jrt://` filesystem and through this, the bytecode
of the Java runtime classes can be loaded. In order to use this with PMD, the file `${JAVA_HOME}/lib/jrt-fs.jar`
needs to be added to the auxClasspath as the first entry. PMD will make sure, to load the Java runtime classes
using the jrt-filesystem.

If neither `${JAVA_HOME}/jre/lib/rt.jar` nor `${JAVA_HOME}/lib/jrt-fs.jar` is added to the auxClasspath, PMD falls
back to load the Java runtime classes **from the current runtime**, that is the runtime that was used to
execute PMD. This might not be the correct version, e.g. you might run PMD with Java 8, but analyze code
written for Java 21. In that case, you have to provide "jrt-fs.jar" on the auxClasspath.

Since PMD 7.31.0 the other combination, e.g. running PMD with Java 21 but analyzing older code written
for Java 8 is supported without extra configuration: PMD reuses the cross-version symbols in `ct.sym`
in the Java installation to resolve the types of the correct Java version.

PMD checks whether the Java runtime classes match the Java version of the analyzed code and logs a warning
if they don't. The details are described below in
[Java version of the Java runtime classes](#java-version-of-the-java-runtime-classes).

For examples, refer to [Gradle Integration](pmd_userdocs_tools_gradle.html) and [Ant Integration](pmd_userdocs_tools_ant.html).

Not providing the correct auxClasspath might result in false positives or negatives for some rules,
such as {% rule java/bestpractices/MissingOverride %}.
This rule needs to figure out, whether a method is defined already in the super class or interface. E.g. the method
[Collection#toArray(IntFunction)](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/util/Collection.html#toArray(java.util.function.IntFunction))
has been added in Java 11, and it does not exist yet in Java 8. Given a simple subclass of ArrayList, that overrides
this method without adding `@Override`, then PMD won't be able to detect this missing override annotation, if
it is executed with a Java 8 runtime but without the correct auxClasspath. Providing the correct `jrt-fs.jar` from
Java 11 (or later) for the auxClasspath allows PMD to correctly identify the missing annotation.

Example command line:

```
pmd check -d src/main/java \
  --aux-classpath=path/to/java17/lib/jrt-fs.jar:target/classes/ \
  -f xml -r pmd-report.xml -R rulesets/java/quickstart.xml
```

### Cross-version symbols (ct.sym)

Since PMD 7.31.0, PMD can use a newer Java runtime to resolve the Java API of an older Java version.
This is based on [JEP 247: Compile for Older Platform Versions](https://openjdk.org/jeps/247), the feature
behind the `--release` option of `javac`. Every JDK since Java 9 ships the file `${JAVA_HOME}/lib/ct.sym`.
It contains the signatures of the public Java API of each older Java version, that this JDK can compile for.
When `javac --release 8` is used with JDK 21, javac doesn't use the classes of JDK 21, but the Java 8 API
from `ct.sym`. PMD does the same.

Please note, that `ct.sym` is an internal data structure of the JDK. Its format is not specified and has
already changed between Java versions (e.g. since JDK 12, the entries contain the module name). PMD does its
best to read this file. If it is missing or can't be read, PMD falls back to the classes of the Java runtime
itself and logs a warning (see below).

Some more things to be aware of:

* Each JDK supports only a limited range of older Java versions. Very old versions are dropped from time
  to time. You can see the supported versions of your JDK with `javac --help` (option `--release`).
* `ct.sym` only contains the exported public API. Other packages, e.g. `sun.misc` or JDK internal packages,
  are still loaded from the Java runtime itself. For packages starting with `java.`, PMD trusts `ct.sym`:
  a class, which is not in `ct.sym` doesn't exist in the requested Java version and is not found.
* Classes in the other entries of the auxClasspath always take precedence over the Java runtime classes,
  also over the classes in `ct.sym`.

### Java version of the Java runtime classes

The Java runtime classes, that PMD uses, are determined as follows:

1. **The requested Java version** is the Java version of the analyzed code. It is set with the CLI option
   [`--use-version`](pmd_userdocs_cli_reference.html#-use-version), e.g. `--use-version java-17`, or the
   corresponding option of the build tool integration. If no version is set, PMD uses the **default
   Java version**, which is the latest Java version supported by PMD. For preview versions (e.g. `java-25-preview`),
   the requested Java version is the version without preview (e.g. `25`).
2. **The Java runtime on the auxClasspath:** If the auxClasspath contains a `lib/jrt-fs.jar` or `lib/rt.jar`,
   then this is used. Otherwise, PMD adds the Java runtime, that is used to execute PMD, at the end of the
   auxClasspath (`${java.home}/lib/jrt-fs.jar` for Java 9+ or `${java.home}/lib/rt.jar` for Java 8).
   An explicitly provided Java runtime is never replaced. Only one `jrt-fs.jar` is allowed on the auxClasspath.
3. **The Java version of this Java runtime** is determined from the file `release` in the Java installation
   (property `JAVA_VERSION`) or, if that doesn't exist, from the manifest of `jrt-fs.jar` or `rt.jar`.
4. Then:
   * If the Java runtime has **exactly the requested Java version**, its classes are used directly.
   * If the Java runtime is **newer than the requested Java version**, it's at least Java 9 and its `ct.sym`
     supports the requested version, then the classes are loaded from `ct.sym`
     (see [Cross-version symbols](#cross-version-symbols-ctsym)).
   * In **any other case**, the classes of the Java runtime are used, although they have the wrong version.
     Then PMD logs the warning "The provided auxClasspath doesn't support requested java version ...
     Either add the jrt-fs.jar of Java ... explicitly to the auxClasspath, or set the java version of the
     analyzed code, e.g. with the CLI option --use-version". This happens, if
     * the Java runtime is older than the requested Java version. Often, the Java version has simply not been
       set: then the requested version is PMD's default version, which is usually newer than the Java runtime.
     * the Java runtime is Java 8 (`rt.jar`), but a different Java version is requested. Java 8 doesn't provide `ct.sym`.
     * the Java runtime is newer, but `ct.sym` doesn't exist, can't be read or doesn't support the requested
       Java version (anymore).
   * If either the requested Java version or the version of the Java runtime can't be determined, PMD can't
     verify the Java version. The classes of the Java runtime are used and no warning is logged.

To fix the warning, either set the correct Java version with `--use-version` or add the `jrt-fs.jar`
(or `rt.jar`) of the matching Java version to the auxClasspath. If you are sure, that you are using the
correct version anyway, you can disable the warning by setting the environment variable
`PMD_JAVA_DISABLE_AUX_CLASSPATH_WARNINGS=true`. Then the message is only logged at debug level.

Some examples:

| Java runtime executing PMD | auxClasspath | `--use-version` | Java runtime classes | Warning |
|----------------------------|--------------|-----------------|----------------------|---------|
| Java 21 | without Java runtime | `java-21` | Java 21 (current runtime) | no |
| Java 21 | without Java runtime | `java-8` | Java 8 from `ct.sym` of Java 21 | no |
| Java 21 | without Java runtime | not set (default version, newer than 21) | Java 21 (current runtime) | yes |
| Java 8 | without Java runtime | `java-17` | Java 8 (current runtime) | yes |
| Java 8 | `path/to/java21/lib/jrt-fs.jar` | `java-17` | Java 17 from `ct.sym` of Java 21 | no |
| any | `path/to/java8/jre/lib/rt.jar` | `java-11` | Java 8 | yes |

With the CLI option [`--debug`](pmd_userdocs_cli_reference.html#-debug), PMD logs which Java runtime and whether
`ct.sym` is used, e.g. "Adding current platform ... to auxClasspath", "Exact match for Java Version ..."
or "Using .../lib/ct.sym from Java 21 which supports Java 8".

> [!NOTE]
> If a classloader is set explicitly via the API (`PMDConfiguration#setClassLoader`) instead of an auxClasspath,
> then nothing of the above applies: PMD neither adds the current Java runtime nor uses `ct.sym`, and the Java version
> is not verified. Setting a classloader is deprecated since PMD 7.27.0 and only supported for backwards compatibility.
> Use `PMDConfiguration#setAuxClasspath` or `PMDConfiguration#prependAuxClasspath` instead.

## Symbol table APIs

{% jdoc_nspace :ast java::lang.java.ast %}
{% jdoc_nspace :symbols java::lang.java.symbols %}

Symbol table API related classes are in the package {% jdoc_package :symbols %}.
The root interface for symbols is {%jdoc symbols::JElementSymbol %}.

The symbol table can be requested on any node with the method {% jdoc ast::AbstractJavaNode#getSymbolTable() %}.
This returns a {% jdoc symbols::table.JSymbolTable %} which gives you access to variables, methods and types that are
within scope.

A {% jdoc ast::ASTExpression %} might represent a {% jdoc ast::ASTAssignableExpr.ASTNamedReferenceExpr %}
if it e.g. references a variable name. In that case, you can access the referenced variable symbol
with the method {% jdoc ast::ASTAssignableExpr.ASTNamedReferenceExpr#getReferencedSym() %}.

Declaration nodes, such as {% jdoc ast::ASTVariableId %} implement the interface
{%jdoc ast::SymbolDeclaratorNode %}. Through the method
{% jdoc ast::SymbolDeclaratorNode#getSymbol() %} you can also access the symbol.

To find usages, you can call {% jdoc ast::ASTVariableId#getLocalUsages() %}.

## Type resolution APIs

{% jdoc_nspace :types java::lang.java.types %}

Type resolution API related classes are in the package {% jdoc_package :types %}.

The core of the framework is a set of interfaces to represent types. The root interface is
{% jdoc types::JTypeMirror %}. Type mirrors are created by a
{% jdoc types::TypeSystem %} object. This object is analysis-global.

The utility class {% jdoc types::TypeTestUtil %} provides simple methods to check types,
e.g. `TypeTestUtil.isA(String.class, variableDeclaratorIdNode)` tests, whether the given
variableDeclaratorId is of type "String".

Any {% jdoc ast::TypeNode %} provides access to the type with the method {% jdoc ast::TypeNode#getTypeMirror() %}.
E.g. this can be called on {% jdoc ast::ASTMethodCall %} to retrieve the return type of the called method.

## Metrics framework

In order to use code metrics in Java, use the metrics constants in {% jdoc java::lang.java.metrics.JavaMetrics %},
together with {% jdoc core::lang.metrics.MetricsUtil %}. For instance:

```java
@Override
public Object visit(ASTMethodDeclaration node, Object data) {
    if (JavaMetrics.NCSS.supports(node)) {
        int methodSize = MetricsUtil.computeMetric(JavaMetrics.NCSS, node, ncssOptions);
        if (methodSize >= level) {
            addViolation(data, node);
        }
    }
    return null;
}
```

The Javadocs are the reference documentation.

## Violation Decorators

Violations reported are the same for all languages, but languages can opt in to provide more details.
Java does this by adding the following additional information for each reported violation:

* {% jdoc core::reporting.RuleViolation#VARIABLE_NAME %}
* {% jdoc core::reporting.RuleViolation#METHOD_NAME %}
* {% jdoc core::reporting.RuleViolation#CLASS_NAME %}
* {% jdoc core::reporting.RuleViolation#PACKAGE_NAME %}

You can access these via {% jdoc core::reporting.RuleViolation#getAdditionalInfo() %}

## Dataflow

There is no API yet for dataflow analysis. However, some rules such as {% rule java/bestpractices/UnusedAssignment %}
or {% rule java/design/ImmutableField %} are using an internal implementation of an additional
AST pass that adds dataflow information. The implementation can be found in
[net.sourceforge.pmd.lang.java.rule.internal.DataflowPass](https://github.com/pmd/pmd/blob/main/pmd-java/src/main/java/net/sourceforge/pmd/lang/java/rule/internal/DataflowPass.java).
