/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.errorprone;

import static net.sourceforge.pmd.properties.PropertyFactory.stringListProperty;

import java.util.List;

import net.sourceforge.pmd.lang.ast.NodeStream;
import net.sourceforge.pmd.lang.java.ast.ASTCatchClause;
import net.sourceforge.pmd.lang.java.ast.ASTClassType;
import net.sourceforge.pmd.lang.java.ast.ASTLocalVariableDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTResource;
import net.sourceforge.pmd.lang.java.ast.ASTTryStatement;
import net.sourceforge.pmd.lang.java.ast.InvocationNode;
import net.sourceforge.pmd.lang.java.ast.JavaNode;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.types.JMethodSig;
import net.sourceforge.pmd.lang.java.types.JTypeMirror;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;
import net.sourceforge.pmd.lang.java.types.internal.infer.OverloadSet;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.reporting.RuleContext;

public class AvoidCatchingGenericExceptionRule extends AbstractJavaRulechainRule {

    private static final PropertyDescriptor<List<String>> TYPES_THAT_SHOULD_NOT_BE_CAUGHT =
            stringListProperty("typesThatShouldNotBeCaught")
                    .desc("List of canonical type names that should trigger a violation if used in a catch clause.")
                    .defaultValues("java.lang.NullPointerException", "java.lang.Exception", "java.lang.RuntimeException",
                                   "java.lang.Throwable", "java.lang.Error")
                    .build();

    public AvoidCatchingGenericExceptionRule() {
        super(ASTCatchClause.class);
        definePropertyDescriptor(TYPES_THAT_SHOULD_NOT_BE_CAUGHT);
    }

    @Override
    public Object visit(ASTCatchClause node, Object data) {
        RuleContext ctx = (RuleContext) data;
        ASTTryStatement tryStatement = (ASTTryStatement) node.getParent();
        List<String> forbiddenTypes = getProperty(TYPES_THAT_SHOULD_NOT_BE_CAUGHT);
        for (ASTClassType exceptionType : node.getParameter().getAllExceptionTypes()) {
            if (forbiddenTypes.stream().anyMatch(type -> TypeTestUtil.isExactlyA(type, exceptionType))
                && !(TypeTestUtil.isExactlyA(Exception.class, exceptionType) && hasInvocationThrowingException(tryStatement))) {
                ctx.addViolation(exceptionType, exceptionType.getSimpleName());
            }
        }
        return null;
    }

    private static boolean hasInvocationThrowingException(ASTTryStatement tryStatement) {
        NodeStream<JavaNode> scope = NodeStream.of(tryStatement.getResources(), tryStatement.getBody());
        // Find boundaries exclude calls in nested classes and lambda bodies.
        return scope.descendants(InvocationNode.class)
                    .any(invocation -> !invocation.getOverloadSelectionInfo().isFailed()
                        && throwsExceptionTo(invocation, invocation.getMethodType(), tryStatement))
            // Resources are closed implicitly.
            || scope.descendants(ASTResource.class)
                    .any(resource -> getCloseMethods(resource).stream()
                                         .anyMatch(close -> throwsExceptionTo(resource, close, tryStatement)));
    }

    private static List<JMethodSig> getCloseMethods(ASTResource resource) {
        ASTLocalVariableDeclaration declaration = resource.asLocalVariableDeclaration();
        JTypeMirror type = declaration == null ? resource.getInitializer().getTypeMirror()
                                               : declaration.getVarIds().firstOrThrow().getTypeMirror();
        return type.streamMethods(method -> method.nameEquals("close") && method.getArity() == 0)
                   .collect(OverloadSet.collectMostSpecific(type)); // remove overridden methods
    }

    private static boolean throwsExceptionTo(JavaNode source, JMethodSig method, ASTTryStatement tryStatement) {
        return method.getThrownExceptions().stream()
                     .anyMatch(type -> TypeTestUtil.isExactlyA(Exception.class, type.getErasure())
                         && reachesTryStatement(source, type, tryStatement));
    }

    private static boolean reachesTryStatement(JavaNode source, JTypeMirror thrownType, ASTTryStatement tryStatement) {
        for (JavaNode node = source; node.getParent() != tryStatement; node = node.getParent()) {
            if (node.getParent() instanceof ASTTryStatement) {
                ASTTryStatement innerTry = (ASTTryStatement) node.getParent();
                // A catch clause only handles exceptions from the resources and body of its own try.
                if ((node == innerTry.getBody() || node == innerTry.getResources())
                    && innerTry.getCatchClauses().flatMap(clause -> clause.getParameter().getAllExceptionTypes())
                               .any(type -> thrownType.isSubtypeOf(type.getTypeMirror()))) {
                    return false;
                }
            }
        }
        return true;
    }
}
