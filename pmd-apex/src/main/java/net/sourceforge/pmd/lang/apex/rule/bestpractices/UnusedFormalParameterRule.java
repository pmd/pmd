/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.apex.rule.bestpractices;

import static net.sourceforge.pmd.properties.PropertyFactory.booleanProperty;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import org.checkerframework.checker.nullness.qual.NonNull;

import net.sourceforge.pmd.lang.apex.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTBlockStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTEmptyReferenceExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTExpressionStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTMethod;
import net.sourceforge.pmd.lang.apex.ast.ASTModifierNode;
import net.sourceforge.pmd.lang.apex.ast.ASTParameter;
import net.sourceforge.pmd.lang.apex.ast.ASTPostfixExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTPrefixExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTReferenceExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTVariableExpression;
import net.sourceforge.pmd.lang.apex.ast.ApexNode;
import net.sourceforge.pmd.lang.apex.ast.AssignmentOperator;
import net.sourceforge.pmd.lang.apex.ast.PrefixOperator;
import net.sourceforge.pmd.lang.apex.rule.AbstractApexRule;
import net.sourceforge.pmd.lang.rule.RuleTargetSelector;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.reporting.RuleContext;

public class UnusedFormalParameterRule extends AbstractApexRule {

    private static final PropertyDescriptor<Boolean> CHECK_ALL = booleanProperty("checkAll")
        .desc("Check all methods, including non-private ones").defaultValue(false).build();

    public UnusedFormalParameterRule() {
        definePropertyDescriptor(CHECK_ALL);
    }

    @Override
    protected @NonNull RuleTargetSelector buildTargetSelector() {
        return RuleTargetSelector.forTypes(ASTMethod.class);
    }

    @Override
    public Object visit(ASTMethod node, Object data) {
        ASTModifierNode modifiers = node.getModifiers();
        ASTBlockStatement body = node.firstChild(ASTBlockStatement.class);
        if (node.getArity() == 0 || body == null || modifiers.isAbstract() || modifiers.isOverride()
            || !getProperty(CHECK_ALL)
                && (modifiers.isPublic() || modifiers.isProtected() || modifiers.isGlobal())) {
            return null;
        }

        Set<String> usages = new HashSet<>();
        body.descendants(ASTVariableExpression.class)
            .filter(expression -> expression.firstChild(ASTEmptyReferenceExpression.class) != null)
            .filter(UnusedFormalParameterRule::isRead)
            .forEach(expression -> usages.add(expression.getImage().toLowerCase(Locale.ROOT)));
        body.descendants(ASTReferenceExpression.class)
            .filter(expression -> expression.getNumChildren() == 0)
            .forEach(expression -> usages.add(expression.getImage().toLowerCase(Locale.ROOT)));
        usages.addAll(UnusedLocalVariableRule.findBindingsInSOSLQueries(body));
        usages.addAll(UnusedLocalVariableRule.findBindingsInSOQLStringLiterals(body));

        RuleContext ctx = (RuleContext) data;
        for (ASTParameter parameter : node.children(ASTParameter.class)) {
            String name = parameter.getImage();
            String normalized = name.toLowerCase(Locale.ROOT);
            if (!normalized.startsWith("ignored") && !normalized.startsWith("unused")
                && !"_".equals(name) && !usages.contains(normalized)) {
                ctx.addViolation(parameter, node.isConstructor() ? "constructor" : "method", name);
            }
        }
        return null;
    }

    private static boolean isRead(ASTVariableExpression expression) {
        ApexNode<?> parent = expression.getParent();
        if (parent instanceof ASTAssignmentExpression && parent.getChild(0) == expression) {
            return ((ASTAssignmentExpression) parent).getOp() != AssignmentOperator.EQUALS
                && !(parent.getParent() instanceof ASTExpressionStatement);
        }
        if (parent.getParent() instanceof ASTExpressionStatement) {
            if (parent instanceof ASTPostfixExpression) {
                return false;
            }
            if (parent instanceof ASTPrefixExpression) {
                PrefixOperator op = ((ASTPrefixExpression) parent).getOp();
                return op != PrefixOperator.INCREMENT && op != PrefixOperator.DECREMENT;
            }
        }
        return true;
    }
}
