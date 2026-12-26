/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.design;

import static net.sourceforge.pmd.util.CollectionUtil.setOf;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import net.sourceforge.pmd.lang.ast.NodeStream;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.AccessType;
import net.sourceforge.pmd.lang.java.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.java.ast.ASTConstructorDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTExplicitConstructorInvocation;
import net.sourceforge.pmd.lang.java.ast.ASTExpressionStatement;
import net.sourceforge.pmd.lang.java.ast.ASTFieldDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTInitializer;
import net.sourceforge.pmd.lang.java.ast.ASTLambdaExpression;
import net.sourceforge.pmd.lang.java.ast.ASTReturnStatement;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTVariableId;
import net.sourceforge.pmd.lang.java.ast.JModifier;
import net.sourceforge.pmd.lang.java.ast.JavaNode;
import net.sourceforge.pmd.lang.java.ast.ModifierOwner.Visibility;
import net.sourceforge.pmd.lang.java.ast.internal.JavaAstUtils;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass.AssignmentEntry;
import net.sourceforge.pmd.lang.java.rule.internal.DataflowPass.DataflowResult;
import net.sourceforge.pmd.reporting.RuleContext;
import net.sourceforge.pmd.util.CollectionUtil;

public class ImmutableFieldRule extends AbstractJavaRulechainRule {

    private static final Set<String> INVALIDATING_CLASS_ANNOT =
        setOf(
            "lombok.Builder",
            "lombok.Data",
            "lombok.Setter",
            "lombok.Value"
        );

    private static final Set<String> INVALIDATING_FIELD_ANNOT =
        setOf(
            "lombok.Setter",
            // picocli injects values into option/parameter fields at runtime
            "picocli.CommandLine.Option",
            "picocli.CommandLine.Parameters"
        );
    private static final Function<Object, JavaNode> INTERESTING_ANCESTOR =
        NodeStream.asInstanceOf(ASTLambdaExpression.class,
                                ASTTypeDeclaration.class,
                                ASTConstructorDeclaration.class,
                                ASTInitializer.class);

    public ImmutableFieldRule() {
        super(ASTFieldDeclaration.class);
    }


    @Override
    public Object visit(ASTFieldDeclaration field, Object data) {
        RuleContext ctx = (RuleContext) data;
        ASTTypeDeclaration enclosingType = field.getEnclosingType();
        if (field.getEffectiveVisibility().isAtMost(Visibility.V_PRIVATE)
            && !field.getModifiers().hasAny(JModifier.VOLATILE, JModifier.FINAL)
            && !JavaAstUtils.hasAnyAnnotation(enclosingType, INVALIDATING_CLASS_ANNOT)
            && !JavaAstUtils.hasAnyAnnotation(field, INVALIDATING_FIELD_ANNOT)) {

            DataflowResult dataflow = DataflowPass.getDataflowResult(field.getRoot());
            // a static field is only reported if it is never written to
            boolean isStatic = field.isStatic();

            outer:
            for (ASTVariableId varId : field.getVarIds()) {

                boolean hasWrite = false;
                for (ASTNamedReferenceExpr usage : varId.getLocalUsages()) {
                    if (usage.getAccessType() == AccessType.WRITE) {
                        hasWrite = true;
                        if (isStatic) {
                            continue outer;
                        }

                        JavaNode enclosing = usage.ancestors().map(INTERESTING_ANCESTOR).first();
                        if (!isConstructorOrInstanceInitializer(enclosing)
                            || enclosing.getEnclosingType() != enclosingType) {
                            continue outer; // written-to outside ctor
                        }
                    }
                }

                // we now know that the field is maybe not written to,
                // or maybe just inside constructors.

                boolean isBlank = varId.getInitializer() == null;

                if (!hasWrite && !isBlank) {
                    ctx.addViolation(varId, varId.getName());
                } else if (hasWrite && !isWrittenInDelegatingConstructor(enclosingType, varId)
                        && (defaultValueDoesNotReachEndOfCtor(dataflow, varId)
                        || isAssignedInAllConstructors(enclosingType, varId))) {
                    ctx.addViolation(varId, varId.getName());
                }
            }

        }
        return null;
    }


