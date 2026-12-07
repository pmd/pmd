/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.kotlin.ast.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.checkerframework.checker.nullness.qual.Nullable;

import net.sourceforge.pmd.lang.ast.Node;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinNode;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtAssignableExpression;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtAssignment;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtClassDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtConstructorInvocation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtDirectlyAssignableExpression;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtFunctionBody;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtFunctionDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtFunctionValueParameter;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtFunctionValueParameters;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtLambdaLiteral;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtLambdaParameter;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtLambdaParameters;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtModifiers;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtParameter;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtPrimaryExpression;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtPropertyDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtSimpleIdentifier;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtStatement;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtUnescapedAnnotation;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtUserType;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinParser.KtVariableDeclaration;
import net.sourceforge.pmd.lang.kotlin.ast.KotlinTerminalNode;

/**
 * Static utility methods for navigating the PMD 7 ANTLR-based Kotlin AST.
 *
 * <p>Adapted from the jPinpoint project (com.jpinpoint.perf.lang.kotlin.util.KotlinAstUtil).</p>
 */
public final class KotlinAstUtil {

    private KotlinAstUtil() { /* utility class */ }

    /**
     * Returns the text of the first terminal-node child of a {@link KtSimpleIdentifier},
     * or {@code null} if the node itself is {@code null} or has no terminal children.
     */
    public static String textOf(KtSimpleIdentifier simpleId) {
        if (simpleId == null) {
            return null;
        }
        KotlinTerminalNode token = simpleId.firstChild(KotlinTerminalNode.class);
        return token != null ? token.getText() : null;
    }

    /**
     * Returns the text of the SimpleIdentifier child of a {@link KtPrimaryExpression},
     * or {@code null} if none is present.
     */
    public static String textOf(KtPrimaryExpression pe) {
        if (pe == null) {
            return null;
        }
        return textOf(pe.simpleIdentifier());
    }

    /**
     * Returns {@code true} if the nearest enclosing ancestor of type {@code T}
     * for {@code node} is exactly {@code ancestor}. Used to scope descendant searches
     * to a single enclosing node without crossing into nested scopes of the same type.
     */
    public static <T extends KotlinNode> boolean isWithin(KotlinNode node, Class<T> type, T ancestor) {
        return node.ancestors(type).first() == ancestor;
    }

    /**
     * Extracts the simple variable name from the left-hand side of an assignment.
     * Handles both plain assignment ({@code x = ...}) and compound assignment ({@code x += ...}).
     * Returns {@code null} if the LHS is not a simple identifier (e.g. property access, index).
     */
    public static String getLhsVarName(KtAssignment assignment) {
        KtDirectlyAssignableExpression dae = assignment.directlyAssignableExpression();
        if (dae != null) {
            String name = textOf(dae.simpleIdentifier());
            if (name != null) {
                return name;
            }
        }
        KtAssignableExpression ae = assignment.assignableExpression();
        if (ae != null) {
            KotlinTerminalNode token = ae.descendants(KotlinTerminalNode.class).first();
            if (token != null) {
                return token.getText();
            }
        }
        return null;
    }

    /**
     * Returns the names of all parameters in the function declaration (regardless of type).
     */
    public static Set<String> collectParamNames(KtFunctionDeclaration funcDecl) {
        Set<String> result = new HashSet<>();
        if (funcDecl == null) {
            return result;
        }
        KtFunctionValueParameters params = funcDecl.functionValueParameters();
        if (params == null) {
            return result;
        }
        for (KtFunctionValueParameter param : params.functionValueParameter()) {
            KtParameter p = param.parameter();
            if (p != null) {
                String name = textOf(p.simpleIdentifier());
                if (name != null) {
                    result.add(name);
                }
            }
        }
        return result;
    }

    /**
     * Returns the explicit parameter names of a lambda literal.
     * Returns an empty set for lambdas that use the implicit {@code it} parameter.
     */
    public static Set<String> collectLambdaParamNames(KtLambdaLiteral lambda) {
        Set<String> result = new HashSet<>();
        KtLambdaParameters params = lambda.lambdaParameters();
        if (params == null) {
            return result;
        }
        for (KtLambdaParameter param : params.lambdaParameter()) {
            KtVariableDeclaration varDecl = param.variableDeclaration();
            if (varDecl != null) {
                String name = textOf(varDecl.simpleIdentifier());
                if (name != null) {
                    result.add(name);
                }
            }
        }
        return result;
    }

    /**
     * Returns the names of all local variables ({@code PropertyDeclaration}s) declared anywhere
     * within {@code functionBody}, including inside nested lambdas.
     */
    public static Set<String> collectLocalVarNames(KtFunctionBody functionBody) {
        Set<String> result = new HashSet<>();
        if (functionBody == null) {
            return result;
        }
        for (KtPropertyDeclaration propDecl
                : functionBody.descendants(KtPropertyDeclaration.class).toList()) {
            KtVariableDeclaration varDecl = propDecl.variableDeclaration();
            if (varDecl != null) {
                String name = textOf(varDecl.simpleIdentifier());
                if (name != null) {
                    result.add(name);
                }
            }
        }
        return result;
    }

