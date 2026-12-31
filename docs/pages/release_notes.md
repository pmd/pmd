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

### 🌟️ New and Changed Rules
#### New Rules
*   The new Java rule {% rule java/design/IfStatementCanBeSwitch %}
    finds long chains of if-else statements. Such chains should be replaced by switch statements
    or switch expressions to make the code more readable. The rule detects both if statements that do
    an equality check and statements that do `instanceof` checks. The latter can be replaced by a switch
    since Java 21. It's not reported by default for older versions of Java, but it's often possible to do
    other refactoring. Enable reporting for `instanceof` by changing the `alwaysIncludeInstanceof` property.
    The rule also allows configuring the minimal number of branches and null safety handling.

#### Changed Rules
*   The Apex rule {% rule apex/codestyle/IfStmtsMustUseBraces %} now also reports else blocks without curly braces.

#### Deprecated Rules
*   The Apex rule {% rule apex/codestyle/IfElseStmtsMustUseBraces %} has been deprecated. Use
    {% rule apex/codestyle/IfStmtsMustUseBraces %} instead, which now also checks else blocks. The deprecated rule
    has been removed from the quickstart ruleset for Apex.

### 🐛️ Fixed Issues
* apex-codestyle
    * [#7624](https://github.com/pmd/pmd/issues/7624): \[apex] Deprecate IfElseStmtsMustUseBraces
* java-design
    * [#2982](https://github.com/pmd/pmd/issues/2982): \[java] New Rule: IfStatementCanBeSwitch

### 🚨️ API Changes

### ✨️ Merged pull requests
<!-- content will be automatically generated, see /do-release.sh -->

### 📦️ Dependency updates
<!-- content will be automatically generated, see /do-release.sh -->

### 📈️ Stats
<!-- content will be automatically generated, see /do-release.sh -->

{% endtocmaker %}

