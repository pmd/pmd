/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import java.lang.reflect.Modifier;

import net.sourceforge.pmd.lang.ast.NodeStream;
import net.sourceforge.pmd.lang.java.ast.ASTArrayAllocation;
import net.sourceforge.pmd.lang.java.ast.ASTArrayDimExpr;
import net.sourceforge.pmd.lang.java.ast.ASTArrayInitializer;
import net.sourceforge.pmd.lang.java.ast.ASTArrayTypeDim;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTLambdaExpression;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTReturnStatement;
import net.sourceforge.pmd.lang.java.ast.ASTVariableId;
import net.sourceforge.pmd.lang.java.ast.ModifierOwner.Visibility;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.symbols.JFieldSymbol;
import net.sourceforge.pmd.lang.java.symbols.JVariableSymbol;
import net.sourceforge.pmd.lang.java.types.JMethodSig;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * Flags methods that expose an internal array through their return value.
 */
public class MethodReturnsInternalArrayRule extends AbstractJavaRulechainRule {

    public MethodReturnsInternalArrayRule() {
        super(ASTMethodDeclaration.class, ASTLambdaExpression.class);
    }

    @Override
    public Object visit(ASTMethodDeclaration method, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (!method.getResultTypeNode().getTypeMirror().isArray()
            || method.getVisibility() == Visibility.V_PRIVATE) {
            return null;
        }

        ArrayEscapeAnalysis analysis = new ArrayEscapeAnalysis(method, ArrayEscapeAnalysis.Target.FIELD);

        for (ASTReturnStatement returnStmt : method.descendants(ASTReturnStatement.class)) {
            if (JavaAstUtils.getReturnTarget(returnStmt) != method) {
                continue;
            }
            analysis.sources(returnStmt.getExpr())
                    .filter(MethodReturnsInternalArrayRule::isInternalArrayReference)
                    .findFirst()
                    .ifPresent(ref -> ctx.addViolation(returnStmt, ref.getName()));
        }
        return null;
    }

    @Override
    public Object visit(ASTLambdaExpression lambda, Object data) {
        RuleContext ctx = (RuleContext) data;

        JMethodSig functionalMethod = lambda.getFunctionalMethod();
        if (functionalMethod == null
            || functionalMethod.getSymbol().isUnresolved()
            || !functionalMethod.getReturnType().isArray()) {
            return null;
        }

        ArrayEscapeAnalysis analysis = new ArrayEscapeAnalysis(lambda, ArrayEscapeAnalysis.Target.FIELD);

        if (lambda.isExpressionBody()) {
            analysis.sources(lambda.getExpressionBody())
                    .filter(MethodReturnsInternalArrayRule::isInternalArrayReference)
                    .findFirst()
                    .ifPresent(ref -> ctx.addViolation(lambda, ref.getName()));
        } else {
            for (ASTReturnStatement returnStmt : lambda.descendants(ASTReturnStatement.class)) {
                if (JavaAstUtils.getReturnTarget(returnStmt) != lambda) {
                    continue;
                }
                analysis.sources(returnStmt.getExpr())
                        .filter(MethodReturnsInternalArrayRule::isInternalArrayReference)
                        .findFirst()
                        .ifPresent(ref -> ctx.addViolation(returnStmt, ref.getName()));
            }
        }
        return null;
    }

    private static boolean isInternalArrayReference(ASTNamedReferenceExpr reference) {
        JVariableSymbol symbol = reference.getReferencedSym();
        if (symbol instanceof JFieldSymbol) {
            JFieldSymbol field = (JFieldSymbol) symbol;
            return JavaAstUtils.isRefToFieldOfThisInstance(reference)
                || field.isStatic() && isInternal(field) && !isZeroLengthArrayConstant(field);
        }
        return false;
    }

    private static boolean isInternal(JFieldSymbol field) {
        return !Modifier.isPublic(field.getModifiers())
            && !field.isUnresolved();
    }

    private static boolean isZeroLengthArrayConstant(JFieldSymbol sym) {
        return sym.isFinal()
                && NodeStream.of(sym.tryGetNode())
                         .map(ASTVariableId::getInitializer)
                         .filter(MethodReturnsInternalArrayRule::isZeroLengthArrayExpr)
                         .nonEmpty();
    }

    private static boolean isZeroLengthArrayExpr(ASTExpression expr) {
        if (expr instanceof ASTArrayInitializer) {
            return ((ASTArrayInitializer) expr).length() == 0;
        } else if (expr instanceof ASTArrayAllocation) {
            ASTArrayInitializer init = ((ASTArrayAllocation) expr).getArrayInitializer();
            if (init != null) {
                return init.length() == 0;
            }
            ASTArrayTypeDim firstChild = ((ASTArrayAllocation) expr).getTypeNode().getDimensions().getFirstChild();
            if (firstChild instanceof ASTArrayDimExpr) {
                return JavaAstUtils.isLiteralInt(((ASTArrayDimExpr) firstChild).getLengthExpression(), 0);
            }
        }
        return false;
    }
}
