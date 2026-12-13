package io.github.alexpitcher.borderlink;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression for the see-through floor under the Border Management System and Country Administration blocks: they were registered with
 * their own properties and forgot {@code noOcclusion()}, so the game culled the floor's top face around them. Reads the source (no
 * Minecraft bootstrap needed): every block must be built from {@code metal()}, which sets {@code noOcclusion()}.
 */
class BlocksSourceTest {

    @Test
    void everyBlockIsRegisteredWithNonOccludingProperties() throws Exception {
        List<String> lines = Files.readAllLines(Path.of("src/main/java/io/github/alexpitcher/borderlink/Blocks.java"));
        int registered = 0;
        for (String line : lines) {
            if (!line.contains("REGISTER.register(\"")) continue;
            registered++;
            assertTrue(line.contains("(metal())"), "block must use metal() so it is noOcclusion(): " + line.strip());
            assertFalse(line.contains("BlockBehaviour.Properties.of()"), "block builds its own properties: " + line.strip());
        }
        assertTrue(registered >= 5, "expected the five BorderLink blocks, found " + registered);
        String all = String.join("\n", lines);
        int helper = all.indexOf("Properties metal()");
        assertTrue(helper >= 0 && all.indexOf("noOcclusion()", helper) > helper, "metal() must call noOcclusion()");
    }
}
