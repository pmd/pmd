/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.design;

import java.util.List;

import net.sourceforge.pmd.lang.java.ast.ASTClassDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTClassType;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTMethodReference;
import net.sourceforge.pmd.lang.java.ast.ASTSuperExpression;
import net.sourceforge.pmd.lang.java.ast.ASTThisExpression;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTVariableAccess;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.rule.internal.JavaPropertyUtil;
import net.sourceforge.pmd.lang.java.symbols.JFieldSymbol;
import net.sourceforge.pmd.lang.java.symbols.JVariableSymbol;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.reporting.RuleContext;

public class InnerClassMayBeStaticRule extends AbstractJavaRulechainRule {

    private static final PropertyDescriptor<List<String>> IGNORED_ANNOTATIONS =
        JavaPropertyUtil.ignoredAnnotationsDescriptor();

    public InnerClassMayBeStaticRule() {
        super(ASTClassDeclaration.class);
        definePropertyDescriptor(IGNORED_ANNOTATIONS);
    }

    @Override
    public Object visit(ASTClassDeclaration node, Object data) {
        if (!isInnerClass(node)
            || JavaAstUtils.hasAnyAnnotation(node, getProperty(IGNORED_ANNOTATIONS))
            || referencesTopLevelInstanceMember(node)) {
            return null;
        }

        RuleContext ctx = (RuleContext) data;
        ctx.addViolation(node, node.getSimpleName());
        return null;
    }

    private static boolean isInnerClass(ASTClassDeclaration node) {
        ASTTypeDeclaration enclosingType = node.getEnclosingType();
        return node.isNested()
            && !node.isStatic()
            && enclosingType != null
            && enclosingType.isRegularClass();
    }

    private static boolean referencesTopLevelInstanceMember(ASTClassDeclaration node) {
        ASTTypeDeclaration topLevelType = topLevelType(node);
        if (topLevelType == null) {
            return false;
        }

        return node.descendants(ASTVariableAccess.class).crossFindBoundaries()
                   .any(access -> isTopLevelInstanceField(access, topLevelType))
            || node.descendants(ASTMethodCall.class).crossFindBoundaries()
                   .any(call -> isTopLevelInstanceMethodCall(call, topLevelType))
            || node.descendants(ASTMethodReference.class).crossFindBoundaries()
                   .any(ref -> isTopLevelQualifiedOuterMethodRef(ref, topLevelType))
            || node.descendants(ASTThisExpression.class).crossFindBoundaries()
                   .any(thisExpr -> hasTopLevelQualifier(thisExpr.getQualifier(), topLevelType))
            || node.descendants(ASTSuperExpression.class).crossFindBoundaries()
                   .any(superExpr -> hasTopLevelQualifier(superExpr.getQualifier(), topLevelType));
    }

    private static boolean isTopLevelInstanceField(ASTVariableAccess access, ASTTypeDeclaration topLevelType) {
        JVariableSymbol symbol = access.getReferencedSym();
        return symbol instanceof JFieldSymbol
            && !((JFieldSymbol) symbol).isStatic()
            && ((JFieldSymbol) symbol).getEnclosingClass().equals(topLevelType.getSymbol())
            && !access.getEnclosingType().getTypeMirror().isSubtypeOf(topLevelType.getTypeMirror());
    }

    private static boolean isTopLevelInstanceMethodCall(ASTMethodCall call, ASTTypeDeclaration topLevelType) {
        if (call.getQualifier() != null) {
            return hasTopLevelQualifier(JavaAstUtils.getThisOrSuperQualifier(call.getQualifier()), topLevelType);
        }

        return !call.getMethodType().isStatic()
            && call.getMethodType().getSymbol().getEnclosingClass().equals(topLevelType.getSymbol())
            && !call.getEnclosingType().getTypeMirror().isSubtypeOf(topLevelType.getTypeMirror());
    }

    private static boolean isTopLevelQualifiedOuterMethodRef(ASTMethodReference ref, ASTTypeDeclaration topLevelType) {
        return !ref.getReferencedMethod().isStatic()
            && ref.getReferencedMethod().getSymbol().getEnclosingClass().equals(topLevelType.getSymbol())
            && hasTopLevelQualifier(JavaAstUtils.getThisOrSuperQualifier(ref.getQualifier()), topLevelType);
    }

    private static boolean hasTopLevelQualifier(ASTClassType qualifier, ASTTypeDeclaration topLevelType) {
        return qualifier != null && qualifier.getTypeMirror().getSymbol().equals(topLevelType.getSymbol());
    }

    private static ASTTypeDeclaration topLevelType(ASTTypeDeclaration node) {
        ASTTypeDeclaration enclosing = node;
        while (enclosing != null && !enclosing.isTopLevel()) {
            enclosing = enclosing.getEnclosingType();
        }
        return enclosing;
    }
}
