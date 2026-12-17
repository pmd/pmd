/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.symbols.internal.asm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import net.sourceforge.pmd.lang.java.symbols.JClassSymbol;
import net.sourceforge.pmd.lang.java.symbols.JFieldSymbol;
import net.sourceforge.pmd.lang.java.types.TypeSystem;

/**
 * Class files of value classes (JEP 401, Java 28 Preview).
 */
class ValueClassStubTest {

    /** ACC_STRICT_INIT, see JEP 401 and JEP 539. Has the same value as {@link Modifier#STRICT}. */
    private static final int ACC_STRICT_INIT = 0x0800;

    @Test
    void strictlyInitializedFieldIsNotStrictfp(@TempDir Path tempDir) throws IOException {
        // like javac 28 --enable-preview compiles "value class Vc { private int x; }":
        // the class has no ACC_IDENTITY (formerly ACC_SUPER), the field has ACC_FINAL | ACC_STRICT_INIT
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V28 | Opcodes.V_PREVIEW, Opcodes.ACC_FINAL, "Vc", null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL | ACC_STRICT_INIT, "x", "I", null, null).visitEnd();
        cw.visitEnd();
        Files.write(tempDir.resolve("Vc.class"), cw.toByteArray());

        try (URLClassLoader loader = new URLClassLoader(new URL[] {tempDir.toUri().toURL()}, null)) {
            TypeSystem ts = TypeSystem.usingClassLoaderClasspath(loader);
            JClassSymbol vc = ts.getClassSymbol("Vc");
            assertNotNull(vc);
            assertFalse(vc.isUnresolved(), "class file of a value class could not be read");
            assertEquals(Modifier.FINAL, vc.getModifiers(), Modifier.toString(vc.getModifiers()));

            JFieldSymbol x = vc.getDeclaredField("x");
            assertNotNull(x);
            assertEquals(Modifier.PRIVATE | Modifier.FINAL, x.getModifiers(), Modifier.toString(x.getModifiers()));
        }
    }
}