    /**
     * Returns the names of all mutable ({@code var}) class fields declared in the class body
     * that encloses {@code node}.
     */
    public static Set<String> collectClassVarFieldNames(KotlinNode node) {
        Set<String> result = new HashSet<>();
        KtClassDeclaration classDecl =
                node.ancestors(KtClassDeclaration.class).first();
        if (classDecl == null) {
            return result;
        }
        for (KtPropertyDeclaration propDecl
                : classDecl.descendants(KtPropertyDeclaration.class).toList()) {
            if (propDecl.VAR() != null) {
                KtVariableDeclaration varDecl = propDecl.variableDeclaration();
                if (varDecl != null) {
                    String name = textOf(varDecl.simpleIdentifier());
                    if (name != null) {
                        result.add(name);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Returns the first direct child of {@code node} that is a {@code KtUserType},
     * or {@code null} if none is found. Used to find the base type of a constructor
     * invocation, delegation specifier, or annotation.
     */
    public static @Nullable KtUserType firstUserTypeChild(KotlinNode node) {
        for (int i = 0; i < node.getNumChildren(); i++) {
            if (node.getChild(i) instanceof KtUserType) {
                return (KtUserType) node.getChild(i);
            }
        }
        return null;
    }

    /**
     * Finds the {@code KtUserType} node written for an annotation's type, whether the
     * annotation is a bare type reference ({@code @Foo}) or a constructor invocation
     * ({@code @Foo(bar)}).
     *
     * @throws IllegalStateException if the node has neither shape, which would mean the
     *     AST contradicts the {@code unescapedAnnotation} grammar rule
     *     ({@code constructorInvocation | userType})
     */
    public static KtUserType findUserTypeInAnnotation(KtUnescapedAnnotation annNode) {
        KtUserType userType = annNode.firstChild(KtUserType.class);
        if (userType != null) {
            return userType;
        }
        KtConstructorInvocation ctor = annNode.firstChild(KtConstructorInvocation.class);
        KtUserType ctorUserType = ctor != null ? firstUserTypeChild(ctor) : null;
        if (ctorUserType != null) {
            return ctorUserType;
        }
        throw new IllegalStateException(
                "KtUnescapedAnnotation has neither a KtUserType nor a KtConstructorInvocation "
                        + "containing one; this contradicts the unescapedAnnotation grammar rule "
                        + "(node: " + annNode.getClass().getSimpleName() + ")");
    }

    /**
     * Returns the annotations declared directly on {@code declNode}: its (optional)
     * {@code Modifiers} child's {@code Annotation} children, each unwrapped down to
     * their {@code UnescapedAnnotation} node(s) ({@code SingleAnnotation} has one,
     * {@code MultiAnnotation} has one or more). This shape ({@code declNode ->
     * Modifiers -> Annotation -> SingleAnnotation|MultiAnnotation ->
     * UnescapedAnnotation}) is fixed by the grammar for every kind of declaration
     * that carries modifiers, so no recursive search or body-boundary guard is
     * needed: nested declarations (e.g. a local function in a {@code FunctionBody})
     * have their own {@code Modifiers} child and are never reached from here.
     *
     * <p>For a <em>local</em> declaration (one nested inside a function body), the
     * grammar instead attaches the annotation to the enclosing {@code Statement} as
     * a preceding sibling ({@code statement : (label | annotation)* (declaration |
     * ...)}), so {@link #annotationsOnEnclosingStatement} is also checked.
     */
    public static List<KtUnescapedAnnotation> directAnnotationsOf(KotlinNode declNode) {
        List<KtUnescapedAnnotation> result = new ArrayList<>();
        KtModifiers modifiers = declNode.firstChild(KtModifiers.class);
        if (modifiers != null) {
            collectUnescapedAnnotations(modifiers.children(KtAnnotation.class), result);
        }
        collectUnescapedAnnotations(annotationsOnEnclosingStatement(declNode), result);
        return result;
    }

    private static void collectUnescapedAnnotations(
            Iterable<KtAnnotation> annotations, List<KtUnescapedAnnotation> result) {
        for (KtAnnotation annotation : annotations) {
            for (KtUnescapedAnnotation ann : annotation.descendants(KtUnescapedAnnotation.class)) {
                result.add(ann);
            }
        }
    }

    /**
     * For a local declaration ({@code declNode -> Declaration -> Statement}), returns
     * the {@code Statement}'s {@code Annotation} children (its preceding siblings).
     * Returns an empty list for member/top-level declarations, which aren't wrapped
     * this way.
     */
    private static List<KtAnnotation> annotationsOnEnclosingStatement(KotlinNode declNode) {
        Node parent = declNode.getParent();
        if (!(parent instanceof KtDeclaration) || !(parent.getParent() instanceof KtStatement)) {
            return Collections.emptyList();
        }
        return ((KotlinNode) parent.getParent()).children(KtAnnotation.class).toList();
    }

    /**
     * Returns the annotation type name as written in source (e.g. {@code "Column"}
     * or {@code "javax.persistence.Column"}) from the {@code KtUserType} inside the
     * given {@code UnescapedAnnotation} node.
     *
     * @throws IllegalStateException if {@code annNode} has neither a direct
     *     {@code KtUserType} nor a {@code KtConstructorInvocation} containing one —
     *     see {@link KotlinAstUtil#findUserTypeInAnnotation(KtUnescapedAnnotation)}.
     */
    public static String getAnnotationSourceText(KtUnescapedAnnotation annNode) {
        KtUserType userType = KotlinAstUtil.findUserTypeInAnnotation(annNode);
        return userType.getTextDocument()
                .sliceOriginalText(userType.getTextRegion())
                .toString();
    }

    /** Returns the last dot-separated segment, e.g. {@code "Column"} from {@code "javax.persistence.Column"}. */
    public static String simpleNameOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot + 1) : name;
    }
}
