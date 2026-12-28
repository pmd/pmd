---
title: PMD Release Notes
permalink: pmd_release_notes.html
keywords: changelog, release notes
---

{% if is_release_notes_processor %}
{% comment %}
This allows to use links e.g. [Basic CLI usage]({{ baseurl }}pmd_userdocs_installation.html) that work both
in the release notes on GitHub (as an absolute url) and on the rendered documentation page (as a relative url).
{% endcomment %}
{% capture baseurl %}https://docs.pmd-code.org/pmd-doc-{{ site.pmd.version }}/{% endcapture %}
{% else %}
{% assign baseurl = "" %}
{% endif %}

## {{ site.pmd.date | date: "%d-%B-%Y" }} - {{ site.pmd.version }}

The PMD team is pleased to announce PMD {{ site.pmd.version }}.

This is a {{ site.pmd.release_type }} release.

{% tocmaker is_release_notes_processor %}

### 🚀️ New and noteworthy
#### Security fixes
All known security vulnerabilities are described in full detail on the page
[PMD Security]({{ baseurl }}pmd_about_security.html). This release, the following
security vulnerabilities were fixed:
*   [GHSA-g9qq-q6c7-6pfr](https://github.com/pmd/pmd/security/advisories/GHSA-g9qq-q6c7-6pfr):
    XSS via unescaped file name in CPD's Markdown format.  
    The CPD `markdown` report format wrote the names of files with duplications into the report without
    escaping. A source file with a crafted name could inject raw HTML, Markdown links or images, or new
    block-level content into the report. If the report is rendered by a Markdown pipeline that passes raw
    HTML or `javascript:` links through, this allows stored XSS for anyone viewing it. This affects setups
    where CPD analyzes untrusted source code (e.g. a pull request from an external contributor) and the
    Markdown report is rendered and published. File names are now escaped for Markdown, so they always
    render as literal text.  
    Affected versions: `net.sourceforge.pmd:pmd-core` >= 7.17.0, <= 7.30.0. If you use the CPD markdown
    report format, it is recommended to upgrade PMD.  
    Reported by [Aditay Kumar](https://github.com/adityasunny06help-coder) (@adityasunny06help-coder).

#### Rule tests fail when a rule cannot be initialized

`RuleTst` in pmd-test now fails a test when the rule under test cannot be initialized, for example
because of an invalid XPath expression. Before, this was only logged and the rule was not run, so a test
that expects no violations passed. If tests of your own rules now fail, see the logged error and fix the rule.

#### ✨ New CPD report format SARIF

CPD can now render its report in the [Static Analysis Results Interchange Format (SARIF)](https://docs.oasis-open.org/sarif/sarif/v2.1.0/sarif-v2.1.0.html)
with `--format sarif`. This allows to upload the found duplications e.g. to GitHub code scanning, the same way
as it is already possible for PMD's report. Each duplication is reported as one result; all occurrences
of the duplicated code are included as locations. See [Report formats for CPD]({{ baseurl }}pmd_userdocs_cpd_report_formats.html#sarif).

#### CPD respects `--relativize-paths-with`

CPD accepted the option `--relativize-paths-with` (`-z`), but ignored it and always reported absolute paths.
Now the paths are rendered relative to the given directories in all report formats, as it is already the case for PMD.
Without this option, CPD still reports absolute paths.

#### Analyzing older Java versions with a newer JDK

If the auxClasspath doesn't contain the Java platform (`jrt-fs.jar` or `rt.jar`), PMD falls back to the classes of the
running JVM. If that JVM is newer than the Java version of the analyzed code, PMD now resolves the platform classes
for the correct version. For example, when running PMD with Java 25 and analyzing code for Java 8, `String#isBlank()`
or `java.lang.Record` are not known anymore. Before, the classes of the newer JVM were used in this case, which
could lead to false positives or negatives. The results of some rules might therefore change. The same
applies if the `jrt-fs.jar` on the auxClasspath belongs to a newer JDK.

If no auxClasspath is configured at all, PMD still uses the classes of the running JVM.

This requires a JDK 11 or later that still supports the older version via `javac --release`. No extra configuration
is needed.

The warning "Adding current platform ... to auxClasspath, which could be the wrong java version" is gone. Instead, PMD
only logs a warning if the Java platform on the auxClasspath really doesn't support the requested Java version.
This warning is now also logged, if the `jrt-fs.jar` on the auxClasspath belongs to an older JDK than the requested
Java version. Note that without an explicitly set version, e.g. via `--use-version`, the latest Java version
supported by PMD is requested. See [Providing the auxiliary classpath]({{ baseurl }}pmd_languages_java.html#providing-the-auxiliary-classpath).

### 🌟️ New and Changed Rules
#### New Rules
*   The new Java rule {% rule java/bestpractices/AssertWithoutMessage %}
    reports assert statements that do not provide a detail message.
*   The new Java rule {% rule java/documentation/MarkdownJavadocBeforeJava23 %}
    reports comments starting with `///`, so they can be reviewed before
    switching to Java 23. The rule stays off for Java 23 and later.
*   The new Java rule {% rule java/bestpractices/TooManyLifecycleMethods %}
    reports classes that use the same test framework lifecycle annotation (such as `@BeforeAll` or `@BeforeEach`)
    on multiple methods. That might make the test setup hard to understand.
*   The new Java rule {% rule java/bestpractices/ReplaceSystemPropertyCalls %}
    reports calls to `System.getProperty()` that can be replaced by using another method,
    such as `System.lineSeparator()` instead of `System.getProperty("line.separator")`.
    Using dedicated methods like that is less prone to typos and improves performance.
*   The new Java rule {% rule java/bestpractices/UseInstanceofPattern %}
    reports casts that can be replaced by a pattern variable from a JEP 394
    instanceof check.
*   The new Java rule {% rule java/codestyle/UnnecessaryStringConcatenation %}
    reports empty string literals that can be removed from a concatenation without
    changing its value, e.g. `"" + s + " suffix"` instead of `s + " suffix"`.
    It also reports `s += ""` if `s` is a local variable known to hold a non-null string.
    Empty strings needed to convert a value to a string, e.g. `"" + 1`, are not reported.

#### Changed Rules
*   The Apex rule {% rule apex/security/ApexSOQLInjection %} now reports violations on the
    whole `Database.query` / `Database.countQuery` call instead of on the unsafe variable.
    The rule message now names the unsafe variable, e.g.
    "Avoid untrusted/unescaped variables in DML query: userToContactLookupField".
    Because both the location and the message change, existing `// NOPMD` comments may need
    to move to the first line of the call. Baselines or tools that match violations by message
    or line will show these as new violations.
*   The Java rule {%rule java/errorprone/AvoidBranchingStatementAsLastInLoop %} now also reports
    `throw` statements in loops. The rule now provides a new property `checkThrowLoopTypes` that determines
    in which loops should the `throw` statements be reported.
*   The property `ignoredAnnotations` of the rule {% rule java/codestyle/UnnecessaryConstructor %} is now
    deprecated and no longer has any effect. The rule now ignores constructors annotated with any annotation
    other than @<!-- -->SuppressWarnings.
*   The Java rule {% rule java/errorprone/CloseResource %} has a new optional property,
    `requiredResourceMethodPatterns`, to require closing resources returned by selected methods
    even when their types or factory methods are otherwise allowed. This can distinguish
    resource-backed streams from ordinary streams without removing the general stream exemption.
    By default, the property contains the methods from `java.nio.file.Files` that return streams
    that must be closed.
*   The Java rule {% rule java/documentation/CommentRequired %} is now easier to configure, and its defaults have changed:
    *   By default, only public and protected elements are reported. The new property `minimumVisibility`
        changes this threshold.
    *   The rule now uses the effective visibility of elements: a public method in a private class is treated as private.
    *   Records and annotation types are now checked as well. The new property `typeCommentRequirement` covers all types:
        classes, interfaces, enums, records and annotation types.
    *   The new property `methodCommentRequirement` covers methods and constructors of any visibility.
    *   The new property value `whenVisible` requires comments only for elements with at least the `minimumVisibility`.
        The value `required` applies at any visibility.
    *   The properties `classCommentRequirement`, `enumCommentRequirement`, `publicMethodCommentRequirement`,
        `protectedMethodCommentRequirement` and `packageMethodCommentRequirement` are deprecated. They still work for
        the elements they name, but the new defaults and the use of effective visibility also apply to existing
        configurations. They can't be combined with `minimumVisibility` or their replacement property, or be set
        to `whenVisible`.
    *   To still require comments for types and fields of any visibility, set `typeCommentRequirement` and
        `fieldCommentRequirement` to `required`. If you still use `classCommentRequirement` or
        `enumCommentRequirement`, set both of these to `required` instead of `typeCommentRequirement`.
*   The Java rule {% rule java/errorprone/ReplaceJavaUtilDate %} has a new property `reportSqlTypes`.
    By default, the rule still reports `java.sql.Date`, `java.sql.Time`, `java.sql.Timestamp` and their
    subtypes. Set the property to `false` to allow these types, e.g. in JDBC code.

### 🐛️ Fixed Issues
* core
    * [#4632](https://github.com/pmd/pmd/issues/4632): \[core] CPD SARIF support
    * [#6236](https://github.com/pmd/pmd/issues/6236): \[core] Log "No files to analyze." message on INFO instead of warning
    * [#6869](https://github.com/pmd/pmd/issues/6869): \[core] AssertionError in DeterministicOutputListenerWrapper.close() under high file/violation count with multithreading
    * [#7306](https://github.com/pmd/pmd/issues/7306): \[core] IntelliJ and DeterministicOutputListenerWrapperTest
    * [#7482](https://github.com/pmd/pmd/issues/7482): \[core] XPath: declare the standard prefix map
    * [#7484](https://github.com/pmd/pmd/issues/7484): \[core] Report Format XSLT with pmd-nicerhtml.xsl uses deprecated `name` attribute for links
    * [#7570](https://github.com/pmd/pmd/issues/7570): \[core] CPD ignores --relativize-paths-with
* cli
    * [#7468](https://github.com/pmd/pmd/issues/7468): \[cli] Random "An unknown exception occurred" errors when the progress bar writes to a non-interactive output (StringIndexOutOfBoundsException in ProgressBarUtil) 
* doc
    * [#7470](https://github.com/pmd/pmd/issues/7470): \[doc] Use html-proofer for the website
* apex-bestpractices
    * [#7332](https://github.com/pmd/pmd/issues/7332): \[apex] QueueableWithoutFinalizer: False negative when Queueable/QueueableContext is qualified with System namespace
* apex-design
    * [#6261](https://github.com/pmd/pmd/issues/6261): \[apex] AvoidBooleanMethodParameters: False positive on getter and setter
* apex-security
    * [#4019](https://github.com/pmd/pmd/issues/4019): \[apex] ApexCRUDViolation: False negative inside of DML inside property getter/setter
    * [#5463](https://github.com/pmd/pmd/issues/5463): \[apex] ApexCRUDViolation: False negative for SOQL inside property getter/setter
    * [#5511](https://github.com/pmd/pmd/issues/5511): \[apex] ApexSharingViolations violation for classes without modifiers includes all lines as location of the violation
    * [#5633](https://github.com/pmd/pmd/issues/5633): \[apex] ApexCRUDViolation: False positive due to SObject name case sensitive check
    * [#5734](https://github.com/pmd/pmd/issues/5734): \[apex] ApexSOQLInjection: Violation range should cover the whole method call
    * [#6624](https://github.com/pmd/pmd/issues/6624): \[apex] ApexCRUDViolation: False negative for DML on list-indexed element
* go
    * [#6235](https://github.com/pmd/pmd/issues/6235): \[go] Go tokenizer doesn't recognize tilde syntax for specifying underlying types
* java
    * [#4436](https://github.com/pmd/pmd/issues/4436): \[java] \[7.0-rc1] Processing errors: Disambiguation pass should resolve everything except qualified ctor calls
    * [#5794](https://github.com/pmd/pmd/issues/5794): \[java] Error parsing Java class with 7.14.0 (Disambiguation pass...)
    * [#7147](https://github.com/pmd/pmd/issues/7147): \[java] Protected access check ignores enclosing classes, the qualifier type and the constructor form
    * [#7152](https://github.com/pmd/pmd/issues/7152): \[java] Type-name-qualified invocation filters out instance methods before overload resolution
    * [#7266](https://github.com/pmd/pmd/issues/7266): \[java] Class file streams opened by `AsmSymbolResolver` are never closed, and `ResolutionFailure.UNKNOWN` keeps the whole type system reachable
    * [#7392](https://github.com/pmd/pmd/issues/7392): \[java] PMD 7.29.0 fails to resolve a switch pattern variable passed to an anonymous class constructor
    * [#7394](https://github.com/pmd/pmd/issues/7394): \[java] ParseException for a record declared in an annotation interface
    * [#7475](https://github.com/pmd/pmd/issues/7475): \[java] Processing error "Disambiguation pass should resolve everything except qualified ctor calls" for a class with a static on-demand import of itself and an implements clause
    * [#7565](https://github.com/pmd/pmd/issues/7565): \[java] Error for record with Lombok Builder and annotated component
* java-bestpractices
    * [#2132](https://github.com/pmd/pmd/issues/2132): \[java] New rule for simplifiable system property access: ReplaceSystemPropertyCalls
    * [#2616](https://github.com/pmd/pmd/issues/2616): \[java] New rule: TooManyLifecycleMethods in unit tests
    * [#2949](https://github.com/pmd/pmd/issues/2949): \[java] New rule: AssertWithoutMessage
    * [#4781](https://github.com/pmd/pmd/issues/4781): \[java] JUnitTestsShouldIncludeAssert: False positive with BDDMockito's then()
    * [#5665](https://github.com/pmd/pmd/issues/5665): \[java] Example of GuardLogStatement is not applicable to Slf4j
    * [#5761](https://github.com/pmd/pmd/issues/5761): \[java] New rule: UseInstanceofPattern
    * [#7269](https://github.com/pmd/pmd/issues/7269): \[java] UnusedAssignment: False negative when a lambda parameter is overwritten before it is read
    * [#7308](https://github.com/pmd/pmd/issues/7308): \[java] MethodReturnsInternalArray: document that private methods are not checked
    * [#7310](https://github.com/pmd/pmd/issues/7310): \[java] UnusedAssignment: False positive for i++ in a do-while condition
    * [#7338](https://github.com/pmd/pmd/issues/7338): \[java] UnusedAssignment: False positive on conditionally overwritten field when method exits via return
    * [#7341](https://github.com/pmd/pmd/issues/7341): \[java] ArrayIsStoredDirectly: False negative when arrays stored through a generic accessor
    * [#7425](https://github.com/pmd/pmd/issues/7425): \[java] UnusedAssignment: False negative when a variable is reassigned in every branch of a total switch
* java-codestyle
    * [#3791](https://github.com/pmd/pmd/issues/3791): \[java] UnnecessaryConstructor: False positive with annotated ctor
    * [#7331](https://github.com/pmd/pmd/issues/7331): \[java] New Rule: Unnecessary string concatenation
    * [#7595](https://github.com/pmd/pmd/issues/7595): \[java] LambdaCanBeMethodReference: False positive when the receiver contains a method call
* java-design
    * [#4022](https://github.com/pmd/pmd/issues/4022): \[java] ImmutableField: False negative when only assigned in non-static initializer
    * [#4547](https://github.com/pmd/pmd/issues/4547): \[java] ImmutableField: False negative on static field
    * [#5610](https://github.com/pmd/pmd/issues/5610): \[java] FinalFieldCouldBeStatic: False positive on some fields annotated with Mockito Spy
    * [#7328](https://github.com/pmd/pmd/issues/7328): \[java] CollapsibleIfStatements: False negative when a bare block separates the two if statements
* java-documentation
    * [#4515](https://github.com/pmd/pmd/issues/4515): \[java] CommentRequired: False negative for annotations and records
    * [#4570](https://github.com/pmd/pmd/issues/4570): \[java] CommentRequired: Private classes and members should not be flagged by default
    * [#7057](https://github.com/pmd/pmd/issues/7057): \[java] New rule: MarkdownJavadocBeforeJava23
* java-errorprone
    * [#2261](https://github.com/pmd/pmd/issues/2261): \[java] AvoidBranchingStatements: False negative for throw in loops 
    * [#4469](https://github.com/pmd/pmd/issues/4469): \[java] DoNotTerminateVM: False negative when system exit in lambda
    * [#6562](https://github.com/pmd/pmd/issues/6562): \[java] CloseResource: Disallow allowedResourceTypes classes returned by certain methods
    * [#6629](https://github.com/pmd/pmd/issues/6629): \[java] ImplicitSwitchFallThrough: Improve documentation of fallthrough comment behavior
    * [#7270](https://github.com/pmd/pmd/issues/7270): \[java] CloseResource: False negative when a resource declared inside a lambda body
    * [#7278](https://github.com/pmd/pmd/issues/7278): \[java] FinalizeOnlyCallsSuperFinalize: False negative when super.finalize() is inside a bare block
    * [#7309](https://github.com/pmd/pmd/issues/7309): \[java] TestClassWithoutTestCases: document that abstract classes and interfaces are not checked
    * [#7554](https://github.com/pmd/pmd/pull/7554): \[java] ReplaceJavaUtilDate: Make JDBC date type reports configurable
* java-performance
    * [#3775](https://github.com/pmd/pmd/issues/3775): \[java] ConsecutiveAppendsShouldReuse: False negative when .append is wrapped by brace
    * [#7271](https://github.com/pmd/pmd/issues/7271): \[java] UseStringBufferForStringAppends: False negative when append inside a forEach lambda
    * [#7276](https://github.com/pmd/pmd/issues/7276): \[java] UseArraysAsList: False negative when List.add call is inside a bare block or without a block
* java-security
    * [#7329](https://github.com/pmd/pmd/issues/7329): \[java] InsecureCryptoIv / HardCodedCryptoKey: False negative with qualified field access (e.g. this.field)
* kotlin
    * [#7345](https://github.com/pmd/pmd/pull/7345): \[kotlin] Add @<!-- -->TypeName to MultiVariableDeclaration
    * [#7538](https://github.com/pmd/pmd/pull/7538): \[kotlin] Update kotlin-type-mapper to 0.9.0
* test
    * [#7483](https://github.com/pmd/pmd/issues/7483): \[test] RuleTst does not fail when a rule cannot be initialized

### 🚨️ API Changes
#### Experimental API
* core
    * {% jdoc !!core::cpd.CPDReportRenderer#getOutputCharset() %}: CPD renderers can now define the charset in
      which the report is written. The new SARIF renderer uses it to always write UTF-8. The default is still
      the platform default charset.
    * {% jdoc !ac!core::util.AuxClasspathLoader#create(int,java.lang.String) %}: Creates an AuxClasspathLoader for
      a specific Java version. If the Java platform on the classpath is newer, the classes of the requested version are
      loaded, if possible. Use {% jdoc !!core::util.AuxClasspathLoader#verifyJavaVersion() %} to
      check whether the requested version is supported.
* kotlin
    * The new {% jdoc kotlin::lang.kotlin.ast.KtMultiVariableDeclarationAttributes %} gives
      `MultiVariableDeclaration` nodes, the pattern `(a, b)` of `val (a, b) = ...`, `for ((a, b) in ...)`
      and `{ (a, b) -> ... }`, a `@TypeName` attribute: the type of the destructured value as a whole,
      e.g. `kotlin.Pair<kotlin.Int, kotlin.String>`. The types of the components stay on their
      `VariableDeclaration` nodes. The XPath functions `pmd-kotlin:typeIs`, `pmd-kotlin:typeIsExactly`
      and `pmd-kotlin:isNullable` support `MultiVariableDeclaration` nodes as well.
    * {% jdoc_old kotlin::lang.kotlin.ast.KtForStatementAttributes %} has been removed, and `ForStatement`
      nodes no longer have a `@TypeName` attribute. `pmd-kotlin:typeIs`, `pmd-kotlin:typeIsExactly` and
      `pmd-kotlin:isNullable` no longer match a `ForStatement` by the type of its loop variable, nor a lambda
      by the type of its parameters. Query the variables instead: `//ForStatement/VariableDeclaration` for a
      loop variable, `//ForStatement/MultiVariableDeclaration` for a destructured element, e.g.
      `//ForStatement/MultiVariableDeclaration[pmd-kotlin:typeIs('kotlin.Pair')]`, and
      `//LambdaParameter/VariableDeclaration` for a lambda parameter.

#### Deprecations
* core
    * {% jdoc !ac!core::util.AuxClasspathLoader#create(java.lang.String) %} has been deprecated.
      Use {% jdoc !ac!core::util.AuxClasspathLoader#create(int,java.lang.String) %} instead.
    * {% jdoc !!core::renderers.HTMLRenderer#renderBody(java.io.PrintWriter,net.sourceforge.pmd.reporting.Report) %} has been deprecated.
      It was only used to allow SummaryHTMLRenderer access to HTMLRenderers internals. This has now been refactored.
    * {% jdoc !!core::renderers.Renderer#flush() %} has been renamed to {% jdoc core::renderers.Renderer#close() %}.
      The old name has been deprecated and will remain available until PMD 8.
    * {% jdoc !!core::renderers.AbstractRenderer#flush() %} has been renamed to {% jdoc core::renderers.AbstractRenderer#close() %}.
      The old name has been deprecated and will remain available until PMD 8.
* java
    * {% jdoc !!java::lang.java.types.TypeOps#getMethodsOf(java::lang.java.types.JTypeMirror,java.lang.String,boolean,java::lang.java.symbols.JClassSymbol) %}
      has been deprecated. This method does not compute the candidate methods of a qualified method call correctly (JLS 15.12.2.1):
      with `staticOnly` it leaves out instance methods, and without it it returns accessible methods that are not members of the type.
      To find the method a call resolves to, use {% jdoc !!java::lang.java.ast.ASTMethodCall#getMethodType() %}. There is no replacement.
    * {% jdoc !!java::lang.java.types.TypeOps#accessibleMethodFilter(java.lang.String,java::lang.java.symbols.JClassSymbol) %},
      {% jdoc !!java::lang.java.types.TypeOps#lazyFilterAccessible(java.util.List,java::lang.java.symbols.JClassSymbol) %} and
      {% jdoc !!java::lang.java.types.TypeOps#filterAccessible(java.util.List,java::lang.java.symbols.JClassSymbol) %}
      have been deprecated. They do not check protected access correctly (JLS 6.6.2). To find the method that a call
      or method reference resolves to, use {% jdoc java::lang.java.ast.InvocationNode#getMethodType() %} or
      {% jdoc java::lang.java.ast.ASTMethodReference#getReferencedMethod() %}. There is no replacement.

#### Other API changes
* core
    * The built-in rulesets and categories have moved inside the jar files from `category/<lang>/*.xml`
      and `rulesets/<lang>/*.xml` to `META-INF/pmd/category/<lang>/*.xml` and `META-INF/pmd/rulesets/<lang>/*.xml`.
      This prepares PMD for the Java Module System: resources under `META-INF` are not encapsulated
      by named modules, so the language modules won't need to open their ruleset directories (e.g. `opens category.java;`)
      once they become named modules.

      Ruleset references don't change: `category/java/bestpractices.xml`, `rulesets/java/quickstart.xml`
      or `category/java/bestpractices.xml/UnusedPrivateField` still work, both on the command line and in
      custom rulesets. If a resource isn't found under its given name, PMD also looks under `META-INF/pmd/`.

      You need to adjust your setup only if your tool reads these files directly from the classpath (e.g.
      `getResourceAsStream("category/java/categories.properties")`) instead of using
      {% jdoc core::lang.rule.RuleSetLoader %}, or if you reference the files by their source location on GitHub
      (`.../src/main/resources/category/...`).
    * {% jdoc !!core::PmdAnalysis#create(core::PMDConfiguration) %} now always sets the language version in the
      language properties to the version that is used to parse the files. Before, these versions could be different,
      which means for Java, that the types were resolved for the wrong Java version.

      If you set the version only via
      {% jdoc !!core::lang.LanguagePropertyBundle#setLanguageVersion(java.lang.String) %}, it is now overridden. Use
      {% jdoc !!core::AbstractConfiguration#setDefaultLanguageVersion(core::lang.LanguageVersion) %} instead.
* kotlin
    * pmd-kotlin no longer depends on `kotlin-compiler-embeddable`. The Kotlin compiler is now embedded in
      kotlin-type-mapper and loaded in a private class loader. This avoids class conflicts when PMD is
      integrated into tools that ship their own Kotlin compiler, such as IDE plugins, and makes the binary
      distribution about 18 MB smaller.

### ✨️ Merged pull requests
<!-- content will be automatically generated, see /do-release.sh -->
* [#7083](https://github.com/pmd/pmd/pull/7083): \[go] Fix #6235: Go tokenizer doesn't recognize tilde syntax for specifying underlying types  - [Ethan Stoner](https://github.com/ethanstoner) (@ethanstoner)
* [#7200](https://github.com/pmd/pmd/pull/7200): \[java] Fix #4515, #4570: CommentRequired - new properties `minimumVisibility` and `methodCommentRequirement` - [Zbynek Konecny](https://github.com/zbynek) (@zbynek)
* [#7226](https://github.com/pmd/pmd/pull/7226): \[apex] Fix #6261: Exclude property accessors from AvoidBooleanMethodParameters - [Nihal Gupta](https://github.com/behalnihal) (@behalnihal)
* [#7241](https://github.com/pmd/pmd/pull/7241): \[java] Lombok: support `@<!-- -->Builder` on types - [Vincent Potuček](https://github.com/Pankraz76) (@Pankraz76)
* [#7268](https://github.com/pmd/pmd/pull/7268): \[apex] Fix #5734: Report SOQL injection violations at query calls - [João Gabriel Alves Junior](https://github.com/Gabrieljr42) (@Gabrieljr42)
* [#7272](https://github.com/pmd/pmd/pull/7272): \[java] Fix #7269: Track initial lambda parameter assignments - [João Gabriel Alves Junior](https://github.com/Gabrieljr42) (@Gabrieljr42)
* [#7273](https://github.com/pmd/pmd/pull/7273): \[java] Fix #7270: CloseResource checks inside lambdas - [João Gabriel Alves Junior](https://github.com/Gabrieljr42) (@Gabrieljr42)
* [#7282](https://github.com/pmd/pmd/pull/7282): \[java] Fix #7266: Close class file streams and stop retaining the type system - [t-gergely](https://github.com/t-gergely) (@t-gergely)
* [#7284](https://github.com/pmd/pmd/pull/7284): \[java] Fix #7276: UseArraysAsList through bare blocks - [kayokoi Zhang](https://github.com/wozhenbang2004) (@wozhenbang2004)
* [#7285](https://github.com/pmd/pmd/pull/7285): \[java] Fix #7278: Handle bare blocks in finalizer rules - [kayokoi Zhang](https://github.com/wozhenbang2004) (@wozhenbang2004)
* [#7296](https://github.com/pmd/pmd/pull/7296): \[core] Fix #6869: Don't hide analysis Error behind AssertionError - [Andreas Dangel](https://github.com/adangel) (@adangel)
* [#7298](https://github.com/pmd/pmd/pull/7298): \[core] Rename Renderer.flush() to Renderer.close() - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7299](https://github.com/pmd/pmd/pull/7299): \[java] Fix #7152: Consider instance methods for type-name-qualified calls - [sary](https://github.com/saryn17) (@saryn17)
* [#7305](https://github.com/pmd/pmd/pull/7305): \[java] Remove InefficientStringBufferingRule.isInStringBufferOperationChain() - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7307](https://github.com/pmd/pmd/pull/7307): \[java] Fix #7271: UseStringBufferForStringAppends: report appends inside forEach lambdas - [Mohd Azmaan](https://github.com/MohdAzmaan1) (@MohdAzmaan1)
* [#7312](https://github.com/pmd/pmd/pull/7312): \[java] Fix #7310: UnusedAssignment false positive for increment in do-while condition - [dodoshell](https://github.com/dodoshell) (@dodoshell)
* [#7315](https://github.com/pmd/pmd/pull/7315): \[java] Fix #7147: Check protected access as in JLS 6.6.2 - [sary](https://github.com/saryn17) (@saryn17)
* [#7330](https://github.com/pmd/pmd/pull/7330): \[java] Fix #7329: Resolve this-qualified fields in InsecureCryptoIv and HardCodedCryptoKey - [dodoshell](https://github.com/dodoshell) (@dodoshell)
* [#7332](https://github.com/pmd/pmd/pull/7332): \[apex] QueueableWithoutFinalizer: False negative when Queueable/QueueableContext is qualified with System namespace - [ahmedmonsef184](https://github.com/ahmedmonsef184) (@ahmedmonsef184)
* [#7333](https://github.com/pmd/pmd/pull/7333): \[apex] Fix #6624: ApexCRUDViolation: report DML on a list element accessed by index - [ahmedmonsef184](https://github.com/ahmedmonsef184) (@ahmedmonsef184)
* [#7335](https://github.com/pmd/pmd/pull/7335): \[java] Fix #7308: Document private method behavior in MethodReturnsInternalArray - [sahithib20](https://github.com/sahithib20) (@sahithib20)
* [#7336](https://github.com/pmd/pmd/pull/7336): \[java] Fix #7328: CollapsibleIfStatements: report nested if behind bare blocks - [Aditya Nikam](https://github.com/adityaanikam) (@adityaanikam)
* [#7337](https://github.com/pmd/pmd/pull/7337): \[core] Untangle HTML renderers and fix two bugs on the way - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7343](https://github.com/pmd/pmd/pull/7343): \[java] Prefix comments about incomplete auxclasspath workarounds - [Andreas Dangel](https://github.com/adangel) (@adangel)
* [#7345](https://github.com/pmd/pmd/pull/7345): \[kotlin] Add @<!-- -->TypeName to MultiVariableDeclaration - [Peter Paul Bakker](https://github.com/stokpop) (@stokpop)
* [#7346](https://github.com/pmd/pmd/pull/7346): \[core] Fix #7306: Don't close System.out in DeterministicOutputListenerWrapperTest - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7349](https://github.com/pmd/pmd/pull/7349): \[test] build: replace pmd-core test-jar with new module pmd-lang-dummy - [Andreas Dangel](https://github.com/adangel) (@adangel)
* [#7353](https://github.com/pmd/pmd/pull/7353): \[java] Follow-Up on #7048: Add tests to AvoidDuplicateLiterals.xml, PrimitiveWrapperInstantiation.xml and SuspiciousOctalEscape.xml - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7354](https://github.com/pmd/pmd/pull/7354): \[java] Fix #7331: New rule UnnecessaryStringConcatenation - [Ashfaq Riyaldeen](https://github.com/Ashfaq-Riyaldeen) (@Ashfaq-Riyaldeen)
* [#7365](https://github.com/pmd/pmd/pull/7365): \[java] Fix #7057: New rule: MarkdownJavadocBeforeJava23 - [Noor Ahmadi](https://github.com/noor-ahmadi) (@noor-ahmadi)
* [#7374](https://github.com/pmd/pmd/pull/7374): \[java] Fix #3775: Detect consecutive appends across single-statement blocks - [kayokoi Zhang](https://github.com/wozhenbang2004) (@wozhenbang2004)
* [#7377](https://github.com/pmd/pmd/pull/7377): \[java] Fix #7341: ArrayIsStoredDirectly follows local variables and generic calls and consistently excludes static fields - [jantrw](https://github.com/jantrw) (@jantrw)
* [#7378](https://github.com/pmd/pmd/pull/7378): \[java] Fix #7309: Update documentation, fix TestFrameworksUtil.isJUnit5NestedClass - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7379](https://github.com/pmd/pmd/pull/7379): \[java] Fix #7338: UnusedAssignment false positive on field store before return in or after finally - [dev_Hakaze](https://github.com/arimu1) (@arimu1)
* [#7391](https://github.com/pmd/pmd/pull/7391): \[apex] Fix #5633: ApexCRUDViolation: Ignore case of object names in CRUD checks - [Disha](https://github.com/disha94-sf) (@disha94-sf)
* [#7395](https://github.com/pmd/pmd/pull/7395): \[java] Fix #7394: Support record declarations in annotation interfaces - [Mark Michaelis](https://github.com/mmichaelis-cm) (@mmichaelis-cm)
* [#7397](https://github.com/pmd/pmd/pull/7397): \[java] Fix #7392: Resolve switch patterns before constructor inference - [爱星](https://github.com/CEXpp) (@CEXpp)
* [#7400](https://github.com/pmd/pmd/pull/7400): \[test] build: replace kotlin-test-junit with kotlin-test-junit5 - [Andreas Dangel](https://github.com/adangel) (@adangel)
* [#7401](https://github.com/pmd/pmd/pull/7401): \[java] Fix #4436, #5794: "Disambiguation pass should resolve everything except qualified ctor calls" - [Clément Fournier](https://github.com/oowekyala) (@oowekyala)
* [#7402](https://github.com/pmd/pmd/pull/7402): \[apex] Fix #4019, #5463: ApexCRUDViolation false negative in property accessors - [Vincent Potuček](https://github.com/Pankraz76) (@Pankraz76)
* [#7403](https://github.com/pmd/pmd/pull/7403): \[java] Fix #5761: New rule: UseInstanceofPattern - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7406](https://github.com/pmd/pmd/pull/7406): \[java] Fix #4469: DoNotTerminateVM: handle lambdas, anonymous classes, and method references consistently - [José Toledo](https://github.com/jtoledo3970) (@jtoledo3970)
* [#7415](https://github.com/pmd/pmd/pull/7415): \[java] Fix #2949: New rule: AssertWithoutMessage - [Zbynek Konecny](https://github.com/zbynek) (@zbynek)
* [#7417](https://github.com/pmd/pmd/pull/7417): \[apex] Fix #5511: Report only the class name for ApexSharingViolations - [Disha](https://github.com/disha94-sf) (@disha94-sf)
* [#7418](https://github.com/pmd/pmd/pull/7418): \[java] Fix #3791: Preserve annotated constructors - [Belal Embaby](https://github.com/Bembaby) (@Bembaby)
* [#7419](https://github.com/pmd/pmd/pull/7419): \[java] Fix #2261: AvoidBranchingStatementAsLastInLoopRule: false negative for throw in loops - [Zbynek Konecny](https://github.com/zbynek) (@zbynek)
* [#7426](https://github.com/pmd/pmd/pull/7426): \[java] Fix #7425: UnusedAssignment false negative when all switch branches reassign - [markxu](https://github.com/markjoin123) (@markjoin123)
* [#7427](https://github.com/pmd/pmd/pull/7427): \[java] UnsynchronizedStaticFormatter: Add testcase for #4688 - [Zbynek Konecny](https://github.com/zbynek) (@zbynek)
* [#7431](https://github.com/pmd/pmd/pull/7431): \[java] Fix #2616: New rule: TooManyLifecycleMethods in unit tests - [Zbynek Konecny](https://github.com/zbynek) (@zbynek)
* [#7439](https://github.com/pmd/pmd/pull/7439): \[java] Fix #4781: UnitTestShouldIncludeAssert: Treat BDDMockito then().should() as assertion - [Asım Mirza Çiftler](https://github.com/Asimmirzac) (@Asimmirzac)
* [#7440](https://github.com/pmd/pmd/pull/7440): \[java] Fix #2132: New rule ReplaceSystemPropertyCalls - [Zbynek Konecny](https://github.com/zbynek) (@zbynek)
* [#7442](https://github.com/pmd/pmd/pull/7442): \[apex] Prepare deprecation of asCtx in pmd-apex (part of #4814) - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7443](https://github.com/pmd/pmd/pull/7443): Configure wget to retry - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7450](https://github.com/pmd/pmd/pull/7450): \[core] Fix #4632: Add SARIF renderer for CPD - [Matthias Bünger](https://github.com/Bukama) (@Bukama)
* [#7451](https://github.com/pmd/pmd/pull/7451): \[java] Fix #6629: ImplicitSwitchFallThrough: Clarify fall-through comment placement for braced switch cases - [Amrit Kang](https://github.com/amritkang165) (@amritkang165)
* [#7452](https://github.com/pmd/pmd/pull/7452): \[java] Fix #6562: Add required resource method patterns to CloseResource - [Amrit Kang](https://github.com/amritkang165) (@amritkang165)
* [#7453](https://github.com/pmd/pmd/pull/7453): \[docs] repair merge fail in release notes - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7460](https://github.com/pmd/pmd/pull/7460): \[java] remove minimumLanguageVersion from ReplaceSystemPropertyCalls - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7469](https://github.com/pmd/pmd/pull/7469): \[cli] Fix #7468: Serialize non-interactive progress-bar updates - [markxu](https://github.com/markjoin123) (@markjoin123)
* [#7471](https://github.com/pmd/pmd/pull/7471): \[chore] Update typos.toml - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7472](https://github.com/pmd/pmd/pull/7472): \[doc] Fix #7470, #7484: Use html-proofer to check links - [Zbynek Konecny](https://github.com/zbynek) (@zbynek)
* [#7473](https://github.com/pmd/pmd/pull/7473): \[ci] PR automation: Adjust PR title and milestone fixed issues - [Andreas Dangel](https://github.com/adangel) (@adangel)
* [#7474](https://github.com/pmd/pmd/pull/7474): \[doc] Update release notes and quickstart ruleset - [Andreas Dangel](https://github.com/adangel) (@adangel)
* [#7478](https://github.com/pmd/pmd/pull/7478): \[java] Follow-up to #7452: Add defaults for requiredResourceMethodPatterns property of CloseResourceRule - [Sören Glimm](https://github.com/UncleOwen) (@UncleOwen)
* [#7479](https://github.com/pmd/pmd/pull/7479): \[java] Fix #5610: FinalFieldCouldBeStatic: Ignore fields annotated with Mockito's `@<!-- -->Spy` - [Staff engineer](https://github.com/alphaNumericEntity) (@alphaNumericEntity)
* [#7480](https://github.com/pmd/pmd/pull/7480): \[core] refactor: move rulesets and categories to META-INF/pmd/ - [Andreas Dangel](https://github.com/adangel) (@adangel)
* [#7495](https://github.com/pmd/pmd/pull/7495): \[java] Fix #4022: ImmutableField: Consider assignments in instance initializers - [Pranav N](https://github.com/PranavNagaraji) (@PranavNagaraji)
* [#7499](https://github.com/pmd/pmd/pull/7499): \[java] Fix #5665: GuardLogStatement: Show the SLF4J fluent API in the example - [Pranav N](https://github.com/PranavNagaraji) (@PranavNagaraji)
* [#7506](https://github.com/pmd/pmd/pull/7506): \[core] Fix #6236: Log empty PMD analyses at INFO - [Dmytro Shubchynskyi](https://github.com/Shubchynskyi) (@Shubchynskyi)
* [#7508](https://github.com/pmd/pmd/pull/7508): \[test] Fix #7483: RuleTst fails when a rule cannot be initialized - [Peter Paul Bakker](https://github.com/stokpop) (@stokpop)
* [#7509](https://github.com/pmd/pmd/pull/7509): \[core] Fix #7482: XPath: declare the standard prefix map - [Peter Paul Bakker](https://github.com/stokpop) (@stokpop)
* [#7511](https://github.com/pmd/pmd/pull/7511): \[java] Fix #4547: ImmutableField: Report static fields that are never written - [Pranav N](https://github.com/PranavNagaraji) (@PranavNagaraji)
* [#7530](https://github.com/pmd/pmd/pull/7530): \[ci] Cache Maven wrapper - [Andreas Dangel](https://github.com/adangel) (@adangel)
* [#7533](https://github.com/pmd/pmd/pull/7533): \[doc] Do not update gems as part of documentation build - [Zbynek Konecny](https://github.com/zbynek) (@zbynek)
* [#7538](https://github.com/pmd/pmd/pull/7538): \[kotlin] Update kotlin-type-mapper to 0.9.0 - [Peter Paul Bakker](https://github.com/stokpop) (@stokpop)
* [#7542](https://github.com/pmd/pmd/pull/7542): chore: fix chained .append() continuation indentation in pmd-core - [Hrushikesh Ramilla](https://github.com/Hrushikesh-ramilla) (@Hrushikesh-ramilla)
* [#7554](https://github.com/pmd/pmd/pull/7554): \[java] ReplaceJavaUtilDate: Make JDBC date type reports configurable - [litoxe](https://github.com/litoxe) (@litoxe)
* [#7566](https://github.com/pmd/pmd/pull/7566): \[java] Fix #7565: Error for record with Lombok Builder and annotated component - [Raj Chhetri](https://github.com/therajchhetri) (@therajchhetri)
* [#7571](https://github.com/pmd/pmd/pull/7571): \[core] Fix #7570: CPD: Respect --relativize-paths-with - [Andreas Dangel](https://github.com/adangel) (@adangel)
* [#7581](https://github.com/pmd/pmd/pull/7581): \[java] Use the correct Java platform classes for older Java versions (ct.sym) - [Andreas Dangel](https://github.com/adangel) (@adangel)
* [#7596](https://github.com/pmd/pmd/pull/7596): \[java] Fix #7595: LambdaCanBeMethodReference: False positive when the receiver contains a method call - [Raphael Vullriede](https://github.com/rvullriede) (@rvullriede)
* [#7601](https://github.com/pmd/pmd/pull/7601): \[core] CPD MarkdownRenderer: Properly escape file names - [Andreas Dangel](https://github.com/adangel) (@adangel)

### 📦️ Dependency updates
<!-- content will be automatically generated, see /do-release.sh -->
* [#7398](https://github.com/pmd/pmd/pull/7398): Bump PMD from 7.29.0 to 7.30.0
* [#7408](https://github.com/pmd/pmd/pull/7408): chore(deps): bump org.codehaus.mojo:extra-enforcer-rules from 1.12.1 to 1.13.0
* [#7410](https://github.com/pmd/pmd/pull/7410): chore(deps-dev): bump org.codehaus.mojo:versions-maven-plugin from 2.25.2 to 2.25.3
* [#7412](https://github.com/pmd/pmd/pull/7412): chore(deps): bump ruby/setup-ruby from 1.343.0 to 1.345.0
* [#7414](https://github.com/pmd/pmd/pull/7414): chore(deps-dev): bump all-contributors-cli from 7.0.3 to 7.0.4
* [#7413](https://github.com/pmd/pmd/pull/7413): chore(deps): bump actions/create-github-app-token from 3.3.0 to 3.4.0
* [#7420](https://github.com/pmd/pmd/pull/7420): chore(deps): bump org.apache.groovy:groovy from 5.1.3 to 5.1.4
* [#7422](https://github.com/pmd/pmd/pull/7422): chore(deps): bump org.mockito:mockito-core from 5.24.0 to 5.25.0
* [#7424](https://github.com/pmd/pmd/pull/7424): chore(deps): bump com.github.siom79.japicmp:japicmp-maven-plugin from 0.27.0 to 0.28.0
* [#7428](https://github.com/pmd/pmd/pull/7428): chore(deps): bump addressable from 2.9.1 to 2.10.0 in /docs
* [#7454](https://github.com/pmd/pmd/pull/7454): chore(deps): bump org.codehaus.mojo:exec-maven-plugin from 3.7.0 to 3.8.0
* [#7455](https://github.com/pmd/pmd/pull/7455): chore(deps): bump org.codehaus.mojo:build-helper-maven-plugin from 3.8.0 to 3.9.0
* [#7456](https://github.com/pmd/pmd/pull/7456): chore(deps): bump com.puppycrawl.tools:checkstyle from 14.4.0 to 14.5.0
* [#7463](https://github.com/pmd/pmd/pull/7463): chore(deps): bump ruby/setup-ruby from 1.345.0 to 1.348.0
* [#7464](https://github.com/pmd/pmd/pull/7464): chore(deps-dev): bump org.codehaus.mojo:versions-maven-plugin from 2.25.3 to 2.26.0
* [#7465](https://github.com/pmd/pmd/pull/7465): chore(deps): bump crate-ci/typos from 1.52.2 to 1.53.0
* [#7467](https://github.com/pmd/pmd/pull/7467): chore(deps-dev): bump io.github.git-commit-id:git-commit-id-maven-plugin from 10.0.1 to 10.0.2
* [#7513](https://github.com/pmd/pmd/pull/7513): chore(deps): bump marocchino/sticky-pull-request-comment from 3.0.5 to 4.0.0
* [#7515](https://github.com/pmd/pmd/pull/7515): chore(deps): bump ruby/setup-ruby from 1.348.0 to 1.349.0
* [#7514](https://github.com/pmd/pmd/pull/7514): chore(deps): bump surefire.version from 3.6.1 to 3.7.0
* [#7516](https://github.com/pmd/pmd/pull/7516): chore(deps-dev): bump io.github.git-commit-id:git-commit-id-maven-plugin from 10.0.2 to 10.1.0
* [#7518](https://github.com/pmd/pmd/pull/7518): chore(deps): bump org.apache.maven:apache-maven from 3.10.2 to 3.10.3
* [#7534](https://github.com/pmd/pmd/pull/7534): chore(deps): bump org.codehaus.mojo:extra-enforcer-rules from 1.13.0 to 1.14.0
* [#7535](https://github.com/pmd/pmd/pull/7535): \[chore] Remove dependency on extra-enforcer-rules
* [#7572](https://github.com/pmd/pmd/pull/7572): chore(deps): bump marocchino/sticky-pull-request-comment from 4.0.0 to 4.0.2
* [#7573](https://github.com/pmd/pmd/pull/7573): chore(deps): bump actions/create-github-app-token from 3.4.0 to 3.5.0
* [#7574](https://github.com/pmd/pmd/pull/7574): chore(deps): bump org.apache.groovy:groovy from 5.1.4 to 5.1.5
* [#7575](https://github.com/pmd/pmd/pull/7575): chore(deps): bump org.apache.maven.plugins:maven-source-plugin from 3.4.0 to 3.5.0
* [#7576](https://github.com/pmd/pmd/pull/7576): chore(deps): bump com.github.siom79.japicmp:japicmp-maven-plugin from 0.28.0 to 1.0.0
* [#7577](https://github.com/pmd/pmd/pull/7577): chore(deps-dev): bump io.github.git-commit-id:git-commit-id-maven-plugin from 10.1.0 to 10.1.1

### 📈️ Stats
<!-- content will be automatically generated, see /do-release.sh -->
* 115 commits
* 142 closed tickets & PRs
* Days since last release: 31

{% endtocmaker %}
