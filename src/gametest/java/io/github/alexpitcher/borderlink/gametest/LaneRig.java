package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Builds a lane in direction {@code facing} in the 11x7x11 empty template using lane-relative coordinates
 * ({@code a} along travel, {@code l} to the left of travel), so the same scenario runs in all four directions.
 *
 * <pre>
 *  a: -4 -3  [-2 entry door] [-1 0 chamber] [+1 exit door]  +2 .. +5 exit side
 *  reader stands at a=-2, l = -1 (right of the entry door), doors_left = true
 * </pre>
 */
final class LaneRig {

    static final int CX = 5, CZ = 5, Y = 2; // the template floor (y=0 in the NBT) is at relative y=1 in GameTest coordinates

    final GameTestHelper h;
    final Direction facing;
    final int width;
    final BorderLinkData data;
    final BlockPos readerRel;

    LaneRig(GameTestHelper h, Direction facing, int width, String checkpointId) {
        this(h, facing, width, checkpointId, 0);
    }

    /** Lane-relative origin shift along X, used to place a lane across a chunk boundary (EAST lanes only). */
    final int shift;

    /** Which door block a rig builds its two door lines from. */
    enum DoorKind { STANDARD, COMPACT, PREMIUM, WIDE }

    final DoorKind kind;

    LaneRig(GameTestHelper h, Direction facing, int width, String checkpointId, DoorKind kind) {
        this(h, facing, width, checkpointId, 0, kind);
    }

    LaneRig(GameTestHelper h, Direction facing, int width, String checkpointId, int shift) {
        this(h, facing, width, checkpointId, shift, DoorKind.STANDARD);
    }

    /** The door block state for lateral cell {@code l} (0 = rightmost cell of the line; wide: l=0 is the RIGHT half, l=1 the LEFT half). */
    static net.minecraft.world.level.block.state.BlockState doorState(DoorKind kind, Direction facing, int l) {
        var block = switch (kind) {
            case STANDARD -> Blocks.GATE_DOOR.get();
            case COMPACT -> Blocks.GATE_DOOR_COMPACT.get();
            case PREMIUM -> Blocks.GATE_DOOR_PREMIUM.get();
            case WIDE -> Blocks.GATE_DOOR_WIDE.get();
        };
        var st = block.defaultBlockState().setValue(BlockGateDoor.FACING, facing);
        if (kind == DoorKind.WIDE) st = st.setValue(io.github.alexpitcher.borderlink.block.BlockGateDoorWide.PART,
                l == 0 ? io.github.alexpitcher.borderlink.block.DoorPart.RIGHT : io.github.alexpitcher.borderlink.block.DoorPart.LEFT);
        return st;
    }

    /** True: the reader stands inside the checkpoint beside the EXIT line (the new layout); false: beside the entry line (the original). */
    final boolean chamberReader;

    /** A lane built the new way: reader beside the exit line, facing the passenger in the chamber. */
    static LaneRig chamber(GameTestHelper h, Direction facing, int width, String checkpointId) {
        return new LaneRig(h, facing, width, checkpointId, 0, DoorKind.STANDARD, true);
    }

    static LaneRig chamber(GameTestHelper h, Direction facing, int width, String checkpointId, DoorKind kind) {
        return new LaneRig(h, facing, width, checkpointId, 0, kind, true);
    }

    LaneRig(GameTestHelper h, Direction facing, int width, String checkpointId, int shift, DoorKind kind) {
        this(h, facing, width, checkpointId, shift, kind, false);
    }

