/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import java.util.LinkedHashSet;
import java.util.Set;

import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr;
import net.sourceforge.pmd.lang.java.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.java.ast.ASTExecutableDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTFieldAccess;
import net.sourceforge.pmd.lang.java.ast.ASTFormalParameter;
import net.sourceforge.pmd.lang.java.ast.ModifierOwner.Visibility;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass;
import net.sourceforge.pmd.lang.java.symbols.JVariableSymbol;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.properties.PropertyFactory;

/**
 * If a method or constructor receives an array as an argument, the array should
 * be cloned instead of directly stored. This prevents future changes from the
 * user from affecting the original array.
 */
public class ArrayIsStoredDirectlyRule extends AbstractJavaRulechainRule {

    private static final PropertyDescriptor<Boolean> ALLOW_PRIVATE =
        PropertyFactory.booleanProperty("allowPrivate")
                       .defaultValue(true)
                       .desc("If true, allow private methods/constructors to store arrays directly")
                       .build();

    public ArrayIsStoredDirectlyRule() {
        super(ASTAssignmentExpression.class);
        definePropertyDescriptor(ALLOW_PRIVATE);
    }

    @Override
    public Object visit(ASTAssignmentExpression assignment, Object data) {
        ASTAssignableExpr target = assignment.getLeftOperand();
        if (assignment.isCompound() || !JavaAstUtils.isRefToFieldOfThisInstance(target)
            || target instanceof ASTFieldAccess && ((ASTFieldAccess) target).getReferencedSym().isStatic()) {
            return null;
        }

        Set<JVariableSymbol> parameters = new LinkedHashSet<>();
        for (ASTExecutableDeclaration method : assignment.ancestors(ASTExecutableDeclaration.class)) {
            if (method.getVisibility() != Visibility.V_PRIVATE || !getProperty(ALLOW_PRIVATE)) {
                for (ASTFormalParameter parameter : method.getFormalParameters()) {
                    if (parameter.getTypeMirror().isArray()) {
                        parameters.add(parameter.getVarId().getSymbol());
                    }
                }
            }
        }
        if (!parameters.isEmpty()) {
            StoredArrayParameterAnalysis analysis = new StoredArrayParameterAnalysis(DataflowPass.getDataflowResult(assignment.getRoot()));
            Set<JVariableSymbol> roots = analysis.storedParameters(assignment.getRightOperand(), parameters);
            for (JVariableSymbol parameter : parameters) {
                if (roots.contains(parameter)) {
                    asCtx(data).addViolation(assignment, parameter.getSimpleName());
                    break;
                }
            }
        }
        return null;
    }
}