    /**
     * Whether every constructor assigns the field exactly once, counting
     * constructors that delegate to another constructor with {@code this(...)}.
     * The dataflow pass analyses each constructor independently, so the
     * default value appears to reach the end of a delegating constructor
     * even though the delegate assigns the field. This check is deliberately
     * conservative: a non-delegating constructor must contain a single
     * unconditional top-level assignment and no return statement, and a
     * delegating constructor must not write the field itself.
     */
    private boolean isAssignedInAllConstructors(ASTTypeDeclaration enclosingType, ASTVariableId varId) {
        if (varId.getInitializer() != null) {
            return false;
        }
        List<ASTConstructorDeclaration> ctors =
            enclosingType.getDeclarations(ASTConstructorDeclaration.class).toList();
        if (ctors.size() < 2) {
            return false;
        }

        List<ASTNamedReferenceExpr> writes = new ArrayList<>();
        for (ASTNamedReferenceExpr usage : varId.getLocalUsages()) {
            if (usage.getAccessType() == AccessType.WRITE) {
                JavaNode enclosing = usage.ancestors().map(INTERESTING_ANCESTOR).first();
                if (!(enclosing instanceof ASTConstructorDeclaration)
                        || enclosing.getEnclosingType() != enclosingType) {
                    return false;
                }
                writes.add(usage);
            }
        }

        boolean hasDelegatingCtor = false;
        boolean hasAssigningCtor = false;
        for (ASTConstructorDeclaration ctor : ctors) {
            List<ASTNamedReferenceExpr> ctorWrites = new ArrayList<>();
            for (ASTNamedReferenceExpr write : writes) {
                if (write.ancestors().map(INTERESTING_ANCESTOR).first() == ctor) {
                    ctorWrites.add(write);
                }
            }
            if (isDelegatingConstructor(ctor)) {
                hasDelegatingCtor = true;
                if (!ctorWrites.isEmpty()) {
                    return false;
                }
            } else {
                hasAssigningCtor = true;
                if (ctorWrites.size() != 1
                        || !isUnconditionalAssignment(ctorWrites.get(0), ctor)
                        || ctor.getBody().descendants(ASTReturnStatement.class).first() != null) {
                    return false;
                }
            }
        }
        return hasDelegatingCtor && hasAssigningCtor;
    }

    /**
     * A delegating constructor that also writes the field assigns it a
     * second time along that path (the delegate already assigned it), so
     * the field could not be made final even though each constructor
     * analysed on its own appears to assign it exactly once.
     */
    private boolean isWrittenInDelegatingConstructor(ASTTypeDeclaration enclosingType, ASTVariableId varId) {
        for (ASTNamedReferenceExpr usage : varId.getLocalUsages()) {
            if (usage.getAccessType() == AccessType.WRITE) {
                JavaNode enclosing = usage.ancestors().map(INTERESTING_ANCESTOR).first();
                if (enclosing instanceof ASTConstructorDeclaration
                        && enclosing.getEnclosingType() == enclosingType
                        && isDelegatingConstructor((ASTConstructorDeclaration) enclosing)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isDelegatingConstructor(ASTConstructorDeclaration ctor) {
        return ctor.getBody().size() > 0
            && ctor.getBody().get(0) instanceof ASTExplicitConstructorInvocation
            && ((ASTExplicitConstructorInvocation) ctor.getBody().get(0)).isThis();
    }

    private boolean isUnconditionalAssignment(ASTNamedReferenceExpr write, ASTConstructorDeclaration ctor) {
        JavaNode assignment = write.getParent();
        JavaNode statement = assignment == null ? null : assignment.getParent();
        return assignment instanceof ASTAssignmentExpression
            && !((ASTAssignmentExpression) assignment).isCompound()
            && statement instanceof ASTExpressionStatement
            && statement.getParent() == ctor.getBody();
    }


    private static boolean isConstructorOrInstanceInitializer(JavaNode node) {
        return node instanceof ASTConstructorDeclaration
            || node instanceof ASTInitializer && !((ASTInitializer) node).isStatic();
    }

    private boolean defaultValueDoesNotReachEndOfCtor(DataflowResult dataflow, ASTVariableId varId) {
        AssignmentEntry fieldDef = DataflowPass.getFieldDefinition(varId);
        // first assignments to the field
        Set<AssignmentEntry> killers = dataflow.getKillers(fieldDef);
        // no killer isFieldAssignmentAtEndOfCtor => the field is assigned on all code paths
        // no killer isReassignedOnSomeCodePath => the field is assigned at most once
        // => the field is assigned exactly once.
        return CollectionUtil.none(
            killers,
            killer -> killer.isFieldAssignmentAtEndOfCtor() || isReassignedOnSomeCodePath(dataflow, killer)
        );
    }

    private boolean isReassignedOnSomeCodePath(DataflowResult dataflow, AssignmentEntry anAssignment) {
        // Ie, return whether there exists an assignment that overwrites the given assignment,
        // and simultaneously is not unbound (=happens for sure). Unbound assignments are introduced by the
        // dataflow pass to help analysis, but are overly conservative. They represent the
        // "final value" of a field when a ctor ends, and also the value a field may have
        // been set to when an instance method is called (we don't know whether the method
        // actually sets anything, but we assume it does). The first case can be ignored
        // because we already check for that in the logic of this rule. The second case
        // can be ignored because we already made sure that the field is only written to
        // in ctors, but not in any instance method.
        Set<AssignmentEntry> killers = dataflow.getKillers(anAssignment);
        return CollectionUtil.any(killers, killer -> !killer.isUnbound());
    }
}
