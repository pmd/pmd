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

### 🐛️ Fixed Issues
<!-- content will be automatically generated, see /do-release.sh -->

### 🚨️ API Changes

### ✨️ Merged pull requests
<!-- content will be automatically generated, see /do-release.sh -->

### 📦️ Dependency updates
<!-- content will be automatically generated, see /do-release.sh -->
* [#7603](https://github.com/pmd/pmd/pull/7603): Bump PMD from 7.30.0 to 7.31.0
* [#7612](https://github.com/pmd/pmd/pull/7612): chore(deps): bump org.apache.maven.wrapper:maven-wrapper from 3.3.4 to 3.4.0
* [#7614](https://github.com/pmd/pmd/pull/7614): chore(deps): bump org.apache.maven.plugins:maven-enforcer-plugin from 3.7.0 to 3.8.0
* [#7615](https://github.com/pmd/pmd/pull/7615): chore(deps): bump csv from 3.3.7 to 3.4.0 in /docs
* [#7620](https://github.com/pmd/pmd/pull/7620): chore(deps-dev): bump all-contributors-cli from 7.0.4 to 7.2.2

### 📈️ Stats
<!-- content will be automatically generated, see /do-release.sh -->
* 7 commits
* 0 closed tickets & PRs
* Days since last release: 2

{% endtocmaker %}
