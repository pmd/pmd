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
*   The new Apex rule {% rule apex/codestyle/ControlStatementBraces %} reports every control statement whose body has no braces: `if`, `else if`, `else`, `for`, and `while`. It replaces the rules IfStmtsMustUseBraces, IfElseStmtsMustUseBraces, ForLoopsMustUseBraces, and WhileLoopsMustUseBraces, which are now deprecated (see below).

#### Deprecated Rules
*   The Apex rules {% rule apex/codestyle/IfStmtsMustUseBraces %}, {% rule apex/codestyle/IfElseStmtsMustUseBraces %}, {% rule apex/codestyle/ForLoopsMustUseBraces %}, and {% rule apex/codestyle/WhileLoopsMustUseBraces %} are deprecated and will be removed with PMD 8.0.0. Use {% rule apex/codestyle/ControlStatementBraces %} instead. The Apex quickstart ruleset now uses the new rule. Suppressions that name one of the deprecated rules, such as `@SuppressWarnings('PMD.IfStmtsMustUseBraces')`, do not suppress the new rule. Change the name to `PMD.ControlStatementBraces`.

### 🐛️ Fixed Issues
* apex-codestyle
    * [#7625](https://github.com/pmd/pmd/issues/7625): \[apex] New rule: ControlStatementBraces

### 🚨️ API Changes

### ✨️ Merged pull requests
<!-- content will be automatically generated, see /do-release.sh -->

### 📦️ Dependency updates
<!-- content will be automatically generated, see /do-release.sh -->

### 📈️ Stats
<!-- content will be automatically generated, see /do-release.sh -->

{% endtocmaker %}

