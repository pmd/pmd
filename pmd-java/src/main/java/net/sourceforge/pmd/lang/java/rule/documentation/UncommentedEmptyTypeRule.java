/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.documentation;

import net.sourceforge.pmd.lang.ast.impl.javacc.JavaccToken;
import net.sourceforge.pmd.lang.java.ast.ASTAnnotationTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTClassDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTEnumDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTRecordDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTTypeBody;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.JavaComment;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * Reports uncommented type declarations without explicit body members.
 *
 * @since 7.32.0
 */
public class UncommentedEmptyTypeRule extends AbstractJavaRulechainRule {

    public UncommentedEmptyTypeRule() {
        super(ASTClassDeclaration.class,
              ASTEnumDeclaration.class,
              ASTRecordDeclaration.class,
              ASTAnnotationTypeDeclaration.class);
    }

    @Override
    public Object visit(ASTClassDeclaration node, Object data) {
        checkType(node, true, (RuleContext) data);
        return null;
    }

    @Override
    public Object visit(ASTEnumDeclaration node, Object data) {
        checkType(node, false, (RuleContext) data);
        return null;
    }

    @Override
    public Object visit(ASTRecordDeclaration node, Object data) {
        if (node.getRecordComponents().isEmpty()) {
            checkType(node, true, (RuleContext) data);
        }
        return null;
    }

    @Override
    public Object visit(ASTAnnotationTypeDeclaration node, Object data) {
        checkType(node, true, (RuleContext) data);
        return null;
    }

    private void checkType(ASTTypeDeclaration type, boolean exemptImplementedInterfaces, RuleContext data) {
        ASTTypeBody body = type.getBody();
        if (body.isEmpty()
            && type.getJavadocComment() == null
            && !containsComment(body)
            && (!exemptImplementedInterfaces || type.getSuperInterfaceTypeNodes().isEmpty())) {
            data.addViolation(type);
        }
    }

    private static boolean containsComment(ASTTypeBody body) {
        JavaccToken token = body.getLastToken().getPreviousComment();
        while (token != null) {
            if (JavaComment.isComment(token)) {
                return true;
            }
            token = token.getPreviousComment();
        }
        return false;
    }
}
