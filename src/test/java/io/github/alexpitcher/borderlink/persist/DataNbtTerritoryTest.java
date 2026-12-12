package io.github.alexpitcher.borderlink.persist;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.registry.CrossingLog;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.core.territory.TerritoryState;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

class DataNbtTerritoryTest {

    private static final String OW = "minecraft:overworld";

    private static Definitions defs() {
        Country fr = new Country("borderlink:france", "France", "French", "FRA", 365, true, EntryPolicy.open(),
                0x0055A4, List.of("fr", "en"), new Flag(Flag.Pattern.VERTICAL, List.of(0x0055A4, 0xFFFFFF, 0xEF4135)));
        Country uk = new Country("borderlink:uk", "United Kingdom", "British", "GBR", 365, true, EntryPolicy.open());
        return new Definitions(Map.of(fr.id(), fr, uk.id(), uk), Map.of());
    }

    private static CompoundTag write(Definitions d, TerritoryState ts) {
        return DataNbt.write(new PassportRegistry(), new CrossingLog(), d, ts);
    }

    @Test
    void territoryEquipmentAuditAndCountryLookRoundTrip() {
        TerritoryState ts = new TerritoryState();
        var out = ts.map().applyBatch(List.of(new Edit.Add("borderlink:france", OW, new Rect(0, 0, 99, 99)),
                new Edit.Add("borderlink:uk", OW, new Rect(200, 0, 299, 99))), 0, id -> true);
        assertTrue(out.ok());
        UUID gateId = UUID.randomUUID();
        ts.equipment().restore(new Equipment(gateId, BuiltinEquipmentTypes.GATE, OW, 5, 64, 6,
                new GateSetting(Direction.DEPARTURE, "borderlink:uk", "borderlink:uk", LaneMode.NATIONALS), 1, 6, 9, 6));
        ts.equipment().restore(new Equipment(UUID.randomUUID(), BuiltinEquipmentTypes.KIOSK, OW, 7, 64, 8));
        UUID admin = UUID.randomUUID();
        ts.admins().add("borderlink:france", admin, "Admin");
        ts.audit().restore(new io.github.alexpitcher.borderlink.core.territory.AuditLog.Entry(1_765_000_000_000L, admin, "Admin", "added r1"));

        DataNbt.Loaded l = DataNbt.read(write(defs(), ts));

        assertTrue(l.problems().isEmpty(), l.problems().toString());
        assertEquals(DataNbt.SCHEMA, l.fromSchema());
        assertEquals(2, l.territory().map().regions().size());
        assertEquals(1, l.territory().map().revision());
        assertEquals(out.added().get(0), l.territory().map().region("r1").orElseThrow());
        assertEquals("borderlink:france", l.territory().map().countryAt(OW, 10, 10).orElseThrow());
        Equipment gate = l.territory().equipment().get(gateId).orElseThrow();
        assertEquals(new GateSetting(Direction.DEPARTURE, "borderlink:uk", "borderlink:uk", LaneMode.NATIONALS), gate.setting());
        assertEquals(1, gate.entryX());
        assertEquals(9, gate.exitX());
        assertEquals(6, gate.exitZ());
        assertEquals(2, l.territory().equipment().size());
        assertEquals(admin, l.territory().audit().all().get(0).actor());
        assertTrue(l.territory().admins().isAdmin("borderlink:france", admin), "country administrators survive a restart");
        assertFalse(l.territory().admins().isAdmin("borderlink:uk", admin));
        Country fr = l.definitions().country("borderlink:france").orElseThrow();
        assertEquals(List.of("fr", "en"), fr.languages());
        assertEquals(0x0055A4, fr.colour());
        assertEquals(Flag.Pattern.VERTICAL, fr.flag().pattern());
        assertEquals(3, fr.flag().colours().size());
        assertEquals(List.of("en"), l.definitions().country("borderlink:uk").orElseThrow().languages(), "a default look round-trips as defaults");
    }

    @Test
    void ids_continue_after_reload_so_a_removed_region_id_is_never_reused() {
        TerritoryState ts = new TerritoryState();
        ts.map().applyBatch(List.of(new Edit.Add("a", OW, new Rect(0, 0, 9, 9))), 0, id -> true);
        ts.map().applyBatch(List.of(new Edit.Remove("r1")), 1, id -> true);
        TerritoryState back = DataNbt.read(write(defs(), ts)).territory();
        assertEquals("r2", back.map().applyBatch(List.of(new Edit.Add("a", OW, new Rect(0, 0, 9, 9))), back.map().revision(), id -> true).added().get(0).id());
    }

    @Test
    void aSchemaOneWorldLoadsWithAnEmptyTerritoryAndTheDefaultLook() {
        CompoundTag v1 = write(defs(), new TerritoryState());
        v1.putInt("schema", 1);
        v1.remove("territory");
        ListTag countries = v1.getList("countries", 10);
        for (int i = 0; i < countries.size(); i++) {
            CompoundTag c = countries.getCompound(i);
            c.remove("colour"); c.remove("languages"); c.remove("flag_pattern"); c.remove("flag_colours");
        }
        DataNbt.Loaded l = DataNbt.read(v1);
        assertTrue(l.problems().isEmpty());
        assertEquals(1, l.fromSchema(), "so the caller knows to re-save in the new schema");
        assertTrue(l.territory().map().regions().isEmpty());
        assertEquals(0, l.territory().map().revision());
        assertEquals(2, l.definitions().countries().size());
        assertEquals(List.of("en"), l.definitions().country("borderlink:france").orElseThrow().languages());
        assertEquals(Country.defaultColour("FRA"), l.definitions().country("borderlink:france").orElseThrow().colour());
    }

    @Test
    void aNewerSchemaIsRefusedSoNothingIsDestroyed() {
        CompoundTag v3 = write(defs(), new TerritoryState());
        v3.putInt("schema", DataNbt.SCHEMA + 1);
        assertThrows(DataNbt.UnsupportedSchemaException.class, () -> DataNbt.read(v3));
    }

    @Test
    void aDamagedTerritoryRecordIsSkippedAndReportedNotFatal() {
        TerritoryState ts = new TerritoryState();
        ts.map().applyBatch(List.of(new Edit.Add("borderlink:france", OW, new Rect(0, 0, 99, 99))), 0, id -> true);
        CompoundTag root = write(defs(), ts);
        ListTag regions = root.getCompound("territory").getList("regions", 10);
        CompoundTag bad = regions.getCompound(0).copy();
        bad.putString("id", "r9");
        bad.putInt("min_x", 50);       // min > max: not a rectangle
        bad.putInt("max_x", 10);
        regions.add(bad);
        DataNbt.Loaded l = DataNbt.read(root);
        assertEquals(1, l.territory().map().regions().size());
        assertEquals(1, l.problems().size());
        assertTrue(l.problems().get(0).startsWith("region #1 skipped"));
    }
}
