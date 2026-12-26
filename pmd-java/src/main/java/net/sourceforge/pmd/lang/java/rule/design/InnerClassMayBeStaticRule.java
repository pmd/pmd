/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.design;

import java.util.List;
import java.util.Objects;

import net.sourceforge.pmd.lang.java.ast.ASTClassDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTClassType;
import net.sourceforge.pmd.lang.java.ast.ASTConstructorCall;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTMethodReference;
import net.sourceforge.pmd.lang.java.ast.ASTSuperExpression;
import net.sourceforge.pmd.lang.java.ast.ASTThisExpression;
import net.sourceforge.pmd.lang.java.ast.ASTType;
import net.sourceforge.pmd.lang.java.ast.ASTTypeArguments;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTVariableAccess;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.rule.internal.JavaPropertyUtil;
import net.sourceforge.pmd.lang.java.symbols.JFieldSymbol;
import net.sourceforge.pmd.lang.java.symbols.JTypeDeclSymbol;
import net.sourceforge.pmd.lang.java.symbols.JVariableSymbol;
import net.sourceforge.pmd.lang.java.types.JMethodSig;
import net.sourceforge.pmd.lang.java.types.JTypeMirror;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.reporting.RuleContext;

public class InnerClassMayBeStaticRule extends AbstractJavaRulechainRule {

    private static final PropertyDescriptor<List<String>> IGNORED_ANNOTATIONS =
        JavaPropertyUtil.ignoredAnnotationsDescriptor("org.junit.jupiter.api.Nested");

    public InnerClassMayBeStaticRule() {
        super(ASTClassDeclaration.class);
        definePropertyDescriptor(IGNORED_ANNOTATIONS);
    }

    @Override
    public Object visit(ASTClassDeclaration node, Object data) {
        if (!isInnerClass(node)
            || isInnerClass(node.getSuperClassTypeNode())
            || JavaAstUtils.hasAnyAnnotation(node, getProperty(IGNORED_ANNOTATIONS))
            || referencesOuterInstanceMember(node)) {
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

    private static boolean isInnerClass(ASTClassType node) {
        if (node == null) {
            return false;
        }
        JTypeMirror typeMirror = node.getTypeMirror();
        return !typeMirror.getSymbol().isStatic() && typeMirror.getSymbol().getEnclosingClass() != null;
    }

    private static boolean referencesOuterInstanceMember(ASTClassDeclaration node) {
        return node.descendants(ASTVariableAccess.class).crossFindBoundaries()
                   .any(InnerClassMayBeStaticRule::isOuterInstanceField)
            || node.descendants(ASTMethodCall.class).crossFindBoundaries()
                   .any(call -> isOuterInstanceMethodCall(call, node))
            || node.descendants(ASTConstructorCall.class).crossFindBoundaries()
                .any(call -> isOtherInnerClassConstructorCall(call, node))
            || node.descendants(ASTMethodReference.class).crossFindBoundaries()
                   .any(ref -> isQualifiedOuterMethodRef(ref, node))
            || node.descendants(ASTThisExpression.class).crossFindBoundaries()
                   .any(thisExpr -> hasOuterQualifier(thisExpr.getQualifier(), node))
            || node.descendants(ASTSuperExpression.class).crossFindBoundaries()
                   .any(superExpr -> hasOuterQualifier(superExpr.getQualifier(), node))
            || node.descendants(ASTTypeArguments.class).crossFindBoundaries()
                .any(typeParameter -> containsOuterTypeParam(typeParameter, node));
    }

    private static boolean containsOuterTypeParam(ASTTypeArguments classType, ASTClassDeclaration node) {
        return classType.toStream().any(tt -> tt instanceof ASTClassType
                && tt.getTypeMirror().isTypeVariable()
                && isOuterTypeParam(tt, node));
    }

    private static boolean isOuterTypeParam(ASTType tt, ASTClassDeclaration innerTypeNode) {
        JTypeDeclSymbol symbol = tt.getTypeMirror().getSymbol();
        return symbol != null && !Objects.equals(symbol.getEnclosingClass(), innerTypeNode.getSymbol());
    }

    private static boolean isOuterInstanceField(ASTVariableAccess access) {
        JVariableSymbol symbol = access.getReferencedSym();
        if (!(symbol instanceof JFieldSymbol) || ((JFieldSymbol) symbol).isStatic()) {
            return false;
        }
        JTypeMirror enclosing = symbol.getTypeSystem().rawType(((JFieldSymbol) symbol).getEnclosingClass());
        return !access.getEnclosingType().getTypeMirror().isSubtypeOf(
                enclosing);
    }

    private static boolean isOuterInstanceMethodCall(ASTMethodCall call, ASTTypeDeclaration innerType) {
        if (call.getQualifier() != null) {
            return hasOuterQualifier(JavaAstUtils.getThisOrSuperQualifier(call.getQualifier()), innerType);
        }
        JMethodSig methodType = call.getMethodType();
        return !methodType.isStatic()
            && !innerType.getTypeMirror().isSubtypeOf(methodType.getDeclaringType());
    }

    private static boolean isOtherInnerClassConstructorCall(ASTConstructorCall call, ASTTypeDeclaration innerType) {
        JTypeMirror cratedClass = call.getTypeMirror();
        return !cratedClass.getSymbol().isStatic()
                && cratedClass.getSymbol().getEnclosingClass() != null
                && !cratedClass.equals(innerType.getTypeMirror());
    }

    private static boolean isQualifiedOuterMethodRef(ASTMethodReference ref, ASTTypeDeclaration innerType) {
        return !ref.getReferencedMethod().isStatic()
            && ref.getReferencedMethod().getSymbol().getEnclosingClass().equals(innerType.getSymbol())
            && hasOuterQualifier(JavaAstUtils.getThisOrSuperQualifier(ref.getQualifier()), innerType);
    }

    private static boolean hasOuterQualifier(ASTClassType qualifier, ASTTypeDeclaration innerType) {
        return qualifier != null && !Objects.equals(qualifier.getTypeMirror().getSymbol(), innerType.getSymbol());
    }
}
