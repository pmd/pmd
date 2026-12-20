/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.errorprone;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;

import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.java.ast.ASTBlock;
import net.sourceforge.pmd.lang.java.ast.ASTBreakStatement;
import net.sourceforge.pmd.lang.java.ast.ASTContinueStatement;
import net.sourceforge.pmd.lang.java.ast.ASTDoStatement;
import net.sourceforge.pmd.lang.java.ast.ASTFinallyClause;
import net.sourceforge.pmd.lang.java.ast.ASTForStatement;
import net.sourceforge.pmd.lang.java.ast.ASTForeachStatement;
import net.sourceforge.pmd.lang.java.ast.ASTReturnStatement;
import net.sourceforge.pmd.lang.java.ast.ASTSwitchStatement;
import net.sourceforge.pmd.lang.java.ast.ASTThrowStatement;
import net.sourceforge.pmd.lang.java.ast.ASTWhileStatement;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.properties.PropertyFactory;
import net.sourceforge.pmd.reporting.RuleContext;
import net.sourceforge.pmd.util.StringUtil;

public class AvoidBranchingStatementAsLastInLoopRule extends AbstractJavaRulechainRule {

    /**
     * @deprecated Since 7.21.0. Should have never been public.
     */
    @Deprecated
    public static final String CHECK_FOR = "for";

    /**
     * @deprecated Since 7.21.0. Should have never been public.
     */
    @Deprecated
    public static final String CHECK_DO = "do";

    /**
     * @deprecated Since 7.21.0. Should have never been public.
     */
    @Deprecated
    public static final String CHECK_WHILE = "while";

    private static final List<LoopTypes> DEFAULTS = Arrays.asList(LoopTypes.FOR, LoopTypes.DO, LoopTypes.WHILE);

    private enum LoopTypes {
        FOR, DO, WHILE
    }

    // TODO I don't think we need this configurability.
    // I think we should tone that down to just be able to ignore some type of statement,
    // but I can't see a use case to e.g. report only breaks in 'for' loops but not in 'while'.

    /**
     * @deprecated Since 7.21.0. Should have been private. This property descriptor is not used anymore.
     * Use {@link #getPropertyDescriptor(String)} instead.
     */
    @Deprecated
    public static final PropertyDescriptor<List<String>> CHECK_BREAK_LOOP_TYPES = propertyForDeprecated("break");

    /**
     * @deprecated Since 7.21.0. Should have been private. This property descriptor is not used anymore.
     * Use {@link #getPropertyDescriptor(String)} instead.
     */
    @Deprecated
    public static final PropertyDescriptor<List<String>> CHECK_CONTINUE_LOOP_TYPES = propertyForDeprecated("continue");

    /**
     * @deprecated Since 7.21.0. Should have been private. This property descriptor is not used anymore.
     * Use {@link #getPropertyDescriptor(String)} instead.
     */
    @Deprecated
    public static final PropertyDescriptor<List<String>> CHECK_RETURN_LOOP_TYPES = propertyForDeprecated("return");

    private static final PropertyDescriptor<List<LoopTypes>> CHECK_BREAK_LOOP_TYPES_PROPERTY = propertyFor("break");
    private static final PropertyDescriptor<List<LoopTypes>> CHECK_CONTINUE_LOOP_TYPES_PROPERTY = propertyFor("continue");
    private static final PropertyDescriptor<List<LoopTypes>> CHECK_RETURN_LOOP_TYPES_PROPERTY = propertyFor("return");
    private static final PropertyDescriptor<List<LoopTypes>> CHECK_THROW_LOOP_TYPES_PROPERTY = propertyFor("throw");



    public AvoidBranchingStatementAsLastInLoopRule() {
        super(ASTBreakStatement.class, ASTContinueStatement.class, ASTReturnStatement.class, ASTThrowStatement.class);
        definePropertyDescriptor(CHECK_BREAK_LOOP_TYPES_PROPERTY);
        definePropertyDescriptor(CHECK_CONTINUE_LOOP_TYPES_PROPERTY);
        definePropertyDescriptor(CHECK_RETURN_LOOP_TYPES_PROPERTY);
        definePropertyDescriptor(CHECK_THROW_LOOP_TYPES_PROPERTY);
    }


