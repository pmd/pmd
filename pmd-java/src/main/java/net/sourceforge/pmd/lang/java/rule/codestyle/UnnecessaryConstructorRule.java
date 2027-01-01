/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.codestyle;

import static net.sourceforge.pmd.properties.internal.PropertyParsingUtil.DEPRECATED_RULE_PROPERTY_MARKER;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import org.checkerframework.checker.nullness.qual.NonNull;

import net.sourceforge.pmd.lang.java.ast.ASTBlock;
import net.sourceforge.pmd.lang.java.ast.ASTClassDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTConstructorDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTEnumDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTExplicitConstructorInvocation;
import net.sourceforge.pmd.lang.java.ast.ASTStatement;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.ModifierOwner.Visibility;
import net.sourceforge.pmd.lang.java.rule.internal.AbstractIgnoredAnnotationRule;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;
import net.sourceforge.pmd.lang.rule.RuleTargetSelector;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * Reports a sole constructor that is equivalent to the default constructor
 * and has no Javadoc or annotations other than {@link SuppressWarnings}.
 */
public class UnnecessaryConstructorRule extends AbstractIgnoredAnnotationRule {
    // TODO: PMD 8: Change this to extends AbstractJavaRulechainRule

    @Override
    protected @NonNull RuleTargetSelector buildTargetSelector() {
        return RuleTargetSelector.forTypes(ASTEnumDeclaration.class, ASTClassDeclaration.class);
    }

    @Override
    protected Collection<String> defaultSuppressionAnnotations() {
        return Arrays.asList("javax.inject.Inject",
                "com.google.inject.Inject",
                "org.springframework.beans.factory.annotation.Autowired");
    }

    @Override
    protected String defaultIgnoredAnnotationsDescription() {
        return DEPRECATED_RULE_PROPERTY_MARKER + "This property is no longer used.";
    }

    @Override
    public Object visit(ASTClassDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;
        if (node.isRegularClass()) {
            checkClassOrEnum(node, ctx);
        }
        return null;
    }

    @Override
    public Object visit(ASTEnumDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;
        checkClassOrEnum(node, ctx);
        return null;
    }

    private void checkClassOrEnum(ASTTypeDeclaration node, RuleContext ctx) {
        List<ASTConstructorDeclaration> ctors = node.getDeclarations(ASTConstructorDeclaration.class).take(2).toList();
        if (ctors.size() != 1) {
            return;
        }
        ASTConstructorDeclaration ctor = ctors.get(0);
        if (isExplicitDefaultConstructor(node, ctor) && ctor.getJavadocComment() == null) {
            ctx.addViolation(ctor);
        }
    }


    private boolean isExplicitDefaultConstructor(ASTTypeDeclaration declarator, ASTConstructorDeclaration ctor) {
        return ctor.getArity() == 0
            && ctor.getDeclaredAnnotations().all(a -> TypeTestUtil.isA(SuppressWarnings.class, a))
            && hasDefaultCtorVisibility(declarator, ctor)
            && isEmptyBlock(ctor.getBody())
            && ctor.getThrowsList() == null;
    }

    private boolean isEmptyBlock(ASTBlock body) {
        if (body.isEmpty()) {
            return true;
        } else if (body.size() == 1) {
            ASTStatement stmt = body.get(0);
            if (stmt instanceof ASTExplicitConstructorInvocation) {
                ASTExplicitConstructorInvocation superCall = (ASTExplicitConstructorInvocation) stmt;
                return superCall.isSuper() && superCall.getArgumentCount() == 0;
            }
        }

        return false;
    }

    private boolean hasDefaultCtorVisibility(ASTTypeDeclaration node, ASTConstructorDeclaration cons) {
        if (node instanceof ASTClassDeclaration) {
            return node.getVisibility() == cons.getVisibility();
        } else if (node instanceof ASTEnumDeclaration) {
            return cons.getVisibility() == Visibility.V_PRIVATE;
        }
        return false;
    }
}
