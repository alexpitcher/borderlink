package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.FacilityPlanner;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A gate placed beside gates that are already set up needs no setting up of its own (#10): it takes their direction and foreign country when
 * they all agree, and waits for an administrator when they do not (or when it was set up by hand itself).
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class DirectionInheritanceGameTests {

    private static final String AUR = "borderlink_example:aurelia";
    private static final String BOR = "borderlink_example:borealis";
    private static final int T = 900;

    private static LaneRig laneInAurelia(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, net.minecraft.core.Direction.EAST, 1, null);
        clearCountriesWithinReach(h, lane);
        BlockPos a = h.absolutePos(new BlockPos(0, LaneRig.Y, 0)), b = h.absolutePos(new BlockPos(10, LaneRig.Y, 10));
        var r = TerritoryService.applyEdits(lane.data, TerritoryGameTests.ADMIN, lane.data.territory().map().revision(),
                List.of(new Edit.Add(AUR, TerritoryGameTests.dim(h), Rect.ofCorners(a.getX(), a.getZ(), b.getX(), b.getZ()))), 1L);
        if (!r.ok()) h.fail("territory edit rejected: " + r.failure() + " " + r.rejection() + " " + r.detail());
        return lane;
    }

    /**
     * A gate inherits from any set-up gate of its country within {@link FacilityPlanner#REACH}, which is further than the distance between two
     * test plots. So each test here has a batch of its own (nothing else is running) and takes away the countries that finished tests left nearby.
     */
    private static void clearCountriesWithinReach(GameTestHelper h, LaneRig lane) {
        BlockPos p = h.absolutePos(BlockPos.ZERO);
        int far = FacilityPlanner.REACH + 16;
        Rect near = new Rect(p.getX() - far, p.getZ() - far, p.getX() + far, p.getZ() + far);
        List<Edit> removals = new ArrayList<>();
        for (var r : lane.data.territory().map().regions()) {
            if (r.dimension().equals(TerritoryGameTests.dim(h)) && r.rect().overlaps(near)) removals.add(new Edit.Remove(r.id()));
        }
        if (removals.isEmpty()) return;
        var res = TerritoryService.applyEdits(lane.data, TerritoryGameTests.ADMIN, lane.data.territory().map().revision(), removals, 1L);
        if (!res.ok()) h.fail("could not clear leftovers: " + res.failure() + " " + res.rejection());
    }

    /** A gate somewhere in the same country that an administrator has already set up (a registered record is enough; it need not be loaded). */
    private static void setUpGateAt(GameTestHelper h, LaneRig lane, int x, int z, Direction dir, String foreign) {
        BlockPos p = h.absolutePos(new BlockPos(x, LaneRig.Y, z));
        var eq = lane.data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, TerritoryGameTests.dim(h), p.getX(), p.getY(), p.getZ(), UUID::randomUUID);
        lane.data.territory().equipment().update(eq.withSetting(new GateSetting(dir, foreign, "", LaneMode.ALL)));
    }

    private static GateSetting settingOf(LaneRig lane) {
        return lane.data.territory().equipment().get(lane.reader().equipmentId()).map(e -> e.setting()).orElse(GateSetting.NONE);
    }

    @GameTest(template = "empty", timeoutTicks = T, batch = "inherit-1")
    public static void aNewGateTakesItsDirectionFromTheGatesBesideIt(GameTestHelper h) {
        LaneRig lane = laneInAurelia(h);
        setUpGateAt(h, lane, 1, 1, Direction.ARRIVAL, BOR);
        setUpGateAt(h, lane, 9, 1, Direction.ARRIVAL, BOR);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().checkpointId().isEmpty()) h.fail("the new gate should have taken its direction and bound itself"); })
                .thenExecute(() -> {
                    GateSetting s = settingOf(lane);
                    if (s.direction() != Direction.ARRIVAL || !BOR.equals(s.foreign())) h.fail("inherited the wrong setting: " + s);
                    if (s.lane() != LaneMode.ALL) h.fail("the lane rule is not inherited: " + s);
                    if (lane.data.territory().audit().all().stream().noneMatch(e -> e.summary().contains("took its direction"))) h.fail("an inherited setting is audited");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T, batch = "inherit-2")
    public static void neighboursThatDisagreeLeaveTheGateWaitingForAnAdministrator(GameTestHelper h) {
        LaneRig lane = laneInAurelia(h);
        setUpGateAt(h, lane, 1, 1, Direction.ARRIVAL, BOR);
        setUpGateAt(h, lane, 9, 1, Direction.DEPARTURE, BOR);
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> {
                    if (!lane.reader().checkpointId().isEmpty()) h.fail("a gate must not guess between conflicting neighbours: " + lane.reader().checkpointId());
                    if (settingOf(lane).isSet()) h.fail("nothing is inherited: " + settingOf(lane));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T, batch = "inherit-3")
    public static void aGateAnAdministratorHasSetUpKeepsItsOwnChoice(GameTestHelper h) {
        LaneRig lane = laneInAurelia(h);
        setUpGateAt(h, lane, 1, 1, Direction.ARRIVAL, BOR);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("not registered"); })
                .thenExecute(() -> {
                    var r = TerritoryService.configureGate(lane.data, TerritoryGameTests.ADMIN, lane.reader().equipmentId(), Direction.DEPARTURE, BOR, "", LaneMode.ALL, 2L);
                    if (!r.ok()) h.fail("configure rejected: " + r.failure());
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    GateSetting s = settingOf(lane);
                    if (s.direction() != Direction.DEPARTURE) h.fail("an explicit choice must win over the neighbours, got " + s);
                })
                .thenSucceed();
    }
}
