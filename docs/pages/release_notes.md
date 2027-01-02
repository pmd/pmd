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

### 🐛️ Fixed Issues
* java-design
    * [#2982](https://github.com/pmd/pmd/issues/2982): \[java] New Rule: IfStatementCanBeSwitch

* java-errorprone
    * [#7605](https://github.com/pmd/pmd/issues/7605): \[java] AvoidInstanceofChecksInCatchClause: False positive when checked exception is not thrown in signature

### 🚨️ API Changes

### ✨️ Merged pull requests
<!-- content will be automatically generated, see /do-release.sh -->

### 📦️ Dependency updates
<!-- content will be automatically generated, see /do-release.sh -->

### 📈️ Stats
<!-- content will be automatically generated, see /do-release.sh -->

{% endtocmaker %}

