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
#### Benchmarking a single analysis
The time PMD spends on the different sections of an analysis can now be measured per analysis. Several analyses
can be measured in parallel within the same JVM. Tools that integrate PMD enable this on the configuration and get the
results from {% jdoc core::PmdAnalysis %}:

```java
PMDConfiguration config = new PMDConfiguration();
config.setBenchmark(true);
try (PmdAnalysis pmd = PmdAnalysis.create(config)) {
    pmd.performAnalysis();
    TimingReport report = pmd.getTimingReport();
    new TextTimingReportRenderer().render(report, writer);
}
```

The CLI option `--benchmark` works as before. The report now also contains the time needed to collect the files and to
load the rules. "File Processing" only counts the processing of the single files. The time the main thread waits
for the analysis to finish is now part of "Unaccounted".

### 🐛️ Fixed Issues
* core
    * [#6018](https://github.com/pmd/pmd/issues/6018): \[core] Design Problem: TimeTracker is static

### 🚨️ API Changes
#### Deprecations
* core
    * The static methods of {% jdoc core::benchmark.TimeTracker %} have been deprecated:
        * Instead of `startGlobalTracking()` and `stopGlobalTracking()`, use
          {% jdoc !!core::PMDConfiguration#setBenchmark(boolean) %} and
          {% jdoc !!core::PmdAnalysis#getTimingReport() %}.
        * Instead of `startOperation(...)` and `bench(...)`, use the {% jdoc core::benchmark.AnalysisTimer %}
          of the analysis. Parsers get it from {% jdoc !!core::lang.ast.Parser.ParserTask#getTimer() %}.
        * There is no replacement for `initThread()` and `finishThread()`.

#### Other API changes
* core
    * New methods {% jdoc !!core::PMDConfiguration#setBenchmark(boolean) %},
      {% jdoc !!core::PMDConfiguration#isBenchmark() %}, {% jdoc !!core::PmdAnalysis#getTimer() %},
      {% jdoc !!core::PmdAnalysis#getTimingReport() %}, {% jdoc !!core::lang.ast.Parser.ParserTask#getTimer() %}
      and {% jdoc !!core::lang.LanguageProcessor.AnalysisTask#getTimer() %}.
    * New interface {% jdoc core::benchmark.AnalysisTimer %}.
    * {% jdoc core::benchmark.TimeTracker.TimedResult %} is now public, so that the measurements of a
      {% jdoc core::benchmark.TimingReport %} can be used without a renderer.

### ✨️ Merged pull requests
<!-- content will be automatically generated, see /do-release.sh -->

### 📦️ Dependency updates
<!-- content will be automatically generated, see /do-release.sh -->

### 📈️ Stats
<!-- content will be automatically generated, see /do-release.sh -->

{% endtocmaker %}

