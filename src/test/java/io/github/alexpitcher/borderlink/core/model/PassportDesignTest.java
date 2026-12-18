package io.github.alexpitcher.borderlink.core.model;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.core.dashboard.CountryForm;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.registry.CrossingLog;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import io.github.alexpitcher.borderlink.data.PresetJson;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.item.PassportLook;
import io.github.alexpitcher.borderlink.net.DashboardCodec;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.persist.DataNbt;
import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class PassportDesignTest {

    @Test
    void allNineBundledPresetsParseCleanlyWithDistinctMapAndCoverColours() throws Exception {
        Map<String, JsonElement> files = new LinkedHashMap<>();
        Path dir = Path.of("src/main/resources/data/borderlink/borderlink/presets");
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.json")) {
            for (Path p : ds) {
                String name = p.getFileName().toString().replace(".json", "");
                files.put("borderlink:" + name, JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)));
            }
        }
        PresetJson.Parsed parsed = PresetJson.parse(files, "builtin");
        assertTrue(parsed.errors().isEmpty(), "errors: " + parsed.errors());
        assertTrue(parsed.warnings().isEmpty(), "warnings: " + parsed.warnings());
        assertEquals(9, parsed.presets().size());

        PresetCatalog.Builder b = new PresetCatalog.Builder();
        PresetJson.into(b, parsed);
        PresetCatalog cat = b.build();

        Country sun = cat.get("borderlink:soviet_union").orElseThrow().country();
        assertEquals(0xCC0000, sun.colour(), "USSR map zone colour preserved");
        assertEquals(0xA81418, sun.effectivePassportCover(), "USSR crimson cloth cover");
        assertEquals(PassportDesign.Emblem.SOVIET, sun.passportDesign().emblem());
        assertEquals("СССР", sun.passportDesign().titleLine());
        assertFalse(sun.passportDesign().biometricSymbol());

        Country rus = cat.get("borderlink:russia").orElseThrow().country();
        assertEquals(0x0039A6, rus.colour(), "Russia map zone colour preserved");
        assertEquals(0x6E1620, rus.effectivePassportCover(), "Russia burgundy cover");
        assertEquals("РОССИЯ", rus.passportDesign().headerLine());
        assertTrue(rus.passportDesign().biometricSymbol());

        Country gbr = cat.get("borderlink:united_kingdom").orElseThrow().country();
        assertEquals(0xC8102E, gbr.colour(), "UK map zone colour preserved");
        assertEquals(0x101E38, gbr.effectivePassportCover(), "UK post-2020 navy cover");

        Country bel = cat.get("borderlink:belgium").orElseThrow().country();
        assertEquals(0xFAE042, bel.colour(), "Belgium map zone yellow preserved");
        assertEquals(0x661826, bel.effectivePassportCover(), "Belgium burgundy passport cover");

        Country irl = cat.get("borderlink:ireland").orElseThrow().country();
        assertEquals(PassportDesign.Emblem.HARP, irl.passportDesign().emblem());
    }

    @Test
    void passportDesignSurvivesNbtPersistenceNetworkCodecFormEditingAndLegacyItemCompatibility() {
        var pd = new PassportDesign(0x681828, "UNION EUROPÉENNE", "RÉPUBLIQUE FRANÇAISE", "PASSEPORT",
                PassportDesign.Emblem.CREST, true);
        var fra = new Country("borderlink:france", "France", "French", "FRA", 30, true, EntryPolicy.open(),
                0x2B5FB4, java.util.List.of("fr", "en"),
                new Flag(Flag.Pattern.VERTICAL, java.util.List.of(0x0055A4, 0xFFFFFF, 0xEF4135)), pd);

        // 1. World DataNbt round-trip
        Definitions defs = new Definitions(Map.of(fra.id(), fra), Map.of());
        CompoundTag saved = DataNbt.write(new PassportRegistry(), new CrossingLog(), defs);
        DataNbt.Loaded loaded = DataNbt.read(saved);
        assertEquals(fra, loaded.definitions().country("borderlink:france").orElseThrow());

        // 2. DashboardCodec network round-trip + CountryForm editing
        CountryForm form = CountryForm.of(fra);
        assertFalse(form.differsFrom(fra));
        form.passportCover = 0x101E38;
        assertTrue(form.differsFrom(fra));
        Country edited = form.check().country();
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        DashboardCodec.writeRequest(buf, new Request.SaveCountry(fra.id(), edited));
        Request.SaveCountry decoded = (Request.SaveCountry) DashboardCodec.readRequest(buf);
        assertEquals(edited, decoded.draft());

        // 3. Cosmetic item tag round-trip & legacy pre-#135 item compatibility
        CompoundTag itemTag = new CompoundTag();
        itemTag.putInt(ItemPassport.KEY_COVER, fra.effectivePassportCover());
        itemTag.putString(ItemPassport.KEY_COUNTRY, fra.displayName());
        itemTag.putString(ItemPassport.KEY_CODE, fra.code());
        itemTag.putString(ItemPassport.KEY_LANG, "fr");
        itemTag.putString(ItemPassport.KEY_HEADER, pd.headerLine());
        itemTag.putString(ItemPassport.KEY_TITLE, pd.titleLine());
        itemTag.putString(ItemPassport.KEY_WORD, pd.documentWord());
        itemTag.putString(ItemPassport.KEY_EMBLEM, pd.emblem().name());
        itemTag.putBoolean(ItemPassport.KEY_BIOMETRIC, true);

        PassportLook look = PassportLook.of(itemTag);
        assertEquals(0x681828, look.cover());
        assertEquals("UNION EUROPÉENNE", look.headerLine());
        assertEquals("RÉPUBLIQUE FRANÇAISE", look.titleLine());
        assertEquals("PASSEPORT", look.documentWord());
        assertEquals(PassportDesign.Emblem.CREST, look.emblem());
        assertTrue(look.biometric());

        // Legacy item without CoverHeader/CoverTitle/CoverEmblem falls back cleanly without error
        CompoundTag legacy = new CompoundTag();
        legacy.putInt(ItemPassport.KEY_COVER, 0x2B5FB4);
        legacy.putString(ItemPassport.KEY_COUNTRY, "France");
        legacy.putString(ItemPassport.KEY_CODE, "FRA");
        PassportLook legacyLook = PassportLook.of(legacy);
        assertEquals(0x2B5FB4, legacyLook.cover());
        assertEquals("", legacyLook.titleLine());
        assertEquals(PassportDesign.Emblem.FLAG, legacyLook.emblem());
        assertFalse(legacyLook.biometric());
    }
}
