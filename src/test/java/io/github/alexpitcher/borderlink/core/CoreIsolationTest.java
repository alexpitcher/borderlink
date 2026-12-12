package io.github.alexpitcher.borderlink.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Architecture guard: the {@code core} packages must stay free of Minecraft/Forge/Mojang types so policy and gate
 * logic remain testable on a plain JVM (docs/adr/0002). Checks sources, so it also catches fully qualified uses.
 */
class CoreIsolationTest {

    private static final List<String> FORBIDDEN = List.of("net.minecraft", "net.minecraftforge", "com.mojang", "org.apache.logging");

    @Test
    void coreHasNoGameDependencies() throws IOException {
        Path core = Paths.get("src/main/java/io/github/alexpitcher/borderlink/core");
        assertTrue(Files.isDirectory(core), "run tests from the project root; missing " + core.toAbsolutePath());
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(core)) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                String src = stripComments(Files.readString(p));
                for (String bad : FORBIDDEN) {
                    if (src.contains(bad)) violations.add(p + " references " + bad);
                }
            }
        }
        assertTrue(violations.isEmpty(), () -> "core must not depend on the game:\n" + String.join("\n", violations));
    }

    /** Comments may legitimately mention the game; only code is checked. */
    static String stripComments(String src) {
        return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    @Test
    void commentsAreIgnoredButCodeIsNot() {
        assertEquals("int a;\n", stripComments("/** net.minecraft */ int a;\n// com.mojang\n").replaceAll("(?m)^\\s+|\\s+$", "").concat("\n"));
        assertTrue(stripComments("import net.minecraft.core.BlockPos; // fine").contains("net.minecraft"));
    }

    @Test
    void guardActuallyDetectsViolations() {
        // Self-test of the matcher so the guard cannot silently rot into a no-op.
        assertTrue("import net.minecraft.world.level.Level;".contains(FORBIDDEN.get(0)));
        assertFalse("import java.util.UUID;".contains(FORBIDDEN.get(0)));
    }
}
