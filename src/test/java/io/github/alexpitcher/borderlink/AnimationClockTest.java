package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.client.AnimationClock;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** #59: cosmetic animation must not follow the world clock, which the server rewinds on the client whenever it lags. */
class AnimationClockTest {

    @Test
    void advancesOnePerTickAndStandsStillWhilePaused() {
        float start = AnimationClock.now(0F);
        AnimationClock.tick(false);
        AnimationClock.tick(false);
        assertEquals(start + 2F, AnimationClock.now(0F));
        AnimationClock.tick(true);
        assertEquals(start + 2.5F, AnimationClock.now(0.5F));
    }

    @Test
    void doorAndFlagRenderersDoNotAnimateFromWorldTime() throws IOException {
        for (String name : new String[]{"RenderGateDoor", "RenderDecorFlag"}) {
            String source = Files.readString(Path.of("src/main/java/io/github/alexpitcher/borderlink/render/" + name + ".java"));
            assertFalse(source.contains("getGameTime"), name + " reads the world clock");
            assertTrue(source.contains("AnimationClock.now"), name + " does not use the client animation clock");
        }
    }
}
