/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import java.util.HashSet;
import java.util.Set;

import net.sourceforge.pmd.lang.java.ast.ASTAnnotation;
import net.sourceforge.pmd.lang.java.ast.ASTClassDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.rule.internal.TestFrameworksUtil;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * @since 7.31.0
 */
public class TooManyLifecycleMethodsRule extends AbstractJavaRulechainRule {

    public TooManyLifecycleMethodsRule() {
        super(ASTClassDeclaration.class);
    }

    @Override
    public Object visit(ASTClassDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;
        Set<String> found = new HashSet<>();

        for (ASTMethodDeclaration method : node.getDeclarations(ASTMethodDeclaration.class)) {
            for (ASTAnnotation annotation : method.getDeclaredAnnotations()) {
                if (TestFrameworksUtil.isJunit5ConfigAnnotation(annotation)
                        || TestFrameworksUtil.isJunit4ConfigAnnotation(annotation)
                        || TestFrameworksUtil.isTestNGConfigAnnotation(annotation)) {
                    String annotationName = annotation.getTypeMirror().getSymbol().getCanonicalName();
                    if (annotationName != null && !found.add(annotationName)) {
                        ctx.addViolation(method, annotation.getSimpleName());
                    }
                }
            }
        }

        return null;
    }
}
