/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.ast;

import net.sourceforge.pmd.lang.java.BaseJavaTreeDumpTest;
import net.sourceforge.pmd.lang.java.JavaParsingHelper;
import net.sourceforge.pmd.lang.test.ast.BaseParsingHelper;

class Java28TreeDumpTest extends BaseJavaTreeDumpTest {
    private final JavaParsingHelper java28 =
            JavaParsingHelper.DEFAULT.withDefaultVersion("28")
                    .withResourceContext(Java28TreeDumpTest.class, "jdkversiontests/java28/");

    @Override
    public BaseParsingHelper<?, ?> getParser() {
        return java28;
    }

    // Java 28 didn't finalize any new features, thus there are no tests
}
