package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Country configuration must show up on the equipment itself: a French gate and kiosk read French first, English second,
 * with the French flag and colour; changing the country's configuration changes the equipment that stands in it, and a
 * kiosk issues the passport of the country it stands in. Countries are created through the same service the dashboard uses.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class EquipmentInheritanceGameTests {

    private static final int T = 900;
    private static final String BOR = "borderlink_example:borealis";

    /** Create the country, or bring an existing one (the local world persists between runs) to exactly this configuration. */
    static String ensureCountry(BorderLinkData data, String name, String code, List<String> languages, int colour, Flag flag) {
        String existing = data.definitions().countries().values().stream().filter(c -> c.displayName().equals(name)).map(Country::id).findFirst().orElse("");
        Country draft = new Country(existing.isEmpty() ? "x:new" : existing, name, name + "n", code, 30, true, EntryPolicy.open(), colour, languages, flag);
        var r = TerritoryService.saveCountry(data, TerritoryGameTests.ADMIN, existing, draft, 3L);
        if (!r.ok()) throw new AssertionError("could not set up " + name + ": " + r.failure() + " " + r.detail());
        return data.definitions().countries().values().stream().filter(c -> c.displayName().equals(name)).map(Country::id).findFirst().orElseThrow();
    }

    @GameTest(template = "empty", timeoutTicks = T + 200)
    public static void gateAndKioskInheritTheirCountrysLanguagesFlagAndColour(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, net.minecraft.core.Direction.EAST, 1, null);
        var tricolour = new Flag(Flag.Pattern.VERTICAL, List.of(0x0055A4, 0xFFFFFF, 0xEF4135));
        String home = ensureCountry(lane.data, "Frankreich Probe", "FRP", List.of("fr", "en"), 0x0055A4, tricolour);
        BlockPos kioskRel = new BlockPos(2, LaneRig.Y, 2);
        var player = lane.player();
        var seq = h.startSequence()
                .thenExecute(() -> {
                    var r = TerritoryService.applyEdits(lane.data, TerritoryGameTests.ADMIN, lane.data.territory().map().revision(),
                            List.of(new Edit.Add(home, TerritoryGameTests.dim(h), TerritoryGameTests.zone(h, lane, -5, 5))), 4L);
                    if (!r.ok()) h.fail("territory rejected: " + r.failure() + " " + r.rejection());
                    h.setBlock(kioskRel, Blocks.PASSPORT_KIOSK.get());
                })
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("gate not registered"); })
                .thenExecute(() -> {
                    var r = TerritoryService.configureGate(lane.data, TerritoryGameTests.ADMIN, lane.reader().equipmentId(), Direction.ARRIVAL, BOR, "", LaneMode.ALL, 5L);
                    if (!r.ok()) h.fail("configure rejected " + r.failure() + " " + r.detail());
                })
                .thenWaitUntil(() -> {
                    var look = lane.reader().displayLook();
                    if (look == null) h.fail("the gate has no look yet");
                    if (!look.terminalLanguages().equals(List.of("fr_fr", "en_us"))) h.fail("gate languages " + look.terminalLanguages());
                    if (!look.flag().equals(tricolour) || look.colour() != 0x0055A4 || !look.name().equals("Frankreich Probe")) h.fail("gate look " + look);
                })
                .thenWaitUntil(() -> {
                    var k = (BlockEntityPassportKiosk) h.getBlockEntity(kioskRel);
                    var look = k.displayLook();
                    if (look == null) h.fail("the kiosk has no look yet");
                    if (!look.terminalLanguages().equals(List.of("fr_fr", "en_us")) || !look.flag().equals(tricolour)) h.fail("kiosk look " + look);
                })
                .thenExecute(() -> {   // identical equipment in another country looks different: the kiosk issues THIS country's passport
                    var k = (BlockEntityPassportKiosk) h.getBlockEntity(kioskRel);
                    if (!k.effectiveCountryId(h.getLevel()).equals(home)) h.fail("kiosk country " + k.effectiveCountryId(h.getLevel()));
                    LaneRig.kioskOp(h, player, kioskRel, home, "k_apply", new net.minecraft.nbt.CompoundTag());
                    if (lane.data.passports().activeFor(player.getUUID(), home).isEmpty()) h.fail("the kiosk must issue the passport of the country it stands in");
                })
                // the country changes its configuration: German first, English second, a different flag. Equipment follows, nobody touches it.
                .thenExecute(() -> {
                    String again = ensureCountry(lane.data, "Frankreich Probe", "FRP", List.of("de", "en"), 0xDD0000, Flag.solid(0xDD0000));
                    if (!again.equals(home)) h.fail("editing must keep the country's identity");
                })
                .thenWaitUntil(() -> {
                    var look = lane.reader().displayLook();
                    if (look == null || !look.terminalLanguages().equals(List.of("de_de", "en_us")) || look.colour() != 0xDD0000) h.fail("gate did not follow the edit: " + look);
                })
                .thenWaitUntil(() -> {
                    var look = ((BlockEntityPassportKiosk) h.getBlockEntity(kioskRel)).displayLook();
                    if (look == null || !look.terminalLanguages().equals(List.of("de_de", "en_us")) || look.colour() != 0xDD0000) h.fail("kiosk did not follow the edit: " + look);
                });
        seq.thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aKioskOutsideEveryCountryShowsNoCountry(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, net.minecraft.core.Direction.EAST, 1, null);
        BlockPos kioskRel = new BlockPos(2, LaneRig.Y, 2);
        h.setBlock(kioskRel, Blocks.PASSPORT_KIOSK.get());
        h.startSequence().thenIdle(25).thenExecute(() -> {
            if (((BlockEntityPassportKiosk) h.getBlockEntity(kioskRel)).displayLook() != null) h.fail("an unassigned kiosk must not present a country");
            if (lane.reader().displayLook() != null) h.fail("an unbound gate must not present a country");
        }).thenSucceed();
    }
}
