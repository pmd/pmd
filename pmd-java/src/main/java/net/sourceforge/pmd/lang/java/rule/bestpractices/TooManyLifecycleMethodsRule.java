/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.sourceforge.pmd.lang.java.ast.ASTAnnotation;
import net.sourceforge.pmd.lang.java.ast.ASTClassDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;
import net.sourceforge.pmd.reporting.RuleContext;
import net.sourceforge.pmd.util.CollectionUtil;

/**
 * @since 7.31.0
 */
public class TooManyLifecycleMethodsRule extends AbstractJavaRulechainRule {

    private static final List<String> LIFECYCLE_ANNOTATIONS = CollectionUtil.listOf(
            "org.junit.jupiter.api.BeforeEach",
            "org.junit.jupiter.api.AfterEach",
            "org.junit.jupiter.api.BeforeAll",
            "org.junit.jupiter.api.AfterAll"
    );

    public TooManyLifecycleMethodsRule() {
        super(ASTClassDeclaration.class);
    }

    @Override
    public Object visit(ASTClassDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;
        Set<String> found = new HashSet<>();

        for (ASTMethodDeclaration method : node.getDeclarations(ASTMethodDeclaration.class)) {
            for (ASTAnnotation annotation : method.getDeclaredAnnotations()) {
                String annotationName = getLifecycleAnnotationName(annotation);
                if (annotationName != null && !found.add(annotationName)) {
                    String simpleName = annotationName.substring(annotationName.lastIndexOf(".") + 1);
                    ctx.addViolation(method, simpleName);
                }
            }
        }

        return null;
    }

    private String getLifecycleAnnotationName(ASTAnnotation annotation) {
        for (String canonicalName : LIFECYCLE_ANNOTATIONS) {
            if (TypeTestUtil.isExactlyA(canonicalName, annotation)) {
                return canonicalName;
            }
        }
        return null;
    }
}
