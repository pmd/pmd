/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.apex.rule.security;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.sourceforge.pmd.lang.apex.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTBinaryExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTFieldDeclaration;
import net.sourceforge.pmd.lang.apex.ast.ASTMethod;
import net.sourceforge.pmd.lang.apex.ast.ASTMethodCallExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTReturnStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTUserClass;
import net.sourceforge.pmd.lang.apex.ast.ASTVariableDeclaration;
import net.sourceforge.pmd.lang.apex.ast.ASTVariableExpression;
import net.sourceforge.pmd.lang.apex.ast.ApexNode;
import net.sourceforge.pmd.lang.apex.rule.AbstractApexRule;
import net.sourceforge.pmd.lang.apex.rule.internal.Helper;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * Detects potential XSS when controller extracts a variable from URL query and
 * uses it without escaping first
 *
 * @author sergey.gorbaty
 *
 */
public class ApexXSSFromURLParamRule extends AbstractApexRule {
    private static final String[] URL_PARAMETER_METHOD = new String[] { "ApexPages", "currentPage", "getParameters",
        "get", };
    private static final String[] HTML_ESCAPING = new String[] { "ESAPI", "encoder", "SFDC_HTMLENCODE" };
    private static final String[] JS_ESCAPING = new String[] { "ESAPI", "encoder", "SFDC_JSENCODE" };
    private static final String[] JSINHTML_ESCAPING = new String[] { "ESAPI", "encoder", "SFDC_JSINHTMLENCODE" };
    private static final String[] URL_ESCAPING = new String[] { "ESAPI", "encoder", "SFDC_URLENCODE" };
    private static final String[] STRING_HTML3 = new String[] { "String", "escapeHtml3" };
    private static final String[] STRING_HTML4 = new String[] { "String", "escapeHtml4" };
    private static final String[] STRING_XML = new String[] { "String", "escapeXml" };
    private static final String[] STRING_ECMASCRIPT = new String[] { "String", "escapeEcmaScript" };
    private static final String[] INTEGER_VALUEOF = new String[] { "Integer", "valueOf" };
    private static final String[] ID_VALUEOF = new String[] { "ID", "valueOf" };
    private static final String[] DOUBLE_VALUEOF = new String[] { "Double", "valueOf" };
    private static final String[] BOOLEAN_VALUEOF = new String[] { "Boolean", "valueOf" };
    private static final String[] STRING_ISEMPTY = new String[] { "String", "isEmpty" };
    private static final String[] STRING_ISBLANK = new String[] { "String", "isBlank" };
    private static final String[] STRING_ISNOTBLANK = new String[] { "String", "isNotBlank" };

    private final Set<String> urlParameterStrings = new HashSet<>();

    @Override
    public Object visit(ASTUserClass node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (Helper.isTestMethodOrClass(node) || Helper.isSystemLevelClass(node)) {
            return null; // stops all the rules
        }

        return super.visit(node, ctx);
    }

    @Override
    public Object visit(ASTAssignmentExpression node, Object data) {
        RuleContext ctx = (RuleContext) data;

        findTaintedVariables(node, ctx);
        processVariableAssignments(node, ctx, false);
        return null;
    }

    @Override
    public Object visit(ASTVariableDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;

        findTaintedVariables(node, ctx);
        processVariableAssignments(node, ctx, true);
        return null;
    }

    @Override
    public Object visit(ASTFieldDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;

        findTaintedVariables(node, ctx);
        processVariableAssignments(node, ctx, true);
        return null;
    }

    @Override
    public Object visit(ASTMethodCallExpression node, Object data) {
        RuleContext ctx = (RuleContext) data;

        processEscapingMethodCalls(node, ctx);
        processInlineMethodCalls(node, ctx, false);
        return null;
    }

    @Override
    public Object visit(ASTReturnStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        ASTBinaryExpression binaryExpression = node.firstChild(ASTBinaryExpression.class);
        if (binaryExpression != null) {
            processBinaryExpression(binaryExpression, ctx);
        }

        ASTMethodCallExpression methodCall = node.firstChild(ASTMethodCallExpression.class);
        if (methodCall != null) {
            String retType = getReturnType(node);
            if ("string".equalsIgnoreCase(retType)) {
                processInlineMethodCalls(methodCall, ctx, true);
            }
        }

        List<ASTVariableExpression> nodes = node.children(ASTVariableExpression.class).toList();

        for (ASTVariableExpression varExpression : nodes) {
            if (urlParameterStrings.contains(Helper.getFQVariableName(varExpression))) {
                ctx.addViolation(nodes.get(0));
            }
        }

        return null;
    }

    private String getReturnType(ASTReturnStatement node) {
        ASTMethod method = node.ancestors(ASTMethod.class).first();
        if (method != null) {
            return method.getReturnType();
        }

        return "";
    }

