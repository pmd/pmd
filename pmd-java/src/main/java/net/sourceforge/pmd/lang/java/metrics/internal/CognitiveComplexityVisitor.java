/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.metrics.internal;

import java.util.ArrayDeque;
import java.util.Deque;

import net.sourceforge.pmd.lang.java.ast.ASTBreakStatement;
import net.sourceforge.pmd.lang.java.ast.ASTCatchClause;
import net.sourceforge.pmd.lang.java.ast.ASTClassBody;
import net.sourceforge.pmd.lang.java.ast.ASTConditionalExpression;
import net.sourceforge.pmd.lang.java.ast.ASTContinueStatement;
import net.sourceforge.pmd.lang.java.ast.ASTDoStatement;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTForStatement;
import net.sourceforge.pmd.lang.java.ast.ASTForeachStatement;
import net.sourceforge.pmd.lang.java.ast.ASTIfStatement;
import net.sourceforge.pmd.lang.java.ast.ASTInfixExpression;
import net.sourceforge.pmd.lang.java.ast.ASTLambdaExpression;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTSwitchExpression;
import net.sourceforge.pmd.lang.java.ast.ASTSwitchStatement;
import net.sourceforge.pmd.lang.java.ast.ASTWhileStatement;
import net.sourceforge.pmd.lang.java.ast.BinaryOp;
import net.sourceforge.pmd.lang.java.ast.JavaNode;
import net.sourceforge.pmd.lang.java.ast.JavaVisitorBase;
import net.sourceforge.pmd.lang.java.symbols.JExecutableSymbol;
import net.sourceforge.pmd.lang.java.symbols.JMethodSymbol;


/**
 * Visitor for the Cognitive Complexity metric.
 *
 * @author Denis Borovikov
 * @since 6.35.0
 */
public class CognitiveComplexityVisitor extends JavaVisitorBase<CognitiveComplexityVisitor.State, Void> {

    /** Instance. */
    public static final CognitiveComplexityVisitor INSTANCE = new CognitiveComplexityVisitor();

    public static class State {


        private int complexity = 0;
        private int nestingLevel = 0;

        private final Deque<ASTMethodDeclaration> methodStack;

        public State(JavaNode topNode) {
            this.methodStack = new ArrayDeque<>();
            // push enclosing methods on the stack
            // so that the stack is independent of where we started the visitor;
            topNode.ancestors()
                   .filterIs(ASTMethodDeclaration.class)
                   .forEach(methodStack::addLast);

        }

        public int getComplexity() {
            return complexity;
        }

        void hybridComplexity() {
            complexity++;
            nestingLevel++;
        }

        void fundamentalComplexity() {
            complexity++;
        }

        void structuralComplexity() {
            complexity++;
            complexity += nestingLevel;
            nestingLevel++;
        }

        void increaseNestingLevel() {
            nestingLevel++;
        }

        void decreaseNestingLevel() {
            nestingLevel--;
        }

        void pushMethod(ASTMethodDeclaration calledMethod) {
            methodStack.push(calledMethod);
        }

        void popMethod() {
            methodStack.pop();
        }

        void callMethod(JMethodSymbol calledMethod) {
            ASTMethodDeclaration methodNode = calledMethod.tryGetNode();
            if (methodNode != null && methodStack.contains(methodNode)) {
                // This means it's a recursive call.
                // Note that we consider the entire stack and not just the top.
                // This is an arbitrary decision that may cause FPs...
                // Specifically it matters when anonymous classes are involved.
                // void outer() {
                //     Runnable r = new Runnable(){
                //       public void run(){
                //         outer();
                //       }
                //     };
                //
                //     r = () -> outer();
                // }
                //
                // If we only consider the top of the stack, then within the anonymous class, `outer()`
                // is not counted as a recursive call. This means the anonymous class
                // has lower complexity than the lambda (because in the lambda the top
                // of the stack is `outer`).
                //
                // TODO Arguably this could be improved by adding a complexity point
                // for anonymous classes, because they're syntactically heavyweight.
                // This would incentivize using lambdas.
                fundamentalComplexity();
            }
        }

        @Override
        public String toString() {
            return "State{complexity=" + complexity
                + ", nestingLevel=" + nestingLevel + '}';
        }
    }

    @Override
    public Void visit(ASTIfStatement node, State state) {
        boolean isNotElseIf = !(node.getParent() instanceof ASTIfStatement);

        node.getCondition().acceptVisitor(this, state);

        if (isNotElseIf) {
            state.structuralComplexity();
        }
        node.getThenBranch().acceptVisitor(this, state);
        if (isNotElseIf) {
            state.decreaseNestingLevel();
        }

        if (node.hasElse()) {
            state.hybridComplexity();
            node.getElseBranch().acceptVisitor(this, state);
            state.decreaseNestingLevel();
        }

        return null;
    }

