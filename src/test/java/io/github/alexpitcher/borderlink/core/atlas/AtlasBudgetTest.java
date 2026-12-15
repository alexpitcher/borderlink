package io.github.alexpitcher.borderlink.core.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.alexpitcher.borderlink.core.atlas.AtlasBudget.Plan;
import io.github.alexpitcher.borderlink.core.atlas.AtlasBudget.Sprite;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class AtlasBudgetTest {
    private static final int LIMIT = 1024;
    private static final long CAP = (long) LIMIT * LIMIT;

    private static Sprite s(String id, int w, int h) {
        return new Sprite(id, w, h);
    }

    @Test
    void underBudgetNothingIsTrimmed() {
        List<Sprite> sprites = List.of(s("a:block/x", 512, 512), s("a:block/y", 64, 64));
        Plan p = AtlasBudget.plan(sprites, Set.of(), LIMIT, 0.85, 128, 4);
        assertTrue(p.trimmed().isEmpty());
        assertFalse(p.over(0.85));
    }

    @Test
    void trimsLargestUnreferencedFirstAndStopsOnceUnderBudget() {
        List<Sprite> sprites = List.of(s("a:block/big", 1024, 512), s("a:block/mid", 512, 512), s("a:block/ref", 1024, 512), s("a:block/small", 64, 64));
        Plan p = AtlasBudget.plan(sprites, Set.of("a:block/ref"), LIMIT, 0.85, 128, 4);
        assertEquals(List.of("a:block/big"), p.trimmed().stream().map(Sprite::id).toList());
        assertTrue(p.remaining() <= 0.85 * CAP);
    }

    @Test
    void neverTrimsReferencedOrSmallSpritesAndReportsWhenStillOver() {
        List<Sprite> sprites = List.of(s("a:block/ref1", 1024, 512), s("a:block/ref2", 1024, 512), s("a:block/tiny", 100, 100));
        Plan p = AtlasBudget.plan(sprites, Set.of("a:block/ref1", "a:block/ref2"), LIMIT, 0.5, 128, 4);
        assertTrue(p.trimmed().isEmpty());
        assertTrue(p.over(0.5));
        assertEquals("a:block/ref1", p.largestKept().get(0).id());
    }

    @Test
    void zeroBudgetDisablesTrimming() {
        List<Sprite> sprites = List.of(s("a:block/big", 1024, 1024));
        assertTrue(AtlasBudget.plan(sprites, Set.of(), LIMIT, 0, 128, 4).trimmed().isEmpty());
    }

    @Test
    void sizesAreRoundedUpToTheMipMultiple() {
        assertEquals(16, AtlasBudget.round(1, 4));
        assertEquals(32, AtlasBudget.round(17, 4));
        assertEquals(16, AtlasBudget.round(16, 4));
    }

    @Test
    void filterPatternsAreAnchoredEscapedAndMatchOnlyTheListedSprites() {
        List<Sprite> trimmed = new ArrayList<>(List.of(s("mod:block/stairs/steps.front", 9, 9), s("mod:block/other(1)", 9, 9), s("two:block/z", 9, 9)));
        JsonArray sources = AtlasBudget.filter(trimmed).getAsJsonArray("sources");
        assertEquals(2, sources.size());
        JsonObject pat = sources.get(0).getAsJsonObject().getAsJsonObject("pattern");
        Pattern ns = Pattern.compile(pat.get("namespace").getAsString());
        Pattern path = Pattern.compile(pat.get("path").getAsString());
        assertTrue(ns.matcher("mod").find());
        assertFalse(ns.matcher("mod2").find());
        assertTrue(path.matcher("block/stairs/steps.front").find());
        assertFalse(path.matcher("block/stairs/stepsXfront").find());
        assertTrue(path.matcher("block/other(1)").find());
        assertFalse(path.matcher("block/stairs/steps.front2").find());
    }
}
