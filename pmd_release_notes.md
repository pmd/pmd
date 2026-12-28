


## 28-December-2026 - 7.31.0-SNAPSHOT

The PMD team is pleased to announce PMD 7.31.0-SNAPSHOT.

This is a minor release.

### Table Of Contents

* [🚀️ New and noteworthy](#new-and-noteworthy)
    * [Security fixes](#security-fixes)
    * [Rule tests fail when a rule cannot be initialized](#rule-tests-fail-when-a-rule-cannot-be-initialized)
    * [✨ New CPD report format SARIF](#new-cpd-report-format-sarif)
    * [CPD respects `--relativize-paths-with`](#cpd-respects---relativize-paths-with)
    * [Analyzing older Java versions with a newer JDK](#analyzing-older-java-versions-with-a-newer-jdk)
* [🌟️ New and Changed Rules](#new-and-changed-rules)
    * [New Rules](#new-rules)
    * [Changed Rules](#changed-rules)
* [🐛️ Fixed Issues](#fixed-issues)
* [🚨️ API Changes](#api-changes)
    * [Experimental API](#experimental-api)
    * [Deprecations](#deprecations)
    * [Other API changes](#other-api-changes)
* [✨️ Merged pull requests](#merged-pull-requests)
* [📦️ Dependency updates](#dependency-updates)
* [📈️ Stats](#stats)

### 🚀️ New and noteworthy
#### Security fixes
All known security vulnerabilities are described in full detail on the page
[PMD Security](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_about_security.html). This release, the following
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
of the duplicated code are included as locations. See [Report formats for CPD](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_userdocs_cpd_report_formats.html#sarif).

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
supported by PMD is requested. See [Providing the auxiliary classpath](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_languages_java.html#providing-the-auxiliary-classpath).

### 🌟️ New and Changed Rules
#### New Rules
*   The new Java rule [`AssertWithoutMessage`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_java_bestpractices.html#assertwithoutmessage)
    reports assert statements that do not provide a detail message.
*   The new Java rule [`MarkdownJavadocBeforeJava23`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_java_documentation.html#markdownjavadocbeforejava23)
    reports comments starting with `///`, so they can be reviewed before
    switching to Java 23. The rule stays off for Java 23 and later.
*   The new Java rule [`TooManyLifecycleMethods`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_java_bestpractices.html#toomanylifecyclemethods)
    reports classes that use the same test framework lifecycle annotation (such as `@BeforeAll` or `@BeforeEach`)
    on multiple methods. That might make the test setup hard to understand.
*   The new Java rule [`ReplaceSystemPropertyCalls`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_java_bestpractices.html#replacesystempropertycalls)
    reports calls to `System.getProperty()` that can be replaced by using another method,
    such as `System.lineSeparator()` instead of `System.getProperty("line.separator")`.
    Using dedicated methods like that is less prone to typos and improves performance.
*   The new Java rule [`UseInstanceofPattern`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_java_bestpractices.html#useinstanceofpattern)
    reports casts that can be replaced by a pattern variable from a JEP 394
    instanceof check.
*   The new Java rule [`UnnecessaryStringConcatenation`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_java_codestyle.html#unnecessarystringconcatenation)
    reports empty string literals that can be removed from a concatenation without
    changing its value, e.g. `"" + s + " suffix"` instead of `s + " suffix"`.
    It also reports `s += ""` if `s` is a local variable known to hold a non-null string.
    Empty strings needed to convert a value to a string, e.g. `"" + 1`, are not reported.

#### Changed Rules
*   The Apex rule [`ApexSOQLInjection`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_apex_security.html#apexsoqlinjection) now reports violations on the
    whole `Database.query` / `Database.countQuery` call instead of on the unsafe variable.
    The rule message now names the unsafe variable, e.g.
    "Avoid untrusted/unescaped variables in DML query: userToContactLookupField".
    Because both the location and the message change, existing `// NOPMD` comments may need
    to move to the first line of the call. Baselines or tools that match violations by message
    or line will show these as new violations.
*   The Java rule [`AvoidBranchingStatementAsLastInLoop`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_java_errorprone.html#avoidbranchingstatementaslastinloop) now also reports
    `throw` statements in loops. The rule now provides a new property `checkThrowLoopTypes` that determines
    in which loops should the `throw` statements be reported.
*   The property `ignoredAnnotations` of the rule [`UnnecessaryConstructor`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_java_codestyle.html#unnecessaryconstructor) is now
    deprecated and no longer has any effect. The rule now ignores constructors annotated with any annotation
    other than @<!-- -->SuppressWarnings.
*   The Java rule [`CloseResource`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_java_errorprone.html#closeresource) has a new optional property,
    `requiredResourceMethodPatterns`, to require closing resources returned by selected methods
    even when their types or factory methods are otherwise allowed. This can distinguish
    resource-backed streams from ordinary streams without removing the general stream exemption.
    By default, the property contains the methods from `java.nio.file.Files` that return streams
    that must be closed.
*   The Java rule [`CommentRequired`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_java_documentation.html#commentrequired) is now easier to configure, and its defaults have changed:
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
*   The Java rule [`ReplaceJavaUtilDate`](https://docs.pmd-code.org/pmd-doc-7.31.0-SNAPSHOT/pmd_rules_java_errorprone.html#replacejavautildate) has a new property `reportSqlTypes`.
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
    * [#4022](https://github.com/pmd/pmd/issues/4022): \[java] ImmutableField: false negative when only assigned in non-static initializer
    * [#4547](https://github.com/pmd/pmd/issues/4547): \[java] ImmutableField: false negative on static field
    * [#5610](https://github.com/pmd/pmd/issues/5610): \[java] FinalFieldCouldBeStatic fails on some fields annotated with Mockito Spy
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
    * <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/cpd/CPDReportRenderer.html#getOutputCharset()"><code>CPDReportRenderer#getOutputCharset</code></a>: CPD renderers can now define the charset in
      which the report is written. The new SARIF renderer uses it to always write UTF-8. The default is still
      the platform default charset.
    * <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/util/AuxClasspathLoader.html#create(int,java.lang.String)"><code>AuxClasspathLoader#create(int, String)</code></a>: Creates an AuxClasspathLoader for
      a specific Java version. If the Java platform on the classpath is newer, the classes of the requested version are
      loaded, if possible. Use <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/util/AuxClasspathLoader.html#verifyJavaVersion()"><code>AuxClasspathLoader#verifyJavaVersion</code></a> to
      check whether the requested version is supported.
* kotlin
    * The new <a href="https://docs.pmd-code.org/apidocs/pmd-kotlin/7.31.0-SNAPSHOT/net/sourceforge/pmd/lang/kotlin/ast/KtMultiVariableDeclarationAttributes.html#"><code>KtMultiVariableDeclarationAttributes</code></a> gives
      `MultiVariableDeclaration` nodes, the pattern `(a, b)` of `val (a, b) = ...`, `for ((a, b) in ...)`
      and `{ (a, b) -> ... }`, a `@TypeName` attribute: the type of the destructured value as a whole,
      e.g. `kotlin.Pair<kotlin.Int, kotlin.String>`. The types of the components stay on their
      `VariableDeclaration` nodes. The XPath functions `pmd-kotlin:typeIs`, `pmd-kotlin:typeIsExactly`
      and `pmd-kotlin:isNullable` support `MultiVariableDeclaration` nodes as well.
    * <a href="https://docs.pmd-code.org/apidocs/pmd-kotlin/7.30.0/net/sourceforge/pmd/lang/kotlin/ast/KtForStatementAttributes.html#"><code>KtForStatementAttributes</code></a> has been removed, and `ForStatement`
      nodes no longer have a `@TypeName` attribute. `pmd-kotlin:typeIs`, `pmd-kotlin:typeIsExactly` and
      `pmd-kotlin:isNullable` no longer match a `ForStatement` by the type of its loop variable, nor a lambda
      by the type of its parameters. Query the variables instead: `//ForStatement/VariableDeclaration` for a
      loop variable, `//ForStatement/MultiVariableDeclaration` for a destructured element, e.g.
      `//ForStatement/MultiVariableDeclaration[pmd-kotlin:typeIs('kotlin.Pair')]`, and
      `//LambdaParameter/VariableDeclaration` for a lambda parameter.

#### Deprecations
* core
    * <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/util/AuxClasspathLoader.html#create(java.lang.String)"><code>AuxClasspathLoader#create(String)</code></a> has been deprecated.
      Use <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/util/AuxClasspathLoader.html#create(int,java.lang.String)"><code>AuxClasspathLoader#create(int, String)</code></a> instead.
    * <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/renderers/HTMLRenderer.html#renderBody(java.io.PrintWriter,net.sourceforge.pmd.reporting.Report)"><code>HTMLRenderer#renderBody</code></a> has been deprecated.
      It was only used to allow SummaryHTMLRenderer access to HTMLRenderers internals. This has now been refactored.
    * <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/renderers/Renderer.html#flush()"><code>Renderer#flush</code></a> has been renamed to <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/renderers/Renderer.html#close()"><code>close</code></a>.
      The old name has been deprecated and will remain available until PMD 8.
    * <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/renderers/AbstractRenderer.html#flush()"><code>AbstractRenderer#flush</code></a> has been renamed to <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/renderers/AbstractRenderer.html#close()"><code>close</code></a>.
      The old name has been deprecated and will remain available until PMD 8.
* java
    * <a href="https://docs.pmd-code.org/apidocs/pmd-java/7.31.0-SNAPSHOT/net/sourceforge/pmd/lang/java/types/TypeOps.html#getMethodsOf(net.sourceforge.pmd.lang.java.types.JTypeMirror,java.lang.String,boolean,net.sourceforge.pmd.lang.java.symbols.JClassSymbol)"><code>TypeOps#getMethodsOf</code></a>
      has been deprecated. This method does not compute the candidate methods of a qualified method call correctly (JLS 15.12.2.1):
      with `staticOnly` it leaves out instance methods, and without it it returns accessible methods that are not members of the type.
      To find the method a call resolves to, use <a href="https://docs.pmd-code.org/apidocs/pmd-java/7.31.0-SNAPSHOT/net/sourceforge/pmd/lang/java/ast/ASTMethodCall.html#getMethodType()"><code>ASTMethodCall#getMethodType</code></a>. There is no replacement.
    * <a href="https://docs.pmd-code.org/apidocs/pmd-java/7.31.0-SNAPSHOT/net/sourceforge/pmd/lang/java/types/TypeOps.html#accessibleMethodFilter(java.lang.String,net.sourceforge.pmd.lang.java.symbols.JClassSymbol)"><code>TypeOps#accessibleMethodFilter</code></a>,
      <a href="https://docs.pmd-code.org/apidocs/pmd-java/7.31.0-SNAPSHOT/net/sourceforge/pmd/lang/java/types/TypeOps.html#lazyFilterAccessible(java.util.List,net.sourceforge.pmd.lang.java.symbols.JClassSymbol)"><code>TypeOps#lazyFilterAccessible</code></a> and
      <a href="https://docs.pmd-code.org/apidocs/pmd-java/7.31.0-SNAPSHOT/net/sourceforge/pmd/lang/java/types/TypeOps.html#filterAccessible(java.util.List,net.sourceforge.pmd.lang.java.symbols.JClassSymbol)"><code>TypeOps#filterAccessible</code></a>
      have been deprecated. They do not check protected access correctly (JLS 6.6.2). To find the method that a call
      or method reference resolves to, use <a href="https://docs.pmd-code.org/apidocs/pmd-java/7.31.0-SNAPSHOT/net/sourceforge/pmd/lang/java/ast/InvocationNode.html#getMethodType()"><code>getMethodType</code></a> or
      <a href="https://docs.pmd-code.org/apidocs/pmd-java/7.31.0-SNAPSHOT/net/sourceforge/pmd/lang/java/ast/ASTMethodReference.html#getReferencedMethod()"><code>getReferencedMethod</code></a>. There is no replacement.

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
      <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/lang/rule/RuleSetLoader.html#"><code>RuleSetLoader</code></a>, or if you reference the files by their source location on GitHub
      (`.../src/main/resources/category/...`).
    * <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/PmdAnalysis.html#create(net.sourceforge.pmd.PMDConfiguration)"><code>PmdAnalysis#create</code></a> now always sets the language version in the
      language properties to the version that is used to parse the files. Before, these versions could be different,
      which means for Java, that the types were resolved for the wrong Java version.

      If you set the version only via
      <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/lang/LanguagePropertyBundle.html#setLanguageVersion(java.lang.String)"><code>LanguagePropertyBundle#setLanguageVersion</code></a>, it is now overridden. Use
      <a href="https://docs.pmd-code.org/apidocs/pmd-core/7.31.0-SNAPSHOT/net/sourceforge/pmd/AbstractConfiguration.html#setDefaultLanguageVersion(net.sourceforge.pmd.lang.LanguageVersion)"><code>AbstractConfiguration#setDefaultLanguageVersion</code></a> instead.
* kotlin
    * pmd-kotlin no longer depends on `kotlin-compiler-embeddable`. The Kotlin compiler is now embedded in
      kotlin-type-mapper and loaded in a private class loader. This avoids class conflicts when PMD is
      integrated into tools that ship their own Kotlin compiler, such as IDE plugins, and makes the binary
      distribution about 18 MB smaller.

### ✨️ Merged pull requests
<!-- content will be automatically generated, see /do-release.sh -->

### 📦️ Dependency updates
<!-- content will be automatically generated, see /do-release.sh -->

### 📈️ Stats
<!-- content will be automatically generated, see /do-release.sh -->