    LaneRig(GameTestHelper h, Direction facing, int width, String checkpointId, int shift, DoorKind kind, boolean chamberReader) {
        this.chamberReader = chamberReader;
        this.kind = kind;
        this.shift = shift;
        this.h = h;
        this.facing = facing;
        this.width = width;
        this.data = BorderLinkData.get(h.getLevel().getServer());
        // Merge, never replace: other tests running in parallel may have added their own countries and generated checkpoints.
        var example = ExampleData.load().definitions();
        var countries = new java.util.HashMap<>(data.definitions().countries());
        var checkpoints = new java.util.HashMap<>(data.definitions().checkpoints());
        countries.putAll(example.countries());
        checkpoints.putAll(example.checkpoints());
        data.setDefinitions(new io.github.alexpitcher.borderlink.core.model.Definitions(countries, checkpoints));
        clearTestVolume(h);
        if (shift != 0) {
            // A shifted lane leaves the test template entirely. Seal a shell before excavating; natural water beside/above the
            // footprint otherwise flows into the cleared chamber on later ticks (#122). Keep the shell outside every lane cell.
            sealShiftedTestVolume();
            for (int a = -5; a <= 7; a++) for (int l = -2; l <= width + 1; l++) for (int y = Y; y <= Y + 5; y++) {
                BlockPos q = rel(a, l).atY(y);
                if (!h.getBlockState(q).isAir()) h.setBlock(q, net.minecraft.world.level.block.Blocks.AIR);
            }
            shieldFromFallingBlocks(h, shift);   // discard falling entities already in the excavated volume
        }
        for (int l = 0; l < width; l++) {
            h.setBlock(rel(-2, l), doorState(kind, facing, l));
            h.setBlock(rel(1, l), doorState(kind, facing, l));
        }
        readerRel = rel(chamberReader ? 1 : -2, -1);
        h.setBlock(readerRel, Blocks.GATE_READER.get().defaultBlockState()
                .setValue(BlockGateReader.FACING, facing).setValue(BlockGateReader.DOORS_LEFT, true)
                .setValue(BlockGateReader.WIDTH, width));
        if (checkpointId != null) reader().bind(checkpointId);
    }

    /** A watertight test-only enclosure around shifted lanes, outside the excavated volume and all passenger movement cells. */
    private void sealShiftedTestVolume() {
        for (int a = -6; a <= 8; a++) for (int l = -3; l <= width + 2; l++) {
            BlockPos p = rel(a, l);
            h.setBlock(p.atY(Y - 1), net.minecraft.world.level.block.Blocks.STONE);
            h.setBlock(p.atY(Y + 6), net.minecraft.world.level.block.Blocks.BARRIER);
            if (a == -6 || a == 8 || l == -3 || l == width + 2) {
                for (int y = Y; y <= Y + 5; y++) h.setBlock(p.atY(y), net.minecraft.world.level.block.Blocks.BARRIER);
            }
        }
    }

    /**
     * The "empty" template only contains a floor, so the air above it is whatever the world had. CI has twice shown stray
     * blocks (gravel) in a lane's chamber cell, which puts the lane out of service ("obstructed") and fails an unrelated
     * test. Enforce the precondition explicitly instead of trusting the world, and say so in the log if it ever matters.
     */
    // ---- diagnostics for the CI-only "gravel in the chamber cell" failures: say when it appears and what is moving around
    private static final java.util.List<Object[]> WATCHED = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final java.util.Set<BlockPos> REPORTED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static boolean watcherInstalled;

