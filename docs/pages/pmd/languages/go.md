---
title: Go support
permalink: pmd_languages_go.html
last_updated: December 2026 (7.31.0)
tags: [languages, CpdCapableLanguage]
summary: "Go features and guidance"
---

> [Go](https://go.dev/) is a statically typed, compiled high-level programming language.

{% include language_info.html name='Go' id='go' implementation='go::lang.go.GoLanguageModule' supports_cpd=true since='5.2.0' %}

**Go** is supported for Copy-Paste-Detection only and uses the ANTLR grammar from
[antlr/grammars-v4](https://github.com/antlr/grammars-v4/tree/master/golang).
This grammar is published under the [BSD-3](https://opensource.org/licenses/BSD-3-Clause) license.
