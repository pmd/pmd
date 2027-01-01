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
#### Changed Rules
*   The Apex rule {% rule apex/errorprone/EmptyStatementBlock %} has a new property `reportEmptyNonPrivateNoArgConstructor`. Set it to `false` to allow empty global, public, and protected no-arg constructors, for example if you also use {% rule apex/errorprone/InvocableClassNoArgConstructor %}, which requires such a constructor in some classes. The default is `true`, so the rule reports them as before.
*   The property `reportEmptyPrivateNoArgConstructor` of the same rule now also controls empty no-arg constructors without an access modifier. Before, the rule always reported them. The default does not change.

### 🐛️ Fixed Issues
* apex-errorprone
    * [#7634](https://github.com/pmd/pmd/issues/7634): \[apex] EmptyStatementBlock: False positive with empty non-private no-arg constructors

### 🚨️ API Changes

### ✨️ Merged pull requests
<!-- content will be automatically generated, see /do-release.sh -->

### 📦️ Dependency updates
<!-- content will be automatically generated, see /do-release.sh -->

### 📈️ Stats
<!-- content will be automatically generated, see /do-release.sh -->

{% endtocmaker %}

