/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.codestyle.unnecessaryimport;

/**
 * Minimized version of the nested enum from https://github.com/pmd/pmd/issues/5852
 */
public interface ConfigConfig {

    enum BuildTimeMismatchAtRuntime {
        warn,
        fail
    }
}
