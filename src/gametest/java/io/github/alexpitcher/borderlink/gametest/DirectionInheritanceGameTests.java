package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * A gate placed beside gates that are already set up needs no setting up of its own (#10): it takes their direction and foreign country when
 * they all agree, and waits for an administrator when they do not (or when it was set up by hand itself).
 *
 * <p>Tests share one world and one registry, and neighbouring tests stand within reach of each other. So each test here has a country of its
 * own (inheritance only looks at the same country), and its set-up neighbours are real readers (a dashboard opened by another test forgets
 * records that have no block).
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class DirectionInheritanceGameTests {

    private static final String BOR = "borderlink_example:borealis";
    private static final int T = 900;

    private static LaneRig laneIn(GameTestHelper h, String country) {
        LaneRig lane = TerritoryGameTests.rig(h, net.minecraft.core.Direction.EAST, 1, null);
        var like = lane.country("aurelia");
        lane.data.setDefinitions(lane.data.definitions().withCountry(new Country(country, country, like.demonym(), like.code(), like.passportValidityDays(), like.selfServiceIssuance(), like.entry())));
        BlockPos a = h.absolutePos(new BlockPos(0, LaneRig.Y, 0)), b = h.absolutePos(new BlockPos(10, LaneRig.Y, 10));
        var r = TerritoryService.applyEdits(lane.data, TerritoryGameTests.ADMIN, lane.data.territory().map().revision(),
                List.of(new Edit.Add(country, TerritoryGameTests.dim(h), Rect.ofCorners(a.getX(), a.getZ(), b.getX(), b.getZ()))), 1L);
        if (!r.ok()) h.fail("territory edit rejected: " + r.failure() + " " + r.rejection() + " " + r.detail());
        return lane;
    }

    /** A reader elsewhere in the same country that an administrator has already set up. */
    private static void setUpGateAt(GameTestHelper h, LaneRig lane, int x, int z, Direction dir, String foreign) {
        BlockPos rel = new BlockPos(x, LaneRig.Y, z), p = h.absolutePos(rel);
        h.setBlock(rel, Blocks.GATE_READER.get().defaultBlockState());
        var eq = lane.data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, TerritoryGameTests.dim(h), p.getX(), p.getY(), p.getZ(), UUID::randomUUID);
        lane.data.territory().equipment().update(eq.withSetting(new GateSetting(dir, foreign, "", LaneMode.ALL)));
    }

    private static GateSetting settingOf(LaneRig lane) {
        return lane.data.territory().equipment().get(lane.reader().equipmentId()).map(e -> e.setting()).orElse(GateSetting.NONE);
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aNewGateTakesItsDirectionFromTheGatesBesideIt(GameTestHelper h) {
        LaneRig lane = laneIn(h, "borderlink_test:inherit_agree");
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

    @GameTest(template = "empty", timeoutTicks = T)
    public static void neighboursThatDisagreeLeaveTheGateWaitingForAnAdministrator(GameTestHelper h) {
        LaneRig lane = laneIn(h, "borderlink_test:inherit_disagree");
        setUpGateAt(h, lane, 1, 1, Direction.ARRIVAL, BOR);
        setUpGateAt(h, lane, 9, 1, Direction.DEPARTURE, BOR);
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> {
                    long setUp = lane.data.territory().equipment().all().stream().filter(e -> e.setting().isSet() && BuiltinEquipmentTypes.locationOf(lane.data.territory().map(), e).filter("borderlink_test:inherit_disagree"::equals).isPresent()).count();
                    if (setUp != 2) h.fail("both disagreeing neighbours must still be there, found " + setUp);
                    if (!lane.reader().checkpointId().isEmpty()) h.fail("a gate must not guess between conflicting neighbours: " + lane.reader().checkpointId());
                    if (settingOf(lane).isSet()) h.fail("nothing is inherited: " + settingOf(lane));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aGateAnAdministratorHasSetUpKeepsItsOwnChoice(GameTestHelper h) {
        LaneRig lane = laneIn(h, "borderlink_test:inherit_manual");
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
