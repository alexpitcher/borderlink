package io.github.alexpitcher.borderlink.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Who may build a checkpoint where: every column of the footprint has to be somewhere the builder could administer. */
class PrefabAuthorizeTest {

    private static final String OW = "minecraft:overworld";
    private static final String FR = "borderlink:france", UK = "borderlink:united_kingdom";
    private static final TerritoryService.Actor OP = new TerritoryService.Actor(UUID.randomUUID(), "Op", true);

    private BorderLinkData data;

    private static Country country(String id, String name, String code) { return new Country(id, name, name + "n", code, 30, true, EntryPolicy.open()); }

    @BeforeEach
    void setUp() {
        data = new BorderLinkData();
        data.setDefinitions(new Definitions(java.util.Map.of(FR, country(FR, "France", "FRA"), UK, country(UK, "United Kingdom", "GBR")), java.util.Map.of()));
        var r = TerritoryService.applyEdits(data, OP, data.territory().map().revision(),
                List.of(new Edit.Add(FR, OW, Rect.ofCorners(0, 0, 99, 99)), new Edit.Add(UK, OW, Rect.ofCorners(100, 0, 199, 99))), 1L);
        assertTrue(r.ok(), String.valueOf(r));
    }

    private static Set<BlockPos> footprint(int... xz) {
        Set<BlockPos> s = new HashSet<>();
        for (int i = 0; i < xz.length; i += 2) s.add(new BlockPos(xz[i], 64, xz[i + 1]));
        return s;
    }

    private static TerritoryService.Actor countryAdmin(String country) { return new TerritoryService.Actor(UUID.randomUUID(), "CA", false, Set.of(country)); }

    @Test
    void aCountryAdminBuildsInsideTheirOwnCountry() {
        assertTrue(PrefabService.authorize(data, countryAdmin(FR), OW, footprint(10, 10, 11, 10, 12, 10)).isEmpty());
    }

    @Test
    void aCountryAdminCannotBuildInAnotherCountry() {
        var denial = PrefabService.authorize(data, countryAdmin(FR), OW, footprint(150, 10));
        assertEquals(UK, denial.orElseThrow().countryId());
    }

    @Test
    void aFootprintStraddlingTwoCountriesNeedsBoth() {
        var straddle = footprint(98, 10, 99, 10, 100, 10, 101, 10);
        assertEquals(UK, PrefabService.authorize(data, countryAdmin(FR), OW, straddle).orElseThrow().countryId());
        assertEquals(FR, PrefabService.authorize(data, countryAdmin(UK), OW, straddle).orElseThrow().countryId());
        assertTrue(PrefabService.authorize(data, OP, OW, straddle).isEmpty());
    }

    @Test
    void groundNoCountryGovernsIsForOperatorsOnly() {
        var open = footprint(500, 500);
        assertEquals("", PrefabService.authorize(data, countryAdmin(FR), OW, open).orElseThrow().countryId());
        assertTrue(PrefabService.authorize(data, OP, OW, open).isEmpty());
    }

    @Test
    void aPlayerWithNoAdministrativeRoleCannotBuildAnywhere() {
        var nobody = new TerritoryService.Actor(UUID.randomUUID(), "Nobody", false);
        assertTrue(PrefabService.authorize(data, nobody, OW, footprint(10, 10)).isPresent());
        assertTrue(PrefabService.authorize(data, nobody, OW, footprint(500, 500)).isPresent());
    }

    @Test
    void anotherDimensionIsUngoverned() {
        assertEquals("", PrefabService.authorize(data, countryAdmin(FR), "minecraft:the_nether", footprint(10, 10)).orElseThrow().countryId());
    }
}