    private boolean isEscapingMethod(ASTMethodCallExpression methodNode) {
        // escaping methods
        return Helper.isMethodCallChain(methodNode, HTML_ESCAPING) || Helper.isMethodCallChain(methodNode, JS_ESCAPING)
                || Helper.isMethodCallChain(methodNode, JSINHTML_ESCAPING)
                || Helper.isMethodCallChain(methodNode, URL_ESCAPING)
                || Helper.isMethodCallChain(methodNode, STRING_HTML3)
                || Helper.isMethodCallChain(methodNode, STRING_HTML4)
                || Helper.isMethodCallChain(methodNode, STRING_XML)
                || Helper.isMethodCallChain(methodNode, STRING_ECMASCRIPT)
                // safe casts that eliminate injection
                || Helper.isMethodCallChain(methodNode, INTEGER_VALUEOF)
                || Helper.isMethodCallChain(methodNode, DOUBLE_VALUEOF)
                || Helper.isMethodCallChain(methodNode, BOOLEAN_VALUEOF)
                || Helper.isMethodCallChain(methodNode, ID_VALUEOF)
                // safe boolean methods
                || Helper.isMethodCallChain(methodNode, STRING_ISEMPTY)
                || Helper.isMethodCallChain(methodNode, STRING_ISBLANK)
                || Helper.isMethodCallChain(methodNode, STRING_ISNOTBLANK);
    }

    private void processInlineMethodCalls(ASTMethodCallExpression methodNode, RuleContext ctx, final boolean isNested) {
        ASTMethodCallExpression nestedCall = methodNode.firstChild(ASTMethodCallExpression.class);
        if (nestedCall != null) {

            if (!isEscapingMethod(methodNode)) {
                processInlineMethodCalls(nestedCall, ctx, true);
            }
        }

        if (Helper.isMethodCallChain(methodNode, URL_PARAMETER_METHOD)) {
            if (isNested) {
                ctx.addViolation(methodNode);
            }
        }

    }

    private void findTaintedVariables(ApexNode<?> node, RuleContext ctx) {
        final ASTMethodCallExpression right = node.firstChild(ASTMethodCallExpression.class);
        // Looks for: (String) foo =
        // ApexPages.currentPage().getParameters().get(..)

        if (right != null) {
            if (Helper.isMethodCallChain(right, URL_PARAMETER_METHOD)) {
                ASTVariableExpression left = node.firstChild(ASTVariableExpression.class);

                String varType = null;

                if (node instanceof ASTVariableDeclaration) {
                    varType = ((ASTVariableDeclaration) node).getType();

                }

                if (left != null) {
                    if (varType == null || !"id".equalsIgnoreCase(varType)) {
                        urlParameterStrings.add(Helper.getFQVariableName(left));
                    }
                }
            }

            processEscapingMethodCalls(right, ctx);
        }
    }

    private void processEscapingMethodCalls(ASTMethodCallExpression methodNode, RuleContext ctx) {
        ASTMethodCallExpression nestedCall = methodNode.firstChild(ASTMethodCallExpression.class);
        if (nestedCall != null) {
            processEscapingMethodCalls(nestedCall, ctx);
        }

        final ASTVariableExpression variable = methodNode.firstChild(ASTVariableExpression.class);

        if (variable != null) {
            if (urlParameterStrings.contains(Helper.getFQVariableName(variable))) {
                if (!isEscapingMethod(methodNode)) {
                    ctx.addViolation(variable);
                }
            }
        }

    }

    private void processVariableAssignments(ApexNode<?> node, RuleContext ctx, final boolean reverseOrder) {
        ASTMethodCallExpression methodCallAssignment = node.firstChild(ASTMethodCallExpression.class);
        if (methodCallAssignment != null) {

            String varType = null;
            if (node instanceof ASTVariableDeclaration) {
                varType = ((ASTVariableDeclaration) node).getType();
            }

            if (varType == null || !"id".equalsIgnoreCase(varType)) {
                processInlineMethodCalls(methodCallAssignment, ctx, false);
            }
        }

        List<ASTVariableExpression> nodes = node.children(ASTVariableExpression.class).toList();

        switch (nodes.size()) {
        case 1: {
            // Look for: foo + bar
            final List<ASTBinaryExpression> ops = node.children(ASTBinaryExpression.class).toList();
            if (!ops.isEmpty()) {
                for (ASTBinaryExpression o : ops) {
                    processBinaryExpression(o, ctx);
                }
            }

        }
            break;
        case 2: {
            // Look for: foo = bar;
            final ASTVariableExpression right = reverseOrder ? nodes.get(0) : nodes.get(1);

            if (urlParameterStrings.contains(Helper.getFQVariableName(right))) {
                ctx.addViolation(right);
            }
        }
            break;
        default:
            break;
        }

    }

    private void processBinaryExpression(ApexNode<?> node, RuleContext ctx) {
        ASTBinaryExpression nestedBinaryExpression = node.firstChild(ASTBinaryExpression.class);
        if (nestedBinaryExpression != null) {
            processBinaryExpression(nestedBinaryExpression, ctx);
        }

        ASTMethodCallExpression methodCallAssignment = node.firstChild(ASTMethodCallExpression.class);
        if (methodCallAssignment != null) {
            processInlineMethodCalls(methodCallAssignment, ctx, true);
        }

        for (ASTVariableExpression n : node.children(ASTVariableExpression.class)) {

            if (urlParameterStrings.contains(Helper.getFQVariableName(n))) {
                ctx.addViolation(n);
            }
        }
    }

}
