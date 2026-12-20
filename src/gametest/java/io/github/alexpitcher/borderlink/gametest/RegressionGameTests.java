package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.UUID;

/** Regression tests for the independent source-review findings on PR #11. Each failed before its fix. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class RegressionGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final String AUR_TO_BOR = "borderlink_example:aurelia_to_borealis";
    private static final int T = 900;

    private static void reload(GameTestHelper h, LaneRig lane) {
        BlockPos abs = h.absolutePos(lane.readerRel);
        var tag = lane.reader().saveWithFullMetadata();
        h.getLevel().setBlockEntity(BlockEntity.loadStatic(abs, h.getLevel().getBlockState(abs), tag));
    }

    // ---- finding 1: invalid geometry while occupied must never trap

    @GameTest(template = "empty", timeoutTicks = T)
    public static void breakingTheExitDoorWhileInTheChamberReleasesThePassenger(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.PROCESSING) h.fail("expected PROCESSING, " + lane.dbg(p)); })
                .thenExecute(() -> h.destroyBlock(lane.rel(1, 0)))
                .thenIdle(40)   // longer than the door animation (default 16 ticks) so a door that is still opening counts as released
                .thenExecute(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("passenger trapped: entry must open when the lane becomes invalid, " + lane.dbg(p)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void obstructingTheChamberWhileOccupiedReleasesThePassenger(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.PROCESSING) h.fail("expected PROCESSING"); })
                .thenExecute(() -> h.setBlock(lane.rel(0, 0), Blocks.STONE)) // someone builds into the chamber
                .thenIdle(40)   // longer than the door animation (default 16 ticks) so a door that is still opening counts as released
                .thenExecute(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("passenger trapped by obstruction, " + lane.dbg(p)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void removingTheControllerOfAnAlreadyInvalidLaneStillOpensTheDoors(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence()
                .thenExecute(() -> { // same tick: the lane becomes invalid and the controller is removed, before any tick can react
                    h.setBlock(lane.rel(0, 0), Blocks.STONE);
                    h.destroyBlock(lane.readerRel);
                })
                .thenIdle(5)
                .thenExecute(() -> { if (lane.entry() != DoorPhase.OPEN || lane.exit() != DoorPhase.OPEN) h.fail("doors must fail open even if the geometry was already invalid, " + lane.entry() + "/" + lane.exit()); })
                .thenSucceed();
    }

    /** Harness self-check: CI has shown stray gravel in chamber cells; the rig must start from a clean volume. */
    @GameTest(template = "empty", timeoutTicks = T)
    public static void strayBlocksInTheTestVolumeDoNotPutTheLaneOutOfService(GameTestHelper h) {
        h.setBlock(new BlockPos(LaneRig.CX, LaneRig.Y, LaneRig.CZ), Blocks.GRAVEL);
        h.setBlock(new BlockPos(LaneRig.CX - 2, LaneRig.Y + 1, LaneRig.CZ + 2), Blocks.GRAVEL);
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("lane should be IDLE on a cleaned volume, " + lane.dbg()); })
                .thenSucceed();
    }

    // ---- finding 2: binding / configuration changes during a transaction

    @GameTest(template = "empty", timeoutTicks = T)
    public static void rebindingDuringATransactionAbortsItAndRecordsNothing(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> { lane.moveTo(p, -1, 0); lane.reader().bind(AUR_TO_BOR); })
                .thenIdle(20)
                .thenExecute(() -> {
                    if (lane.exit() == DoorPhase.OPEN) h.fail("exit must not open after the binding changed mid-transaction");
                    if (lane.entry() != DoorPhase.OPEN) h.fail("passenger must be released through the entry, " + lane.dbg(p));
                    lane.moveTo(p, 3, 0);
                })
                .thenIdle(30)
                .thenExecute(() -> { if (lane.crossingsOf(p) != 0) h.fail("no crossing may be recorded for an aborted transaction"); })
                .thenSucceed();
    }

    /** Rewrites the shared definitions, so it runs alone in its own (sequential) batch. */
    @GameTest(template = "empty", timeoutTicks = T, batch = "mutates-definitions")
    public static void changingTheCheckpointDefinitionDuringATransactionAbortsIt(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> {
                    lane.moveTo(p, -1, 0);
                    var cps = new HashMap<>(lane.data.definitions().checkpoints());
                    var old = cps.get(BOR_TO_AUR);
                    cps.put(BOR_TO_AUR, new Checkpoint(old.id(), old.displayName(), old.toCountryId(), old.fromCountryId())); // direction reversed
                    lane.data.setDefinitions(new Definitions(lane.data.definitions().countries(), cps));
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    if (lane.exit() == DoorPhase.OPEN) h.fail("exit must not open under changed policy context");
                    lane.moveTo(p, 3, 0);
                })
                .thenIdle(30)
                .thenExecute(() -> { if (lane.crossingsOf(p) != 0) h.fail("no crossing for a transaction whose context changed"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void crossingIsRecordedAgainstTheCheckpointOfTheTransaction(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> lane.moveTo(p, 3, 0))
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail("crossing recorded"); })
                .thenExecute(() -> {
                    var rec = lane.data.crossings().forHolder(p.getUUID(), 10).get(0);
                    if (!rec.checkpointId().equals(BOR_TO_AUR) || !rec.fromCountryId().equals("borderlink_example:borealis")
                            || !rec.toCountryId().equals("borderlink_example:aurelia")) h.fail("record context wrong: " + rec);
                })
                .thenSucceed();
    }

    // ---- finding 3: emergency state across a restart

    @GameTest(template = "empty", timeoutTicks = T)
    public static void restartInEmergencyWhenNoLongerPoweredReleasesTheEmergency(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        BlockPos power = lane.rel(-2, -2);
        h.startSequence()
                .thenExecute(() -> h.setBlock(power, Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.EMERGENCY) h.fail("expected EMERGENCY, " + lane.dbg()); })
                .thenExecute(() -> { h.setBlock(power, Blocks.AIR); reload(h, lane); }) // power removed while the server was down
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("emergency must not outlive its power source, " + lane.dbg()); })
                .thenExecute(() -> { if (lane.entry() != DoorPhase.CLOSED || lane.exit() != DoorPhase.CLOSED) h.fail("doors should close after the emergency, " + lane.dbg()); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void restartInEmergencyWhileStillPoweredStaysOpen(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        BlockPos power = lane.rel(-2, -2);
        h.startSequence()
                .thenExecute(() -> h.setBlock(power, Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.EMERGENCY) h.fail("expected EMERGENCY"); })
                .thenExecute(() -> reload(h, lane))
                .thenIdle(30)
                .thenExecute(() -> {
                    if (lane.reader().phase() != GatePhase.EMERGENCY) h.fail("still powered: must stay in emergency, " + lane.dbg());
                    if (lane.entry() != DoorPhase.OPEN || lane.exit() != DoorPhase.OPEN) h.fail("doors must stay open");
                })
                .thenSucceed();
    }

    // ---- finding 4: dirty marking and durability

    /**
     * A refusal changes only controller state. The reader must mark it for saving ({@code controllerDirtyMarks} counts exactly those calls).
     * The chunk's own unsaved flag is not usable here: block changes beside the reader (the LED, display and neighbouring tests) and chunk
     * saves set and clear it independently, so it passed with the mark removed and could be cleared by an unrelated save.
     */
    @GameTest(template = "empty", timeoutTicks = T)
    public static void controllerStateChangesMarkTheChunkForSaving(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player(); // no passport: a refusal changes only controller state
        int[] before = new int[1];
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    before[0] = lane.reader().controllerDirtyMarks();
                    lane.tap(p);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    if (lane.reader().controllerDirtyMarks() <= before[0]) h.fail("a controller state change must mark its chunk unsaved or it can be lost, " + lane.dbg());
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void crossingIsOnDiskImmediatelyNotOnlyAtTheNextWorldSave(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> lane.moveTo(p, 3, 0))
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail("crossing recorded"); })
                .thenExecute(() -> {
                    try {
                        var file = h.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve("borderlink.dat").toFile();
                        if (!file.isFile()) h.fail("no data file on disk right after a crossing");
                        CompoundTag root = net.minecraft.nbt.NbtIo.readCompressed(file);
                        var back = io.github.alexpitcher.borderlink.persist.BorderLinkData.load(root.getCompound("data"));
                        if (back.crossingsOf(p.getUUID()) != 1) h.fail("the crossing is not in the file on disk");
                    } catch (java.io.IOException e) {
                        h.fail("could not read the data file: " + e);
                    }
                })
                .thenSucceed();
    }

    /**
     * Own batch, on purpose: to straddle a chunk boundary this lane is shifted up to 15 blocks sideways, i.e. outside its own
     * 11x11 footprint and into its neighbour's. Every other test clears its whole footprint when it starts
     * ({@link LaneRig#clearTestVolume}), so run next to a neighbour this lane's doors and reader can be wiped mid-test. Seen once
     * in a run with more tests (and so a different layout) than before. Batches run one after another, so alone it has no neighbour.
     */
    @GameTest(template = "empty", timeoutTicks = T, batch = "chunk-boundary")
    public static void crossingWorksWhenTheLaneStraddlesAChunkBoundary(GameTestHelper h) {
        int originX = h.absolutePos(BlockPos.ZERO).getX();
        int shift = Math.floorMod(15 - (originX + 3), 16); // entry door in the last column of a chunk, the rest in the next
        // In a real world a player standing at the gate keeps both chunks loaded and ticking. Nobody is "near" here, so say so
        // explicitly, and BEFORE building the lane: otherwise its first tick finds half of it unloaded and fails open. (Before this
        // the test only passed because neighbouring tests happened to have loaded the second chunk.)
        var level = h.getLevel();
        int minChunkX = (originX + LaneRig.CX + shift - 4) >> 4, maxChunkX = (originX + LaneRig.CX + shift + 6) >> 4;
        int chunkZ = h.absolutePos(new BlockPos(0, 0, LaneRig.CZ)).getZ() >> 4;
        for (int cx = minChunkX; cx <= maxChunkX; cx++) level.setChunkForced(cx, chunkZ, true);
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR, shift);
        var entryChunk = level.getChunkAt(h.absolutePos(lane.rel(-2, 0))).getPos();
        var exitChunk = level.getChunkAt(h.absolutePos(lane.rel(1, 0))).getPos();
        if (entryChunk.equals(exitChunk)) { h.fail("test setup: lane does not straddle a chunk boundary"); return; }
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open, " + lane.dbg() + lane.volumeDiag()); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open across the chunk boundary, " + lane.dbg() + lane.volumeDiag()); })
                .thenExecute(() -> lane.moveTo(p, 3, 0))
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail("crossing recorded; " + lane.dbg(p) + " playerChunkLoaded=" + h.getLevel().hasChunkAt(p.blockPosition()) + " playerChunk=" + p.chunkPosition() + " entryChunk=" + entryChunk + " exitChunk=" + exitChunk + lane.volumeDiag()); })
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.CLOSED || lane.entry() != DoorPhase.CLOSED) h.fail("doors close again, " + lane.dbg(p) + lane.volumeDiag()); })
                .thenExecute(() -> { for (int cx = minChunkX; cx <= maxChunkX; cx++) level.setChunkForced(cx, chunkZ, false); })
                .thenSucceed();
    }

    /**
     * #122: shifted lanes are outside the cleared template, so natural gravel can fall from the ceiling and water can
     * enter from the sides. Inject both hazards explicitly rather than relying on the world seed or the test-grid layout.
     * Own batch, like the test above.
     */
    /** What the fixture cell and the column above it look like now, plus anything falling nearby: the evidence a one-in-many CI failure needs (#244). */
    private static String fixtureDiag(GameTestHelper h, BlockPos source) {
        var sb = new StringBuilder("source now ").append(h.getBlockState(source)).append("; neighbours N/S/E/W/below: ");
        for (BlockPos q : java.util.List.of(source.north(), source.south(), source.east(), source.west(), source.below())) sb.append(h.getBlockState(q).getBlock().getName().getString()).append(' ');
        sb.append("; column above: ");
        for (int dy = 1; dy <= 8; dy++) sb.append(h.getBlockState(source.above(dy)).getBlock().getName().getString()).append(dy < 8 ? "," : "");
        var abs = h.absolutePos(source);
        var falling = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.FallingBlockEntity.class, new net.minecraft.world.phys.AABB(abs).inflate(24));
        return sb.append("; falling blocks within 24: ").append(falling.stream().map(f -> f.blockPosition().toShortString()).toList()).append(" at ").append(abs.toShortString()).toString();
    }

    @GameTest(template = "empty", timeoutTicks = T, batch = "chunk-boundary-gravel")
    public static void gravelAtTheCeilingLayerAboveAShiftedLaneDoesNotFallIntoItsChamber(GameTestHelper h) {
        int shift = 15;
        int ceiling = LaneRig.Y + 6;
        var level = h.getLevel();
        var column = h.absolutePos(new BlockPos(LaneRig.CX + shift, LaneRig.Y, LaneRig.CZ));
        for (int dx = -1; dx <= 1; dx++) level.setChunkForced((column.getX() >> 4) + dx, column.getZ() >> 4, true);
        for (int dx = -1; dx <= 0; dx++) h.setBlock(new BlockPos(LaneRig.CX + shift + dx, ceiling, LaneRig.CZ), Blocks.GRAVEL);

        // A contained source against the outside of the future side wall. The second water cell is deliberately in
        // the wall's position: the old unsealed fixture left it there, adjacent to the excavated lane.
        BlockPos source = new BlockPos(LaneRig.CX + shift, LaneRig.Y, LaneRig.CZ + 4);
        for (BlockPos p : java.util.List.of(source, source.north())) {
            h.setBlock(p.below(), Blocks.STONE);
            h.setBlock(p.east(), Blocks.STONE);
            h.setBlock(p.west(), Blocks.STONE);
        }
        h.setBlock(source.south(), Blocks.STONE);
        h.setBlock(source, Blocks.WATER);
        h.setBlock(source.north(), Blocks.WATER);

        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR, shift);
        h.startSequence()
                .thenIdle(60)
                .thenExecute(() -> {
                    try {
                        if (!h.getBlockState(source).is(Blocks.WATER)) h.fail("test setup: external water source should remain; " + fixtureDiag(h, source));
                        for (int a = -1; a <= 0; a++) {
                            var st = h.getBlockState(lane.rel(a, 0));
                            if (!st.isAir()) h.fail("foreign block " + st.getBlock() + " entered the shifted lane's chamber at a=" + a + lane.volumeDiag());
                        }
                        if (lane.reader().phase() != GatePhase.IDLE) h.fail("the lane should stay IDLE, " + lane.dbg() + lane.volumeDiag());
                    } finally {
                        h.setBlock(source, Blocks.AIR);
                        if (h.getBlockState(source.north()).is(Blocks.WATER)) h.setBlock(source.north(), Blocks.AIR);
                        for (int dx = -1; dx <= 1; dx++) level.setChunkForced((column.getX() >> 4) + dx, column.getZ() >> 4, false);
                    }
                })
                .thenSucceed();
    }

    /**
     * Found while producing the visuals: incremental block-entity updates are applied on the client via
     * {@code onDataPacket}, which Forge routes to {@code load()} by default, so the reader's live display never changed
     * after the first chunk send. The packet must reach the display fields.
     *
     * <p>Own batch: when run in parallel with the crossing tests two of those failed deterministically (door stuck
     * OPENING / timed_out) although this test touches no shared state that was identified; the cause of the
     * interference was not found, so it is isolated rather than explained.
     */
    @GameTest(template = "empty", timeoutTicks = T, batch = "live-status")
    public static void liveStatusUpdatePacketReachesTheClientDisplay(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence()
                .thenExecute(() -> lane.tap(lane.player()))
                .thenWaitUntil(() -> {
                    var server = lane.reader();
                    if (server.displayKey().equals("borderlink.status.ready")) h.fail("server status did not leave ready after a tap");
                    var packet = net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(server);
                    var clientSide = new io.github.alexpitcher.borderlink.block.BlockEntityGateReader(server.getBlockPos(), server.getBlockState());
                    clientSide.onDataPacket(null, packet);
                    if (!clientSide.displayKey().equals(io.github.alexpitcher.borderlink.core.gate.PublicStatus.key(server.displayKey()))) h.fail("client display key " + clientSide.displayKey() + " != server " + server.displayKey());
                    if (!clientSide.displayPhase().equals(server.displayPhase())) h.fail("client display phase not updated");
                    if (clientSide.displayTitle().isEmpty()) h.fail("client display lost the checkpoint title");
                })
                .thenSucceed();
    }
}
