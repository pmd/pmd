/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.ast;


import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Locale;

import org.checkerframework.checker.nullness.qual.NonNull;

import net.sourceforge.pmd.lang.java.symbols.JClassSymbol;
import net.sourceforge.pmd.lang.java.symbols.JMethodSymbol;

/**
 * A Java modifier. The ordering of constants must respects the ordering recommended by the JLS:
 * <ul>
 * <li><a href="https://docs.oracle.com/javase/specs/jls/se25/html/jls-8.html#jls-8.1.1">Class modifiers</a></li>
 * <li><a href="https://docs.oracle.com/javase/specs/jls/se25/html/jls-8.html#jls-8.3.1">Field modifiers</a></li>
 * <li><a href="https://docs.oracle.com/javase/specs/jls/se25/html/jls-8.html#jls-8.4.3">Method modifiers</a></li>
 * </ul>
 */
// Note: the class is named JModifier and not Modifier to avoid conflict
// with java.lang.reflect.Modifier
public enum JModifier {
    PUBLIC(Modifier.PUBLIC),
    PROTECTED(Modifier.PROTECTED),
    PRIVATE(Modifier.PRIVATE),

    ABSTRACT(Modifier.ABSTRACT),
    DEFAULT(0),
    STATIC(Modifier.STATIC),
    FINAL(Modifier.FINAL),

    /** Modifier {@code "sealed"} (since Java 17). */
    SEALED(0),
    /** Modifier {@code "non-sealed"} (since Java 17). */
    NON_SEALED("non-sealed", 0),
    /**
     * Modifier {@code "value"} (Java 28 Preview).
     *
     * @see <a href="https://openjdk.org/jeps/401">JEP 401: Value Objects (Preview)</a>
     * @since 7.31.0
     */
    VALUE(0),

    TRANSIENT(Modifier.TRANSIENT),
    VOLATILE(Modifier.VOLATILE),

    SYNCHRONIZED(Modifier.SYNCHRONIZED),
    NATIVE(Modifier.NATIVE),

    STRICTFP(Modifier.STRICT);
    /* IMPORTANT: when adding a constant, keep the order aligned with JLS (links in JavaDoc) */

    private final String token;
    private final int reflect;

    JModifier(int reflect) {
        this.token = name().toLowerCase(Locale.ROOT);
        this.reflect = reflect;
    }

    JModifier(String token, int reflect) {
        this.token = token;
        this.reflect = reflect;
    }

    /**
     * Returns the constant of java.lang.reflect.Modifier that this
     * modifier corresponds to. Be aware that the following constants
     * are source-level modifiers only, for which this method returns 0:
     * <ul>
     * <li>{@link #DEFAULT}: this doesn't exist at the class file level.
     * A default method is a non-static non-abstract public method declared
     * in an interface ({@link JMethodSymbol#isDefaultMethod()}.
     * <li>{@link #SEALED}: a sealed class has an attribute {@code PermittedSubclasses}
     * with a non-zero length (in the compiled class file). ({@link JClassSymbol#isSealed()})
     * <li>{@link #NON_SEALED}: this doesn't exist at the class file level at all.
     * But a class must have the non-sealed modifier in source if it
     * is neither sealed, nor final, and appears in the {@code PermittedSubclasses}
     * attribute of some direct supertype.
     * <li>{@link #VALUE}: a value class is a class file without the flag {@code ACC_IDENTITY}.
     * </ul>
     */
    public int getReflectMod() {
        return reflect;
    }


    /**
     * Returns how the modifier is written in source.
     */
    public String getToken() {
        return token;
    }

    @Override
    public String toString() {
        return getToken();
    }


    public static int toReflect(Collection<JModifier> mods) {
        int res = 0;
        for (JModifier mod : mods) {
            res |= mod.getReflectMod();
        }
        return res;
    }

    /**
     * Gets a modifier from its name.
     *
     * @throws IllegalArgumentException if the name is incorrect
     */
    public static @NonNull JModifier fromToken(@NonNull String token) {
        return valueOf(token.toLowerCase(Locale.ROOT));
    }

}
