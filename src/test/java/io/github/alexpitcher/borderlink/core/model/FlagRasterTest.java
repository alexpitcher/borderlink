package io.github.alexpitcher.borderlink.core.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import io.github.alexpitcher.borderlink.data.PresetJson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The decorative flag cloth is drawn from the same Flag data as the screens, for every bundled country and for custom ones. */
class FlagRasterTest {

    private static final int W = 96, H = 64;

    private static List<CountryPreset> presets() throws IOException {
        Map<String, com.google.gson.JsonElement> files = new LinkedHashMap<>();
        try (Stream<Path> s = Files.list(Path.of("src/main/resources/data/borderlink/borderlink/presets"))) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                files.put("borderlink:" + p.getFileName().toString().replace(".json", ""), JsonParser.parseString(Files.readString(p)));
            }
        }
        return PresetJson.parse(files, "datapack").presets();
    }

    private static int at(int[] px, int x, int y) { return px[y * W + x]; }

    @Test
    void everyBundledFlagShowsEveryColourItDeclares() throws IOException {
        List<CountryPreset> all = presets();
        assertEquals(9, all.size(), "FR, GB, DE, AT, BE, IE, LU, RU, SUN");
        for (CountryPreset p : all) {
            Flag f = p.country().flag();
            int[] px = FlagRaster.raster(f, W, H);
            assertEquals(W * H, px.length);
            Set<Integer> seen = new HashSet<>();
            for (int v : px) seen.add(v);
            for (int c : f.colours()) assertTrue(seen.contains(c), p.id() + " shows colour " + Integer.toHexString(c));
            assertTrue(seen.size() <= f.colours().size(), p.id() + " draws nothing but its own colours");
        }
    }

    @Test
    void bandsRunInOrderFromTheHoist() {
        Flag fr = new Flag(Flag.Pattern.VERTICAL, List.of(0x0055A4, 0xFFFFFF, 0xEF4135));
        int[] px = FlagRaster.raster(fr, W, H);
        assertEquals(0x0055A4, at(px, 2, 30));
        assertEquals(0xFFFFFF, at(px, W / 2, 30));
        assertEquals(0xEF4135, at(px, W - 3, 30));
        Flag de = new Flag(Flag.Pattern.HORIZONTAL, List.of(0x000000, 0xDD0000, 0xFFCE00));
        px = FlagRaster.raster(de, W, H);
        assertEquals(0x000000, at(px, 40, 2));
        assertEquals(0xDD0000, at(px, 40, H / 2));
        assertEquals(0xFFCE00, at(px, 40, H - 3));
    }

    @Test
    void crossAndUnionFlagsHaveTheirStructure() {
        Flag cross = new Flag(Flag.Pattern.CROSS, List.of(0x112233, 0xAABBCC));
        int[] px = FlagRaster.raster(cross, W, H);
        assertEquals(0x112233, at(px, 2, 2), "field in the corner");
        assertEquals(0xAABBCC, at(px, 2, H / 2), "horizontal arm reaches the hoist edge");
        assertEquals(0xAABBCC, at(px, W * 3 / 8, 2), "vertical arm reaches the top at 3/8 of the width");
        Flag union = new Flag(Flag.Pattern.UNION, List.of(0x012169, 0xFFFFFF, 0xC8102E));
        px = FlagRaster.raster(union, W, H);
        assertEquals(0xC8102E, at(px, W / 2, H / 2), "the centre is the narrow cross colour");
        assertEquals(0xC8102E, at(px, W / 2, 1), "the narrow vertical arm reaches the top edge");
        assertEquals(0x012169, at(px, W / 4, 2), "blue field between the arms");
    }

    @Test
    void aCustomCountryFlagWorksTheSameWay() {
        Flag custom = new Flag(Flag.Pattern.HORIZONTAL, List.of(0x123456));
        int[] px = FlagRaster.raster(custom, 8, 5);
        for (int v : px) assertEquals(0x123456, v);
    }

    @Test
    void cantonDrawsTheEmblemInTheUpperHoistOnly() {
        Flag f = new Flag(Flag.Pattern.CANTON, java.util.List.of(0xCC0000, 0xFFD700));
        int[] px = FlagRaster.raster(f, 96, 48);
        int gold = 0, goldOutsideCanton = 0;
        for (int y = 0; y < 48; y++) for (int x = 0; x < 96; x++) if (px[y * 96 + x] == 0xFFD700) {
            gold++;
            if (x > 96 * 0.3 || y > 48 * 0.5) goldOutsideCanton++;
        }
        org.junit.jupiter.api.Assertions.assertTrue(gold > 40, "emblem visible: " + gold);
        assertEquals(0, goldOutsideCanton);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> new Flag(Flag.Pattern.CANTON, java.util.List.of(0xCC0000)));
    }
}
