---
title: Language configuration
permalink: pmd_languages_configuration.html
author: Clément Fournier
last_updated: September 2026 (7.28.0)
tags: [languages]
keywords: [pmd, cpd, options, command, auxclasspath, language, properties]
summary: "Summary of language configuration options and properties"
---

# Language properties

Since PMD 7.0.0, languages may be directly configured via properties.
The properties can be specified via environment variables or programmatically.

The name of the environment variables follow the following pattern,
completely in uppercase:

    PMD_<LanguageId>_<PropertyName>

LanguageId is the short name of the language, which is being configured. This is e.g. "JAVA" or "APEX".

PropertyName is the name of the property converted to SCREAMING_SNAKE_CASE, that is set to a specific value, e.g. "SUPPRESS_MARKER" for "suppressMarker".

As a convention, properties whose name start with an *x* are internal and may be removed or changed without notice.

Properties whose name start with **CPD** are used to configure CPD CpdLexer options.

Programmatically, the language properties can be set on `PMDConfiguration` (or `CPDConfiguration`) before using the
{%jdoc core::PmdAnalysis %} (or {%jdoc core::cpd.CpdAnalysis %}) instance
to start the analysis:

```java
PMDConfiguration configuration = new PMDConfiguration();
LanguagePropertyBundle properties = configuration.getLanguageProperties(LanguageRegistry.PMD.getLanguageById("java"));
properties.setProperty(LanguagePropertyBundle.SUPPRESS_MARKER, "PMD");
```

## Common language properties

All languages support the following properties:

- `suppressMarker`: A string to detect suppression comments. The default is `NOPMD`, so e.g. in Java, a
  comment `// NOPMD` will suppress warnings on the same line.

  This property can also be set via the CLI option `--suppress-marker`. The CLI option applies for all languages
  and overrides any language property.

- `version`: The language version PMD should use when parsing source code. If not specified, the default
  version of the language will be used.

  This property can also be set via the CLI option `--use-version`.

## CPD language properties

Many languages support the following properties, which are centrally defined in {% jdoc core::cpd.CpdLanguageProperties %}:

- `cpdIgnoreLiteralSequences`: Ignore sequences of literals, eg `0, 0, 0, 0`.

  This property can also be set via the CLI option `--ignore-literal-sequences`.

- `cpdIgnoreLiteralAndIdentifierSequences`: Ignore sequences of literals and identifiers, eg `a, b, 0, 0`.

  This property can also be set via the CLI option `--ignore-sequences`.

- `cpdAnonymizeLiterals`: Anonymize literals. They are still part of the token stream but all literals appear to have
  the same value.

  This property can also be set via the CLI option `--ignore-literals`.

- `cpdAnonymizeIdentifiers`: Anonymize identifiers. They are still part of the token stream but all identifiers
  appear to have the same value.

  This property can also be set via the CLI option `--ignore-identifiers`.

- `cpdIgnoreImports`: Ignore import statements and equivalent (eg using statements in C#).

  This property can also be set via the CLI option `--ignore-usings`.

- `cpdIgnoreMetadata`: Ignore metadata such as Java annotations or C# attributes.

  This property can also be set via the CLI option `--ignore-annotations`.

Note: {% jdoc core::cpd.CPDConfiguration %} has convenience methods to control these options, e.g.
{% jdoc core::cpd.CPDConfiguration#setIgnoreAnnotations(boolean) %}.

## Java language properties

The Java language can be configured with the following properties:

- `auxClasspath`: Classpath on which to find compiled classes for the language

  This property can also be set via the CLI option `--aux-classpath`.

  Environment variable: `PMD_JAVA_AUX_CLASSPATH`

- `xTypeInferenceLogging`: Verbosity of type inference logging, possible values `DISABLED`, `SIMPLE`, `VERBOSE`.

  Since 7.0.0  
  Environment variable: `PMD_JAVA_X_TYPE_INFERENCE_LOGGING`  
  Default: "DISABLED"

- `xStrictTypeRes`: Whether to perform type resolution strictly at the start of execution or not.

  Since: 7.5.0  
  Environment variable: `PMD_JAVA_X_STRICT_TYPE_RES`  
  Default: "true"

- `lombok`: Whether to consider lombok-specific things in core facilities like type inference.
  Disable this option if you want to analyze the AST as it would appear before the lombok pre-processing is applied.
  For instance, with this option enabled, variables declared with type lombok.val will have their type inferred based on the right-hand-side.
  With the option disabled, the variable will have type lombok.val instead.
  See [issue #3119](https://github.com/pmd/pmd/issues/3119).

  Since: 7.12.0  
  Environment variable: `PMD_JAVA_LOMBOK`  
  Default: "true"

- `disableAuxClasspathWarnings`: Starting with 7.27.0, the Java language module will log warnings about the provided
  aux classpath when there could be any problems. Warnings are e.g. when the Java runtime classes don't match the
  Java version of the analyzed code (since 7.31.0, see
  [Java version of the Java runtime classes](pmd_languages_java.html#java-version-of-the-java-runtime-classes))
  or when corrupt archive files are detected.
  These warnings can be disabled with this property. They are then only logged at debug level.
  Note: Using an invalid aux classpath can lead to false positive or false negative violations.
  See [Providing the auxiliary classpath](pmd_languages_java.html#providing-the-auxiliary-classpath)

  Since: 7.28.0  
  Environment variable: `PMD_JAVA_DISABLE_AUX_CLASSPATH_WARNINGS`  
  Default: "false"

## Apex language properties

- `rootDirectory`: With this property the root directory of the Salesforce metadata, where `sfdx-project.json`
  resides, is specified. [Apex Language Server](https://github.com/apex-dev-tools/apex-ls) can then load all the classes
  in the project and figure out, whether a method is used or not, and retrieve the type hierarchy.

  This property is needed for {% rule apex/design/UnusedMethod %} and {% rule apex/errorprone/AvoidInterfaceAsMapKey %}.

  Environment variable: `PMD_APEX_ROOT_DIRECTORY`

## Visualforce language properties

- `apexDirectories`: Comma separated list of directories for Apex classes. Absolute
  or relative to the Visualforce directory. Default is `../classes`. Specifying an
  empty string will disable data type resolution for Apex Controller properties.

  Environment variable: `PMD_VISUALFORCE_APEX_DIRECTORIES`

- `objectsDirectories`: Comma separated list of directories for Custom Objects.
  Absolute or relative to the Visualforce directory. Default is `../objects`.
  Specifying an empty string will disable data type resolution for Custom Object fields.

  Environment variable: `PMD_VISUALFORCE_OBJECTS_DIRECTORIES`

## CPP language properties

- `cpdSkipBlocksPattern`: Specifies a start and end delimiter for CPD to completely ignore.
  The delimiters are separated by a pipe `|`. The default skips code
  that is conditionally compiled out. Set this property to empty to disable this.

  This property can also be set via the CLI option `--skip-blocks-pattern`.

## Kotlin language properties

- `auxClasspath`: Classpath on which to find compiled classes for the analysed Kotlin sources,
  including project classes and third-party library JARs.

  This property can also be set via the CLI option `--aux-classpath`.

  Since: 7.26.0  
  Environment variable: `PMD_KOTLIN_AUX_CLASSPATH`

- `xParseTimeoutSeconds`: Timeout in seconds after which the parsing of a single Kotlin source file
  is canceled. This avoids parser hangs for complex files.

  Since: 7.25.0  
  Environment variable: `PMD_KOTLIN_X_PARSE_TIMEOUT_SECONDS`  
  Default: "30"