    @Override
    public Void visit(ASTContinueStatement node, State state) {

        // hack to detect if there is a label
        boolean hasLabel = node.getLabel() != null;

        if (hasLabel) {
            state.fundamentalComplexity();
        }
        return visitChildren(node, state);
    }

    @Override
    public Void visit(ASTBreakStatement node, State state) {

        // hack to detect if there is a label
        boolean hasLabel = node.getLabel() != null;

        if (hasLabel) {
            state.fundamentalComplexity();
        }

        return visitChildren(node, state);
    }

    @Override
    public Void visit(ASTInfixExpression node, State state) {
        if (isConditional(node) && !isConditional(node.getParent())) {
            // Count one fundamental increment per sequence of like operators
            // in the whole && / || expression, in source order. Counting the
            // operators as the visitor meets them in tree order instead
            // undercounts alternating operators (a && b || c && d has three
            // sequences, but both && nodes are visited in a row under the ||)
            // and lets a sequence in a second argument, a ternary branch or
            // a lambda continue the previous one (#7555). A negated operand
            // is not a && / || node, so a && !(b && c) still counts as two
            // sequences: the inner expression is visited on its own below.
            countBooleanSequences(node, state);
        }
        return visitChildren(node, state);
    }

    private static boolean isConditional(JavaNode node) {
        if (!(node instanceof ASTInfixExpression)) {
            return false;
        }
        BinaryOp op = ((ASTInfixExpression) node).getOperator();
        return op == BinaryOp.CONDITIONAL_AND || op == BinaryOp.CONDITIONAL_OR;
    }

    private static void countBooleanSequences(ASTInfixExpression node, State state) {
        BinaryOp previous = collectOperators(node.getLeftOperand(), null, state);
        if (previous != node.getOperator()) {
            state.fundamentalComplexity();
        }
        collectOperators(node.getRightOperand(), node.getOperator(), state);
    }

    // Walks a && / || expression in source order, adding one fundamental
    // increment whenever the operator changes, and returns the last
    // operator seen (or the incoming one if the operand holds none).
    private static BinaryOp collectOperators(ASTExpression operand, BinaryOp previous, State state) {
        if (!isConditional(operand)) {
            return previous;
        }
        ASTInfixExpression infix = (ASTInfixExpression) operand;
        previous = collectOperators(infix.getLeftOperand(), previous, state);
        if (previous != infix.getOperator()) {
            state.fundamentalComplexity();
            previous = infix.getOperator();
        }
        return collectOperators(infix.getRightOperand(), previous, state);
    }

    @Override
    public Void visit(ASTMethodDeclaration node, State state) {

        state.pushMethod(node);
        visitChildren(node, state);
        state.popMethod();

        return null;
    }

    @Override
    public Void visit(ASTMethodCall node, State state) {

        JExecutableSymbol calledSymbol = node.getOverloadSelectionInfo().getMethodType().getSymbol();
        if (calledSymbol instanceof JMethodSymbol) {
            state.callMethod((JMethodSymbol) calledSymbol);
        }
        return visitChildren(node, state);
    }

    @Override
    public Void visit(ASTForStatement node, State state) {
        return structural(node, state);
    }

    @Override
    public Void visit(ASTForeachStatement node, State state) {
        return structural(node, state);
    }

    @Override
    public Void visit(ASTSwitchExpression node, State state) {
        return structural(node, state);
    }

    @Override
    public Void visit(ASTSwitchStatement node, State state) {
        return structural(node, state);
    }

    @Override
    public Void visit(ASTLambdaExpression node, State state) {
        return nonStructural(node, state);
    }

    @Override
    public Void visit(ASTClassBody node, State state) {
        return nonStructural(node, state);
    }


    @Override
    public Void visit(ASTWhileStatement node, State state) {
        return structural(node, state);
    }

    @Override
    public Void visit(ASTCatchClause node, State state) {
        return structural(node, state);
    }

    @Override
    public Void visit(ASTDoStatement node, State state) {
        return structural(node, state);
    }

    @Override
    public Void visit(ASTConditionalExpression node, State state) {
        return structural(node, state);
    }


    private Void nonStructural(JavaNode node, State state) {
        state.increaseNestingLevel();
        visitChildren(node, state);
        state.decreaseNestingLevel();
        return null;
    }

    private Void structural(JavaNode node, State state) {
        state.structuralComplexity();
        visitChildren(node, state);
        state.decreaseNestingLevel();
        return null;
    }
}