    @Override
    public Object visit(ASTBreakStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;

        // skip breaks, that are within a switch statement
        if (node.ancestors().get(1) instanceof ASTSwitchStatement) {
            return data;
        }
        checkInternal(CHECK_BREAK_LOOP_TYPES_PROPERTY, node, ctx);
        return null;
    }


    /**
     * @deprecated Since 7.21.0. Should have been private.
     */
    @Deprecated
    protected Object check(PropertyDescriptor<List<LoopTypes>> property, Node node, Object data) {
        checkInternal(property, node, (RuleContext) data);
        return null;
    }

    private void checkInternal(PropertyDescriptor<List<LoopTypes>> property, Node node, RuleContext ctx) {
        Node parent = node.getParent();
        while (parent instanceof ASTBlock) {
            parent = parent.getParent();
            if (parent instanceof ASTFinallyClause) {
                // get the parent of the block, in which the try statement is: ForStatement/Block/TryStatement/Finally
                // e.g. a ForStatement
                parent = ((ASTFinallyClause) parent).ancestors().get(2);
            }
        }
        if (parent instanceof ASTForStatement || parent instanceof ASTForeachStatement) {
            if (hasPropertyValue(property, LoopTypes.FOR)) {
                ctx.addViolation(node);
            }
        } else if (parent instanceof ASTWhileStatement) {
            if (hasPropertyValue(property, LoopTypes.WHILE)) {
                ctx.addViolation(node);
            }
        } else if (parent instanceof ASTDoStatement) {
            if (hasPropertyValue(property, LoopTypes.DO)) {
                ctx.addViolation(node);
            }
        }
    }


    /**
     * @deprecated Since 7.21.0. Should have been private.
     */
    @Deprecated
    protected boolean hasPropertyValue(PropertyDescriptor<List<String>> property, String value) {
        return getProperty(property).contains(value);
    }

    private boolean hasPropertyValue(PropertyDescriptor<List<LoopTypes>> property, LoopTypes value) {
        return getProperty(property).contains(value);
    }


    @Override
    public Object visit(ASTContinueStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;
        checkInternal(CHECK_CONTINUE_LOOP_TYPES_PROPERTY, node, ctx);
        return null;
    }


    @Override
    public Object visit(ASTReturnStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;
        checkInternal(CHECK_RETURN_LOOP_TYPES_PROPERTY, node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTThrowStatement node, Object data) {
        RuleContext ctx = (RuleContext) data;
        checkInternal(CHECK_THROW_LOOP_TYPES_PROPERTY, node, ctx);
        return null;
    }


    @Override
    public String dysfunctionReason() {
        return checksNothing() ? "All loop types are ignored" : null;
    }

    /**
     * @deprecated Since 7.21.0. Only used for backwards compatible property values.
     */
    @Deprecated
    private static PropertyDescriptor<List<String>> propertyForDeprecated(String stmtName) {
        return PropertyFactory.stringListProperty("check" + StringUtils.capitalize(stmtName) + "LoopTypes")
                .desc("List of loop types in which " + stmtName + " statements will be checked")
                .defaultValue(DEFAULTS.stream()
                        .map(v -> StringUtil.CaseConvention.SCREAMING_SNAKE_CASE.convertTo(StringUtil.CaseConvention.CAMEL_CASE, v.name()))
                        .collect(Collectors.toList()))
                .build();
    }

    private static PropertyDescriptor<List<LoopTypes>> propertyFor(String stmtName) {
        return PropertyFactory.conventionalEnumListProperty("check" + StringUtils.capitalize(stmtName) + "LoopTypes", LoopTypes.class)
                .desc("List of loop types in which " + stmtName + " statements will be checked")
                .defaultValue(DEFAULTS)
                .build();
    }

    /**
     * @deprecated Since 7.21.0. Should have been private.
     */
    @Deprecated
    public boolean checksNothing() {
        return checksNothingInternal();
    }

    private boolean checksNothingInternal() {
        return getProperty(CHECK_BREAK_LOOP_TYPES_PROPERTY).isEmpty()
                && getProperty(CHECK_CONTINUE_LOOP_TYPES_PROPERTY).isEmpty()
                && getProperty(CHECK_RETURN_LOOP_TYPES_PROPERTY).isEmpty()
                && getProperty(CHECK_THROW_LOOP_TYPES_PROPERTY).isEmpty();
    }
}
