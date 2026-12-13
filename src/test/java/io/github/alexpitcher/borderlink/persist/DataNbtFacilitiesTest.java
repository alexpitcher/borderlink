package io.github.alexpitcher.borderlink.persist;

import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.registry.CrossingLog;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import io.github.alexpitcher.borderlink.core.territory.FacilityRegistry;
import io.github.alexpitcher.borderlink.core.territory.TerritoryState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DataNbtFacilitiesTest {

    private static CompoundTag write(TerritoryState ts) {
        return DataNbt.write(new PassportRegistry(), new CrossingLog(), Definitions.EMPTY, ts);
    }

    @Test
    void facilitiesAndLaneNumbersSurviveASaveAndLoad() {
        TerritoryState ts = new TerritoryState();
        var f = ts.facilities().create("borderlink:france", "minecraft:overworld", "Gare du Nord arrivals", false, UUID::randomUUID);
        UUID g1 = UUID.randomUUID(), g2 = UUID.randomUUID();
        ts.facilities().join(g1, f.id());
        ts.facilities().join(g2, f.id());
        ts.facilities().renumber(g2, 7);
        var auto = ts.facilities().create("borderlink:france", "minecraft:overworld", "Checkpoint 1", true, UUID::randomUUID);

        var loaded = DataNbt.read(write(ts));
        assertTrue(loaded.problems().isEmpty(), loaded.problems().toString());
        var back = loaded.territory().facilities();
        assertEquals(f, back.get(f.id()).orElseThrow());
        assertEquals(auto, back.get(auto.id()).orElseThrow());
        assertTrue(back.get(auto.id()).orElseThrow().auto());
        assertEquals(1, back.membershipOf(g1).orElseThrow().number());
        assertEquals(7, back.membershipOf(g2).orElseThrow().number());
        assertEquals(java.util.List.of(g1, g2), back.membersOf(f.id()));
    }

    @Test
    void worldsSavedBeforeFacilitiesStillLoadWithNoFacilities() {
        CompoundTag root = write(new TerritoryState());
        root.putInt("schema", 5);
        root.getCompound("territory").remove("facilities");
        root.getCompound("territory").remove("members");
        var loaded = DataNbt.read(root);
        assertTrue(loaded.problems().isEmpty());
        assertTrue(loaded.territory().facilities().all().isEmpty());
        assertEquals(5, loaded.fromSchema(), "the version it was read from is reported");
    }

    @Test
    void aDamagedFacilityRecordIsSkippedAndReportedNotFatal() {
        TerritoryState ts = new TerritoryState();
        var f = ts.facilities().create("borderlink:france", "minecraft:overworld", "A", false, UUID::randomUUID);
        ts.facilities().join(UUID.randomUUID(), f.id());
        CompoundTag root = write(ts);
        ListTag facilities = root.getCompound("territory").getList("facilities", Tag.TAG_COMPOUND);
        facilities.add(new CompoundTag());                                                  // no id, no name
        ListTag members = root.getCompound("territory").getList("members", Tag.TAG_COMPOUND);
        CompoundTag bad = members.getCompound(0).copy();
        bad.putInt("number", 0);                                                           // out of range
        members.add(bad);
        var loaded = DataNbt.read(root);
        assertEquals(2, loaded.problems().size(), loaded.problems().toString());
        assertEquals(1, loaded.territory().facilities().all().size());
        assertEquals(1, loaded.territory().facilities().allMemberships().size());
    }

    @Test
    void aMemberOfAFacilityThatNoLongerExistsIsDroppedNotKept() {
        TerritoryState ts = new TerritoryState();
        var f = ts.facilities().create("borderlink:france", "minecraft:overworld", "A", false, UUID::randomUUID);
        ts.facilities().join(UUID.randomUUID(), f.id());
        CompoundTag root = write(ts);
        root.getCompound("territory").put("facilities", new ListTag());
        var loaded = DataNbt.read(root);
        assertTrue(loaded.territory().facilities().allMemberships().isEmpty());
    }
}