    private static synchronized void watch(GameTestHelper h) {
        WATCHED.add(new Object[]{h.getLevel(), h.absolutePos(new BlockPos(CX - 1, Y, CZ)), h.getLevel().getGameTime()});
        if (watcherInstalled) return;
        watcherInstalled = true;
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ServerTickEvent ev) -> {
            if (ev.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
            for (Object[] w : WATCHED) {
                var level = (net.minecraft.server.level.ServerLevel) w[0];
                BlockPos cell = (BlockPos) w[1];
                if (!level.getBlockState(cell).is(net.minecraft.world.level.block.Blocks.GRAVEL) || !REPORTED.add(cell)) continue;
                var box = new net.minecraft.world.phys.AABB(cell).inflate(200);
                var falling = level.getEntitiesOfClass(net.minecraft.world.entity.item.FallingBlockEntity.class, box);
                io.github.alexpitcher.borderlink.Init.LOGGER.warn("[GameTest-diag] gravel appeared in chamber cell {} at game time {} (rig built at {}); falling blocks in range: {}",
                        cell.toShortString(), level.getGameTime(), w[2], falling.stream().map(f -> f.blockPosition().toShortString() + "/age" + f.time).toList());
            }
        });
    }

    /**
     * Root cause of the CI-only "obstructed by gravel" failures: the test world is natural terrain, so clearing the space for the
     * structures leaves natural gravel hanging above them; it falls (as FallingBlockEntity swarms, seen in CI logs) into the lanes
     * some seconds into the run, whenever the timing of block updates allows. Close the volume with an invisible ceiling that the
     * gravel lands on, and discard anything already falling inside. The lane's own blocks are all far below the ceiling.
     */
    private static void shieldFromFallingBlocks(GameTestHelper h) { shieldFromFallingBlocks(h, 0); }

    /**
     * {@code shift} widens the shielded footprint along X for a lane placed across a chunk boundary. The ceiling also replaces blocks
     * that fall (gravel, sand): natural terrain can hold them exactly at the ceiling layer, where "only air" left them to fall into
     * the cells cleared beneath (#122).
     */
    private static void shieldFromFallingBlocks(GameTestHelper h, int shift) {
        int ceiling = Y + 6;
        int maxX = 20 + Math.max(shift, 0);
        for (int x = -10; x <= maxX; x++) for (int z = -10; z <= 20; z++) {
            BlockPos p = new BlockPos(x, ceiling, z);
            var st = h.getBlockState(p);
            if (st.isAir() || st.getBlock() instanceof net.minecraft.world.level.block.FallingBlock) h.setBlock(p, net.minecraft.world.level.block.Blocks.BARRIER);
        }
        var lo = h.absolutePos(new BlockPos(-10, 0, -10));
        var hi = h.absolutePos(new BlockPos(maxX, ceiling, 20));
        var box = new net.minecraft.world.phys.AABB(Math.min(lo.getX(), hi.getX()), lo.getY(), Math.min(lo.getZ(), hi.getZ()),
                Math.max(lo.getX(), hi.getX()) + 1, hi.getY(), Math.max(lo.getZ(), hi.getZ()) + 1);
        for (var f : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.FallingBlockEntity.class, box)) f.discard();
    }

    static void clearTestVolume(GameTestHelper h) {
        watch(h);
        java.util.Map<String, Integer> removed = new java.util.TreeMap<>();
        for (int x = 0; x <= 10; x++) for (int z = 0; z <= 10; z++) for (int y = Y; y <= Y + 5; y++) {
            BlockPos p = new BlockPos(x, y, z);
            var st = h.getBlockState(p);
            if (!st.isAir()) {
                removed.merge(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString(), 1, Integer::sum);
                h.setBlock(p, net.minecraft.world.level.block.Blocks.AIR);
            }
        }
        shieldFromFallingBlocks(h);
        if (!removed.isEmpty()) {
            io.github.alexpitcher.borderlink.Init.LOGGER.warn("[GameTest] cleared stray blocks from the test volume at {}: {}", h.absolutePos(BlockPos.ZERO).toShortString(), removed);
        }
    }

    /** Relative block position for lane coordinates. */
    BlockPos rel(int a, int l) {
        Direction left = facing.getCounterClockWise();
        return new BlockPos(CX + shift + facing.getStepX() * a + left.getStepX() * l, Y, CZ + facing.getStepZ() * a + left.getStepZ() * l);
    }

    /** Absolute centre of a lane cell, feet height. */
    Vec3 feet(int a, int l) {
        BlockPos r = rel(a, l);
        return h.absoluteVec(new Vec3(r.getX() + 0.5, Y, r.getZ() + 0.5));
    }

    BlockEntityGateReader reader() {
        return (BlockEntityGateReader) h.getBlockEntity(readerRel);
    }

    /** Phase of the entry door, or null if the block there is no longer a gate door. */
    DoorPhase entry() { return phaseAt(rel(-2, 0)); }

    private DoorPhase phaseAt(BlockPos p) {
        var st = h.getBlockState(p);
        return st.getBlock() instanceof BlockGateDoor ? st.getValue(BlockGateDoor.PHASE) : null;
    }

    DoorPhase exit() { return phaseAt(rel(1, 0)); }

    Country country(String shortName) {
        return data.definitions().country("borderlink_example:" + shortName).orElseThrow();
    }

    private static int mockCounter;

    /**
     * A real {@link ServerPlayer} placed in the level with an in-memory connection. Vanilla's
     * {@code makeMockServerPlayerInLevel} fails under Forge 1.20.1 (null netty channel in {@code placeNewPlayer}),
     * so this builds one directly. It is not in the PlayerList and has no client; it is found through
     * {@code ServerLevel#getEntity}.
     */
    ServerPlayer player() {
        ServerPlayer sp = mockPlayer(h);
        Vec3 v = feet(-4, -1);
        sp.moveTo(v.x, v.y, v.z);
        return sp;
    }

    /** A survival player with a real (embedded) connection, so anything that sends it a packet or a message works; {@code makeMockServerPlayerInLevel} has none. */
    static ServerPlayer mockPlayer(GameTestHelper h) {
        var level = h.getLevel();
        var server = level.getServer();
        var profile = new com.mojang.authlib.GameProfile(UUID.randomUUID(), "mock" + (++mockCounter));
        ServerPlayer sp = new ServerPlayer(server, level, profile);
        var conn = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(conn);
        sp.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(server, conn, sp);
        sp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Vec3 v = Vec3.atBottomCenterOf(h.absolutePos(BlockPos.ZERO));
        sp.moveTo(v.x, v.y, v.z);
        level.addNewPlayer(sp);
        return sp;
    }

    void moveTo(ServerPlayer p, int a, int l) {
        Vec3 v = feet(a, l);
        p.moveTo(v.x, v.y, v.z);
    }

    /** Admin-issue a passport of {@code shortName} and put the item in the player's inventory. */
    UUID give(ServerPlayer p, String shortName) {
        var r = Issuance.admin(data.passports(), country(shortName), p.getUUID(), p.getGameProfile().getName(),
                h.getLevel().getGameTime(), UUID.randomUUID());
        ItemStack st = ItemPassport.create(r.passport().id(), country(shortName).displayName(), r.passport().serial(), r.passport().holderName());
        p.getInventory().add(st);
        return r.passport().id();
    }

    String dbg(ServerPlayer p) {
        if (reader() == null) return "reader block entity is gone (the block was removed or replaced) p=" + p.position();
        var l = reader().lane();
        return dbg() + " player=" + p.getGameProfile().getName() + " p=" + p.position() + " health=" + p.getHealth() + " alive=" + p.isAlive() + " found=" + (h.getLevel().getEntity(p.getUUID()) != null)
                + " zone=" + (l == null ? "n/a" : l.layout().zoneOf(p.getX(), p.getY(), p.getZ())) + " chamber=" + (l == null ? "n/a" : l.layout().chamber());
    }

    /**
     * For intermittent CI-only failures (#122): what actually occupies the lane's cells, what is falling nearby and how loaded the
     * chunks are, at the moment of failure. Never throws, because it runs while a failure message is being built.
     */
    String volumeDiag() {
        try {
            var level = h.getLevel();
            var cells = new java.util.ArrayList<String>();
            for (int a = -3; a <= 2; a++) for (int l = -1; l <= width; l++) for (int y = Y; y <= Y + 4; y++) {
                BlockPos q = rel(a, l).atY(y);
                var st = h.getBlockState(q);
                if (st.isAir()) continue;
                String name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
                if (name.startsWith("gate_") || name.startsWith("glass_") || name.equals("barrier")) continue;   // the lane's own blocks and the ceiling
                cells.add(h.absolutePos(q).toShortString() + "=" + name);
            }
            var centre = h.absolutePos(rel(0, 0));
            var falling = level.getEntitiesOfClass(net.minecraft.world.entity.item.FallingBlockEntity.class, new net.minecraft.world.phys.AABB(centre).inflate(48))
                    .stream().map(f -> f.blockPosition().toShortString() + "/" + f.getBlockState().getBlock().getDescriptionId().replace("block.minecraft.", "") + "/age" + f.time).toList();
            return " [diag gameTime=" + level.getGameTime() + " foreign=" + cells + " falling=" + falling
                    + " entryDoorBlock=" + h.getBlockState(rel(-2, 0)).getBlock().getDescriptionId() + " exitDoorBlock=" + h.getBlockState(rel(1, 0)).getBlock().getDescriptionId()
                    + " entryChunkLoaded=" + level.hasChunkAt(h.absolutePos(rel(-2, 0))) + " exitChunkLoaded=" + level.hasChunkAt(h.absolutePos(rel(1, 0))) + "]";
        } catch (RuntimeException e) {
            return " [diag failed: " + e + "]";
        }
    }

    /** Never throws: it is called while building a failure message, and an exception there would crash the server tick loop. */
    String dbg() { if (reader() == null) return "reader block entity is gone"; return "phase=" + reader().phase() + " status=" + reader().displayKey() + " entry=" + entry() + " exit=" + exit() + " problem=" + reader().problem(); }

    void tap(ServerPlayer p) {
        h.useBlock(readerRel, p);
    }

    long crossingsOf(ServerPlayer p) {
        return data.crossings().forHolder(p.getUUID(), 1000).size();
    }

    /**
     * What a passenger does at the self-service kiosk, through the same server path the screen uses: right-click opens a kiosk session
     * (no longer an immediate issue), then each button is one request. The player is stood next to the kiosk first (sessions end when
     * the passenger walks away).
     */
    static void kioskOp(GameTestHelper h, ServerPlayer p, BlockPos kioskRel, String countryId, String op, net.minecraft.nbt.CompoundTag args) {
        BlockPos abs = h.absolutePos(kioskRel);
        p.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 1.5);
        if (!io.github.alexpitcher.borderlink.admin.PassengerSessions.isOpen(p.getUUID()))
            io.github.alexpitcher.borderlink.admin.PassengerSessions.openKiosk(p, abs, countryId);
        io.github.alexpitcher.borderlink.admin.PassengerSessions.handle(p, op, args);
    }
}
