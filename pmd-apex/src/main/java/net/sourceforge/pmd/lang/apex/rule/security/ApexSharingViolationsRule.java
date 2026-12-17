/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.apex.rule.security;

import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import org.checkerframework.checker.nullness.qual.NonNull;

import net.sourceforge.pmd.lang.apex.ast.ASTDmlDeleteStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTDmlInsertStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTDmlMergeStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTDmlUndeleteStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTDmlUpdateStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTDmlUpsertStatement;
import net.sourceforge.pmd.lang.apex.ast.ASTMethodCallExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTModifierNode;
import net.sourceforge.pmd.lang.apex.ast.ASTSoqlExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTSoslExpression;
import net.sourceforge.pmd.lang.apex.ast.ASTUserClass;
import net.sourceforge.pmd.lang.apex.ast.ApexNode;
import net.sourceforge.pmd.lang.apex.rule.AbstractApexRule;
import net.sourceforge.pmd.lang.apex.rule.internal.Helper;
import net.sourceforge.pmd.lang.rule.RuleTargetSelector;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * Finds Apex class that do not define sharing
 *
 * @author sergey.gorbaty
 */
public class ApexSharingViolationsRule extends AbstractApexRule {

    /**
     * Keep track of previously reported violations to avoid duplicates.
     */
    private Map<ApexNode<?>, Object> localCacheOfReportedNodes = new WeakHashMap<>();

    @Override
    protected @NonNull RuleTargetSelector buildTargetSelector() {
        return RuleTargetSelector.forTypes(
                ASTDmlDeleteStatement.class,
                ASTDmlInsertStatement.class,
                ASTDmlMergeStatement.class,
                ASTDmlUndeleteStatement.class,
                ASTDmlUpdateStatement.class,
                ASTDmlUpsertStatement.class,
                ASTMethodCallExpression.class,
                ASTSoqlExpression.class,
                ASTSoslExpression.class);
    }

    @Override
    public void start(RuleContext ctx) {
        super.start(ctx);
        localCacheOfReportedNodes.clear();
    }

    @Override
    public Object visit(ASTSoqlExpression node, Object data) {
        RuleContext ctx = (RuleContext) data;

        checkForViolation(node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTSoslExpression node, Object data) {
        RuleContext ctx = (RuleContext) data;

        checkForViolation(node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTDmlUpsertStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        checkForViolation(node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTDmlUpdateStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        checkForViolation(node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTDmlUndeleteStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        checkForViolation(node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTDmlMergeStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        checkForViolation(node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTDmlInsertStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        checkForViolation(node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTDmlDeleteStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        checkForViolation(node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTMethodCallExpression node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (Helper.isAnyDatabaseMethodCall(node)) {
            checkForViolation(node, ctx);
        }

        return null;
    }

    private void checkForViolation(ApexNode<?> node, RuleContext ctx) {
        // The closest ASTUserClass class in the tree hierarchy is the node that requires the sharing declaration
        ASTUserClass sharingDeclarationClass = node.ancestors(ASTUserClass.class).first();

        // This is null in the case of triggers
        if (sharingDeclarationClass != null) {
            // Apex allows a single level of class nesting. Check to see if sharingDeclarationClass has an outer class
            ASTUserClass outerClass = sharingDeclarationClass.ancestors(ASTUserClass.class).first();
            // The test annotation needs to be on the outermost class
            ASTUserClass testAnnotationClass = Optional.ofNullable(outerClass).orElse(sharingDeclarationClass);

            if (!Helper.isTestMethodOrClass(testAnnotationClass) && !Helper.isSystemLevelClass(sharingDeclarationClass) && !isSharingPresent(sharingDeclarationClass)) {
                // The violation is reported on the class, not the node that performs ctx access
                reportViolation(sharingDeclarationClass, ctx);
            }
        }
    }

    private void reportViolation(ApexNode<?> node, RuleContext ctx) {
        ASTModifierNode modifier = node.firstChild(ASTModifierNode.class);
        // A class without modifiers has a modifier node without location; report the class name instead
        if (modifier != null && modifier.hasRealLoc()) {
            if (localCacheOfReportedNodes.put(modifier, ctx) == null) {
                ctx.addViolation(modifier);
            }
        } else {
            if (localCacheOfReportedNodes.put(node, ctx) == null) {
                ctx.addViolation(node);
            }
        }
    }

    /**
     * Does class have sharing keyword declared?
     *
     * @param node
     * @return
     */
    private boolean isSharingPresent(ASTUserClass node) {
        return node.getModifiers().isWithoutSharing() || node.getModifiers().isWithSharing()
                || node.getModifiers().isInheritedSharing();
    }

}
