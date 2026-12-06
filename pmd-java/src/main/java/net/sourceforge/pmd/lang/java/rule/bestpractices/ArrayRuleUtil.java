/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.bestpractices;

import java.lang.reflect.Modifier;

import org.checkerframework.checker.nullness.qual.Nullable;

import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.symbols.JClassSymbol;
import net.sourceforge.pmd.lang.java.symbols.JExecutableSymbol;
import net.sourceforge.pmd.lang.java.symbols.JMethodSymbol;
import net.sourceforge.pmd.lang.java.types.OverloadSelectionResult;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;

/** Call classification shared by the two array rules. */
final class ArrayRuleUtil {
    private ArrayRuleUtil() {
    }

    static @Nullable ASTExpression shallowCopySource(ASTMethodCall call) {
        String name = call.getMethodName();
        if ("clone".equals(name)) {
            ASTExpression qualifier = call.getQualifier();
            if (qualifier != null && qualifier.getTypeMirror().isArray()
                && call.getArguments().isEmpty() && call.getTypeMirror().isArray()) {
                return qualifier;
            }
        } else if (("copyOf".equals(name) || "copyOfRange".equals(name))
            && TypeTestUtil.isDeclaredInClass(java.util.Arrays.class, call.getMethodType())) {
            return call.getArguments().toStream().get(0);
        }
        return null;
    }

    static @Nullable ASTMethodDeclaration getSummarizableHelper(ASTMethodCall call, JClassSymbol rootClass) {
        OverloadSelectionResult overload = call.getOverloadSelectionInfo();
        if (overload.isFailed()) {
            return null;
        }

        JExecutableSymbol executable = overload.getMethodType().getSymbol();
        if (!(executable instanceof JMethodSymbol)
            || !rootClass.equals(executable.getEnclosingClass())) {
            return null;
        }

        int modifiers = executable.getModifiers();
        boolean exactDispatch = executable.isStatic()
            || Modifier.isPrivate(modifiers)
            || Modifier.isFinal(modifiers)
            || rootClass.isFinal();
        if (!exactDispatch) {
            return null;
        }

        ASTMethodDeclaration declaration = ((JMethodSymbol) executable).tryGetNode();
        return declaration != null && declaration.getBody() != null ? declaration : null;
    }
}
