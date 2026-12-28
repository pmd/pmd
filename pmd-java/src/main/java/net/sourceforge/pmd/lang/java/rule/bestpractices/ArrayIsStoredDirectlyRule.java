/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import net.sourceforge.pmd.lang.ast.NodeStream;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.java.ast.ASTExecutableDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTFormalParameter;
import net.sourceforge.pmd.lang.java.ast.ModifierOwner.Visibility;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.symbols.JVariableSymbol;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.properties.PropertyFactory;
import net.sourceforge.pmd.reporting.RuleContext;
import net.sourceforge.pmd.util.DataMap;

/**
 * If a method or constructor receives an array as an argument, the array should
 * be cloned instead of directly stored. This prevents future changes from the
 * user from affecting the original array.
 */
public class ArrayIsStoredDirectlyRule extends AbstractJavaRulechainRule {

    private static final DataMap.SimpleDataKey<ArrayEscapeAnalysis> ANALYSIS = DataMap.simpleDataKey("java.array.stores");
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
        RuleContext ctx = (RuleContext) data;

        if (assignment.isCompound() || !JavaAstUtils.isRefToFieldOfThisInstance(assignment.getLeftOperand())) {
            return null;
        }

        // Include all enclosing methods, since local and anonymous classes can capture their parameters.
        NodeStream<ASTExecutableDeclaration> scopes = assignment.ancestors(ASTExecutableDeclaration.class);
        List<ASTFormalParameter> parameters = scopes
            .filter(method -> method.getVisibility() != Visibility.V_PRIVATE || !getProperty(ALLOW_PRIVATE))
            .flatMap(method -> method.getFormalParameters().toStream())
            .filter(param -> param.getTypeMirror().isArray())
            .toList();
        if (parameters.isEmpty()) {
            return null;
        }

        ASTExecutableDeclaration owner = scopes.firstOrThrow();
        ArrayEscapeAnalysis analysis = owner.getUserMap().computeIfAbsent(ANALYSIS,
            () -> new ArrayEscapeAnalysis(owner, ArrayEscapeAnalysis.Target.PARAMETER));
        Set<JVariableSymbol> sources = analysis.sources(assignment.getRightOperand())
                                               .map(ASTNamedReferenceExpr::getReferencedSym)
                                               .collect(Collectors.toSet());
        // Report once, preferring the innermost scope and then declaration order.
        for (ASTFormalParameter parameter : parameters) {
            if (sources.contains(parameter.getVarId().getSymbol())) {
                ctx.addViolation(assignment, parameter.getVarId().getName());
                break;
            }
        }
        return null;
    }
}
