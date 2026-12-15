package io.github.alexpitcher.borderlink.core.pack;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FleetPackActivationTest {

    @Test
    void upgradeAddsOwnGbrPackAndMarksIncompatibleFormatThirdPartyPacksOnce() {
        var disk = Map.of(
                "borderlink-gbr-0.1.0.zip", 15,
                "mtr4_great_british_railways_387_pack_hotfix.zip", 6,
                "IET Pack v1.0.zip", 22,
                "user-custom-pack.zip", 9
        );
        var initial = List.of("vanilla", "mod_resources", "file/user-custom-pack.zip");
        var r = FleetPackActivation.apply(initial, List.of("file/user-custom-pack.zip"), disk, Set.of());

        assertTrue(r.changed());
        assertTrue(r.selected().contains("file/borderlink-gbr-0.1.0.zip"));
        assertTrue(r.selected().contains("file/mtr4_great_british_railways_387_pack_hotfix.zip"));
        assertTrue(r.selected().contains("file/IET Pack v1.0.zip"));
        assertEquals(List.of("vanilla", "mod_resources", "file/user-custom-pack.zip"), r.selected().subList(0, 3),
                "unrelated packs and their ordering stay intact");

        // pack_format 6 and 22 must be in incompatibleResourcePacks; pack_format 15 must NOT be
        assertFalse(r.incompatible().contains("file/borderlink-gbr-0.1.0.zip"));
        assertTrue(r.incompatible().contains("file/mtr4_great_british_railways_387_pack_hotfix.zip"));
        assertTrue(r.incompatible().contains("file/IET Pack v1.0.zip"));

        // Idempotent on second launch
        var second = FleetPackActivation.apply(r.selected(), r.incompatible(), disk, r.offered());
        assertFalse(second.changed());
    }

    @Test
    void playerOptOutIsRespectedWhileVersionUpgradesReplaceInPlace() {
        var offered = Set.of("borderlink-gbr", "mtr4_great_british_railways_387_pack_hotfix.zip");
        // Player turned off the 387 pack and upgraded borderlink-gbr from 0.1.0 to 0.2.0
        var selected = List.of("vanilla", "mod_resources", "file/borderlink-gbr-0.1.0.zip");
        var disk = Map.of(
                "borderlink-gbr-0.2.0.zip", 15,
                "mtr4_great_british_railways_387_pack_hotfix.zip", 6
        );
        var r = FleetPackActivation.apply(selected, List.of(), disk, offered);

        assertTrue(r.changed());
        assertEquals(List.of("vanilla", "mod_resources", "file/borderlink-gbr-0.2.0.zip"), r.selected());
        assertFalse(r.selected().contains("file/mtr4_great_british_railways_387_pack_hotfix.zip"),
                "a pack the player disabled stays disabled");
    }

    @Test
    void repairsSelectedPackFormatSixMissingFromIncompatibleList() {
        var selected = List.of("vanilla", "mod_resources", "file/mtr4_great_british_railways_387_pack_hotfix.zip");
        var offered = Set.of("mtr4_great_british_railways_387_pack_hotfix.zip");
        var disk = Map.of("mtr4_great_british_railways_387_pack_hotfix.zip", 6);

        var r = FleetPackActivation.apply(selected, List.of(), disk, offered);
        assertTrue(r.changed());
        assertEquals(List.of("file/mtr4_great_british_railways_387_pack_hotfix.zip"), r.incompatible(),
                "without incompatibleResourcePacks, Minecraft 1.20.1 drops pack_format 6 at startup");
    }
}
