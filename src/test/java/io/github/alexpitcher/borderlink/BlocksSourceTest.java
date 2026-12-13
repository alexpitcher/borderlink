package io.github.alexpitcher.borderlink;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression for the see-through floor under the Border Management System and Country Administration blocks: they were registered with
 * their own properties and forgot {@code noOcclusion()}, so the game culled the floor's top face around them. Reads the source (no
 * Minecraft bootstrap needed): every block must be built from {@code metal()}, which sets {@code noOcclusion()}.
 */
class BlocksSourceTest {

    @Test
    void everyBlockIsRegisteredWithNonOccludingProperties() throws Exception {
        String all = Files.readString(Path.of("src/main/java/io/github/alexpitcher/borderlink/Blocks.java"));
        int registered = 0;
        int at = 0;
        while ((at = all.indexOf("REGISTER.register(", at)) >= 0) {
            int end = all.indexOf(";", at);
            String statement = all.substring(at, end);
            registered++;
            // Either the shared helper (noOcclusion included) or its own properties that say noOcclusion() explicitly:
            // a partial-height block without it is treated as an opaque cube and culls the faces next to it.
            assertTrue(statement.contains("metal(") || statement.contains("noOcclusion()"), "block must be noOcclusion(): " + statement.strip());
            at = end;
        }
        assertTrue(registered >= 5, "expected the BorderLink blocks, found " + registered);
        int helper = all.indexOf("Properties metal()");
        assertTrue(helper >= 0 && all.indexOf("noOcclusion()", helper) > helper, "metal() must call noOcclusion()");
    }
}
