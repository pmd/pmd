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
#### New CPD language: PostgreSQL
CPD can now find duplicated code in PostgreSQL scripts (`--language postgresql`).
The lexer understands PostgreSQL SQL and PL/pgSQL, including dollar-quoted function bodies and nested block comments,
as well as `psql` scripts: backslash meta-commands (`\c`, `\d+`, `\set`, `\copy`, ...), `:variable` interpolation
and the inline data of `COPY ... FROM STDIN`, which is skipped.
This is a CPD-only language, there are no PMD rules for PostgreSQL.
See [PostgreSQL support]({{ baseurl }}pmd_languages_postgresql.html).

### 🐛️ Fixed Issues

### 🚨️ API Changes

### ✨️ Merged pull requests
<!-- content will be automatically generated, see /do-release.sh -->

### 📦️ Dependency updates
<!-- content will be automatically generated, see /do-release.sh -->

### 📈️ Stats
<!-- content will be automatically generated, see /do-release.sh -->

{% endtocmaker %}

