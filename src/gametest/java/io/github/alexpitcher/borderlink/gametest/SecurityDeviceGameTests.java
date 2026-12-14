package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.admin.SecurityAlarms;
import io.github.alexpitcher.borderlink.admin.SecurityDevices;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.admin.SecuritySessions;
import io.github.alexpitcher.borderlink.block.BlockEntitySecurityBeacon;
import io.github.alexpitcher.borderlink.block.BlockSecurityBeacon;
import io.github.alexpitcher.borderlink.block.BlockEntitySecurityDevice;
import io.github.alexpitcher.borderlink.block.BlockEntitySecurityLight;
import io.github.alexpitcher.borderlink.block.BlockEntitySecuritySounder;
import io.github.alexpitcher.borderlink.block.BlockSecurityCeilingLight;
import io.github.alexpitcher.borderlink.block.BlockSecuritySounder;
import io.github.alexpitcher.borderlink.core.security.DeviceBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Set;
import java.util.UUID;

/** The placeable security light and sounder (#65): real blocks, binding, output, isolation, persistence and identity. */
@PrefixGameTestTemplate(false)
@GameTestHolder(Init.MOD_ID)
public class SecurityDeviceGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final int T = 900;
    private static final TerritoryService.Actor OPERATOR = new TerritoryService.Actor(UUID.randomUUID(), "op", true, Set.of());

    /** A stone ceiling piece and a light (or sounder) fixed under it, away from the lane. */
    private static BlockPos ceilingAt(GameTestHelper h, LaneRig lane, int a, int l) {
        BlockPos fixture = lane.rel(a, l).above(2);
        h.setBlock(fixture.above(), net.minecraft.world.level.block.Blocks.STONE);
        return fixture;
    }

    private static BlockEntitySecurityLight light(GameTestHelper h, LaneRig lane, int a, int l) {
        BlockPos p = ceilingAt(h, lane, a, l);
        h.setBlock(p, Blocks.SECURITY_CEILING_LIGHT.get().defaultBlockState());
        return (BlockEntitySecurityLight) h.getBlockEntity(p);
    }

    private static BlockEntitySecuritySounder sounder(GameTestHelper h, LaneRig lane, int a, int l) {
        BlockPos p = ceilingAt(h, lane, a, l);
        h.setBlock(p, Blocks.SECURITY_SOUNDER.get().defaultBlockState().setValue(BlockSecuritySounder.FACING, Direction.DOWN));
        return (BlockEntitySecuritySounder) h.getBlockEntity(p);
    }

    private static void bind(GameTestHelper h, LaneRig lane, BlockEntitySecurityDevice be, DeviceBinding wanted) {
        var r = SecurityDevices.bind(lane.data, OPERATOR, EquipmentSync.dimensionOf(h.getLevel()), be.binding(), wanted, System.currentTimeMillis());
        if (!r.ok()) h.fail("binding refused: " + r.key());
        be.setBinding(wanted);
    }

    /** A sequence that begins once the reader has taken its equipment identity (it registers on its first tick). */
    private static net.minecraft.gametest.framework.GameTestSequence started(GameTestHelper h, LaneRig lane) {
        return h.startSequence().thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("the reader has not registered its identity yet"); });
    }

    private static void raise(LaneRig lane, ServerPlayer p) {
        var id = lane.give(p, "borealis");
        lane.data.passports().revoke(id, p.level().getGameTime(), "revoked in test");
        lane.tap(p);
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aBoundLightTurnsRedAndALightBoundNowhereStaysWhite(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        var bound = light(h, lane, 4, 3);
        var unbound = light(h, lane, 4, 5);
        var sounder = sounder(h, lane, 6, 3);
        ServerPlayer p = lane.player();
        started(h, lane)
                .thenExecute(() -> {
                    bind(h, lane, bound, DeviceBinding.lane(lane.reader().equipmentId()));
                    bind(h, lane, sounder, DeviceBinding.lane(lane.reader().equipmentId()));
                    if (unbound.binding().bound()) h.fail("a fresh device must be unbound");
                    raise(lane, p);
                })
                .thenWaitUntil(() -> { if (bound.redUntil() <= h.getLevel().getGameTime()) h.fail("the bound light must go red, redUntil=" + bound.redUntil()); })
                .thenExecute(() -> {
                    if (!h.getBlockState(bound.getBlockPos().subtract(h.absolutePos(BlockPos.ZERO))).getValue(BlockSecurityCeilingLight.ACTIVE)) h.fail("ACTIVE must be set while the incident runs");
                    if (unbound.redUntil() != 0) h.fail("an unbound light never reacts: nearest-lane guessing is forbidden");
                    if (!sounder.status().equals(SecurityDevices.Status.OK)) h.fail("sounder status " + sounder.status());
                })
                .thenWaitUntil(() -> { if (bound.redUntil() != 0) h.fail("the light returns to white by itself after the window"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aLightBoundToAnotherLaneDoesNotReact(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        var light = light(h, lane, 4, 3);
        ServerPlayer p = lane.player();
        started(h, lane)
                .thenExecute(() -> {
                    // bound to a lane that exists in the registry but is not this one
                    UUID other = UUID.randomUUID();
                    lane.data.territory().equipment().register(other, io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes.GATE, EquipmentSync.dimensionOf(h.getLevel()), 1, 64, 1, UUID::randomUUID);
                    lane.data.bms().setHandBound(other, BOR_TO_AUR);
                    bind(h, lane, light, DeviceBinding.lane(other));
                    raise(lane, p);
                })
                .thenWaitUntil(() -> { if (!lane.reader().securityAlarmActive()) h.fail("this lane's own output must run, " + lane.dbg(p)); })
                .thenIdle(10)
                .thenExecute(() -> { if (light.redUntil() != 0) h.fail("a device bound to another lane must not react"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aCheckpointBoundLightReactsToItsLane(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        var light = light(h, lane, 4, 3);
        ServerPlayer p = lane.player();
        started(h, lane)
                .thenExecute(() -> { bind(h, lane, light, DeviceBinding.checkpoint(BOR_TO_AUR)); raise(lane, p); })
                .thenWaitUntil(() -> { if (light.redUntil() <= h.getLevel().getGameTime()) h.fail("a checkpoint-bound light reacts to any lane of the checkpoint"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void silenceStopsOnlyTheSoundAndResetEndsTheLightToo(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        var light = light(h, lane, 4, 3);
        ServerPlayer p = lane.player();
        started(h, lane)
                .thenExecute(() -> { bind(h, lane, light, DeviceBinding.lane(lane.reader().equipmentId())); raise(lane, p); })
                .thenWaitUntil(() -> { if (light.redUntil() <= h.getLevel().getGameTime()) h.fail("red expected"); })
                .thenExecute(() -> {
                    long now = h.getLevel().getGameTime();
                    SecurityAlarms.board().silenceLane(lane.reader().equipmentId(), now);
                    if (SecurityAlarms.board().forLane(lane.reader().equipmentId(), now).audible()) h.fail("silenced: no sound");
                    if (!SecurityAlarms.board().forLane(lane.reader().equipmentId(), now).visual()) h.fail("silence must not turn the light off");
                    SecurityAlarms.board().resetLane(lane.reader().equipmentId());
                })
                .thenWaitUntil(() -> { if (light.redUntil() != 0) h.fail("reset ends the output"); })
                .thenExecute(() -> {
                    if (lane.data.ledger().all().stream().noneMatch(e -> e.reason().equals("document_revoked"))) h.fail("reset must not erase the incident from the ledger");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aLocalTestIsBoundedAndRecordsNoIncident(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        var light = light(h, lane, 4, 3);
        started(h, lane)
                .thenExecute(() -> light.startTest(h.getLevel().getGameTime()))
                .thenWaitUntil(() -> { if (light.redUntil() <= h.getLevel().getGameTime()) h.fail("the test turns the device red"); })
                .thenWaitUntil(() -> { if (light.redUntil() != 0) h.fail("the test is bounded and ends by itself"); })
                .thenExecute(() -> {
                    if (lane.data.ledger().all().stream().anyMatch(e -> lane.reader().equipmentId().equals(e.equipmentId()))) h.fail("a test is not an incident: no ledger event for this lane");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void bindingPersistsAndACopyGetsAFreshIdentityAndRemovalForgetsIt(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        var light = light(h, lane, 4, 3);
        started(h, lane)
                .thenExecute(() -> bind(h, lane, light, DeviceBinding.lane(lane.reader().equipmentId())))
                .thenIdle(5)
                .thenExecute(() -> {
                    if (light.equipmentId() == null) h.fail("the light must have registered an identity");
                    CompoundTag saved = light.saveWithFullMetadata();
                    BlockPos copyAt = ceilingAt(h, lane, 5, 5);
                    h.setBlock(copyAt, Blocks.SECURITY_CEILING_LIGHT.get().defaultBlockState());
                    BlockEntity copy = h.getBlockEntity(copyAt);
                    copy.load(saved);   // a pasted block carries the original's saved data, including its remembered id and binding
                    BlockEntitySecurityLight c = (BlockEntitySecurityLight) copy;
                    if (!c.binding().equals(light.binding())) h.fail("the binding is part of the saved data");
                    h.runAfterDelay(5, () -> {
                        if (c.equipmentId() == null || c.equipmentId().equals(light.equipmentId())) h.fail("a copy must be given a fresh identity, not share the original's");
                        BlockPos abs = h.absolutePos(copyAt);
                        h.setBlock(copyAt, net.minecraft.world.level.block.Blocks.AIR);
                        if (lane.data.territory().equipment().at(EquipmentSync.dimensionOf(h.getLevel()), abs.getX(), abs.getY(), abs.getZ()).isPresent()) h.fail("a removed device must be forgotten");
                        h.succeed();
                    });
                });
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aLightNeedsACeilingAndASounderNeedsItsWall(GameTestHelper h) {
        BlockPos p = new BlockPos(3, 3, 3);
        var level = h.getLevel();
        var light = Blocks.SECURITY_CEILING_LIGHT.get().defaultBlockState();
        if (light.canSurvive(level, h.absolutePos(p))) h.fail("a ceiling light with nothing above it must not be placeable");
        h.setBlock(p.above(), net.minecraft.world.level.block.Blocks.STONE);
        if (!light.canSurvive(level, h.absolutePos(p))) h.fail("under a sturdy ceiling it is placeable");
        BlockPos q = new BlockPos(6, 3, 3);
        var south = Blocks.SECURITY_SOUNDER.get().defaultBlockState().setValue(BlockSecuritySounder.FACING, Direction.NORTH);   // grille north, mounted on the south face
        if (south.canSurvive(level, h.absolutePos(q))) h.fail("a sounder with no wall behind it must not be placeable");
        h.setBlock(q.south(), net.minecraft.world.level.block.Blocks.STONE);
        if (!south.canSurvive(level, h.absolutePos(q))) h.fail("with a wall behind it a sounder is placeable");
        // and a placed block that loses its support goes away (the neighbour update path)
        h.setBlock(p, light);
        h.setBlock(p.above(), net.minecraft.world.level.block.Blocks.AIR);
        h.runAfterDelay(3, () -> {
            if (!h.getBlockState(p).isAir()) h.fail("a light whose ceiling is removed must drop out");
            h.succeed();
        });
    }

    private static void makeAdmin(GameTestHelper h, ServerPlayer p) {
        h.getLevel().getServer().getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(p.getGameProfile(), 4, false));
        if (!Authorization.isAdmin(p)) h.fail("test precondition: the operator must be an administrator");
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void theCombinedBeaconFlashesAndKeepsTheSameBindingRules(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        BlockPos p = ceilingAt(h, lane, 4, 3);
        h.setBlock(p, Blocks.SECURITY_BEACON.get().defaultBlockState().setValue(BlockSecurityBeacon.FACING, Direction.DOWN));
        var beacon = (BlockEntitySecurityBeacon) h.getBlockEntity(p);
        ServerPlayer pl = lane.player();
        started(h, lane)
                .thenExecute(() -> {
                    if (beacon.binding().bound()) h.fail("a beacon is unbound by default");
                    bind(h, lane, beacon, DeviceBinding.lane(lane.reader().equipmentId()));
                    raise(lane, pl);
                })
                .thenWaitUntil(() -> { if (beacon.redUntil() <= h.getLevel().getGameTime()) h.fail("the beacon's lens must go red, redUntil=" + beacon.redUntil()); })
                .thenExecute(() -> { if (!h.getBlockState(p).getValue(BlockSecurityBeacon.ACTIVE)) h.fail("ACTIVE while the incident runs"); })
                .thenWaitUntil(() -> { if (beacon.redUntil() != 0) h.fail("the lens returns to dark by itself"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void deviceScreenControlsAreAuthorisedAndReCheckedOnTheServer(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        var light = light(h, lane, 4, 3);
        BlockPos abs = light.getBlockPos();
        ServerPlayer plain = lane.player();
        ServerPlayer admin = lane.player();
        started(h, lane)
                .thenExecute(() -> {
                    plain.setPos(abs.getX() + 0.5, abs.getY() - 1, abs.getZ() + 1.5);
                    SecuritySessions.open(plain, abs);
                    if (SecuritySessions.isOpen(plain.getUUID())) h.fail("a player who administers nothing gets no screen");
                    CompoundTag a = new CompoundTag();
                    a.putString("id", lane.reader().equipmentId().toString());
                    SecuritySessions.handle(plain, abs, "bind_lane", a);
                    if (light.binding().bound()) h.fail("a request without a session changes nothing");
                    makeAdmin(h, admin);
                    admin.setPos(abs.getX() + 0.5, abs.getY() - 1, abs.getZ() + 1.5);
                    SecuritySessions.open(admin, abs);
                    if (!SecuritySessions.isOpen(admin.getUUID())) h.fail("an administrator gets the screen");
                    SecuritySessions.handle(admin, abs, "bind_lane", a);
                    if (!light.binding().equals(DeviceBinding.lane(lane.reader().equipmentId()))) h.fail("the screen binds the lane it was told, after the server re-checked authority");
                    // a forged id is no binding at all, and a move out of reach ends the session without applying anything
                    CompoundTag bad = new CompoundTag();
                    bad.putString("id", "not-a-uuid");
                    SecuritySessions.handle(admin, abs, "bind_lane", bad);
                    if (!light.binding().bound()) h.fail("a malformed id must not unbind or crash");
                    admin.setPos(abs.getX() + 50.5, abs.getY() - 1, abs.getZ() + 1.5);
                    SecuritySessions.handle(admin, abs, "clear", new CompoundTag());
                    if (!light.binding().bound()) h.fail("a request from out of reach must change nothing");
                    if (SecuritySessions.isOpen(admin.getUUID())) h.fail("out of reach ends the session");
                })
                .thenSucceed();
    }
}
