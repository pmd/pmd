


## 29-January-2027 - 7.32.0-SNAPSHOT

The PMD team is pleased to announce PMD 7.32.0-SNAPSHOT.

This is a minor release.

### Table Of Contents

* [🚀️ New and noteworthy](#new-and-noteworthy)
* [🌟️ New and Changed Rules](#new-and-changed-rules)
    * [New Rules](#new-rules)
* [🐛️ Fixed Issues](#fixed-issues)
* [🚨️ API Changes](#api-changes)
* [✨️ Merged pull requests](#merged-pull-requests)
* [📦️ Dependency updates](#dependency-updates)
* [📈️ Stats](#stats)

### 🚀️ New and noteworthy

### 🌟️ New and Changed Rules
#### New Rules
*   The new Java rule [`IfStatementCanBeSwitch`](https://docs.pmd-code.org/pmd-doc-7.32.0-SNAPSHOT/pmd_rules_java_design.html#ifstatementcanbeswitch)
    finds long chains of if-else statements. Such chains should be replaced by switch statements
    or switch expressions to make the code more readable. The rule detects both if statements that do
    an equality check and statements that do `instanceof` checks. The latter can be replaced by a switch
    since Java 21. It's not reported by default for older versions of Java, but it's often possible to do
    other refactoring. Enable reporting for `instanceof` by changing the `alwaysIncludeInstanceof` property.
    The rule also allows configuring the minimal number of branches and null safety handling.

### 🐛️ Fixed Issues
* java-design
    * [#2982](https://github.com/pmd/pmd/issues/2982): \[java] New Rule: IfStatementCanBeSwitch

### 🚨️ API Changes

### ✨️ Merged pull requests
<!-- content will be automatically generated, see /do-release.sh -->

### 📦️ Dependency updates
<!-- content will be automatically generated, see /do-release.sh -->

### 📈️ Stats
<!-- content will be automatically generated, see /do-release.sh -->



