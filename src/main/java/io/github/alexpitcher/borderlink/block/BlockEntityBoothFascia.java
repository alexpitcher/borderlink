package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.core.gate.OverheadInfo;
import io.github.alexpitcher.borderlink.core.gate.OverheadLink;
import io.github.alexpitcher.borderlink.core.gate.OverheadState;
import io.github.alexpitcher.borderlink.core.model.Look;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A booth's sign band: a lane sign like the overhead display, with the same data and the same link ({@link OverheadLink}). A run of band blocks
 * (same facing, side by side) may cross several booths and gates, so it is divided between them: each gets its own sign, led by the left-most cell
 * of its stretch (as the passengers see it), which synchronises that lane's public state, governing look, {@link OverheadInfo}, title and the cell
 * over the lane to clients. The client draws it across the stretch with the shared {@code SignFace}. Public presentation only.
 */
public final class BlockEntityBoothFascia extends BlockEntity {

    /** Often enough that the sign changes with the stamp and the gate's lights, not a moment after them. */
    public static final int REFRESH_TICKS = 2;
    /** The longest sign drawn from one lead cell. A longer stretch belonging to one gate is split into several signs, so no cell is left unpainted (#261). */
    public static final int MAX_SPAN = 12;
    private static final int SEARCH_RADIUS = 10;

    private boolean lead;
    private int span = 1;
    private OverheadState state = OverheadState.UNLINKED;
    private Look look;
    private OverheadInfo info = OverheadInfo.NONE;
    /** Which cell of the row stands over the lane it is linked to (-1: none), so the lane's state is shown over the gate itself. */
    private int gate = -1;
    /** The title its booth's administrator set ("" for the default, "Passport control" in the country's languages). */
    private String title = "";
    /** Whether the lane under this row is staffed (a booth) or automated (an e-gate). Drives how often the title repeats (#257). */
    private boolean staffed = true;
    /** The reader of the gate or booth this cell belongs to, server side only (never synced): the brush opens its dashboard (#261). */
    private BlockPos linkedReader;

    public BlockPos linkedReader() { return linkedReader; }

    public BlockEntityBoothFascia(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.BOOTH_FASCIA.get(), pos, state);
    }

    public boolean lead() { return lead; }
    public int span() { return span; }
    public OverheadState state() { return state; }
    public Look look() { return look; }
    public OverheadInfo info() { return info; }
    public String lane() { return info.lane(); }
    public int gate() { return gate; }
    public String title() { return title; }
    public boolean staffed() { return staffed; }

    /** To the right of a passenger who faces the sign. */
    public static Direction right(Direction facing) { return facing.getCounterClockWise(); }

    private static boolean sameRow(Level level, BlockPos p, Direction facing) {
        BlockState s = level.getBlockState(p);
        return s.getBlock() instanceof BlockBoothFascia && s.getValue(BlockBoothFascia.FACING) == facing;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState bs, BlockEntityBoothFascia be) {
        if (level.getGameTime() % REFRESH_TICKS != Math.floorMod(pos.asLong(), REFRESH_TICKS)) return;
        Direction facing = bs.getValue(BlockBoothFascia.FACING);
        if (!sameRowLoaded(level, pos.relative(right(facing).getOpposite()), facing)) resolveRun(level, pos, facing);
    }

    /** Re-evaluate the run this cell is part of now (the tick does this periodically; tests call it directly). */
    public void refresh(Level level, BlockPos pos, Direction facing) {
        Direction right = right(facing);
        BlockPos start = pos;
        while (sameRowLoaded(level, start.relative(right.getOpposite()), facing)) start = start.relative(right.getOpposite());
        resolveRun(level, start, facing);
    }

    private static boolean sameRowLoaded(Level level, BlockPos p, Direction facing) { return level.isLoaded(p) && sameRow(level, p, facing); }

    /**
     * Work out the whole run of band from its left end. Neighbouring booths and gates share one unbroken run of blocks, so each cell is given to its
     * own lane: the one directly below it, else the booth (its reader and cabin) directly below it, else the nearest cell that has one (a lane's own
     * cells win a tie, so the column beyond a gate stays with that gate). Each lane's stretch is then its own sign, cut every {@link #MAX_SPAN} cells.
     */
    private static void resolveRun(Level level, BlockPos start, Direction facing) {
        Direction right = right(facing);
        List<BlockPos> cells = new ArrayList<>();
        for (BlockPos c = start; sameRowLoaded(level, c, facing); c = c.relative(right)) cells.add(c);
        int n = cells.size();
        if (n == 0) return;

        Map<BlockPos, BlockEntityGateReader> readers = new LinkedHashMap<>();
        for (int i = 0; i < n; i += SEARCH_RADIUS) for (BlockEntityGateReader r : ReaderIndex.near(level, cells.get(i), SEARCH_RADIUS)) readers.put(r.getBlockPos(), r);
        for (BlockEntityGateReader r : ReaderIndex.near(level, cells.get(n - 1), SEARCH_RADIUS)) readers.put(r.getBlockPos(), r);
        List<OverheadLink.Candidate> candidates = new ArrayList<>();
        Map<String, BlockEntityGateReader> byId = new HashMap<>();
        for (BlockEntityGateReader r : readers.values()) {
            OverheadLink.Candidate c = r.overheadCandidate();
            candidates.add(c);
            byId.put(c.id(), r);
        }

        BlockEntityGateReader[] direct = new BlockEntityGateReader[n], cabin = new BlockEntityGateReader[n];
        OverheadLink.Result[] results = new OverheadLink.Result[n];
        for (int i = 0; i < n; i++) {
            BlockPos c = cells.get(i);
            // the band faces the passengers, i.e. against the lane's direction of travel, exactly like an overhead display's screen
            results[i] = OverheadLink.resolve(c.getX(), c.getY(), c.getZ(), facing.getStepX(), facing.getStepZ(), candidates);
            if (results[i].kind() == OverheadLink.Kind.LINKED) direct[i] = byId.get(results[i].id());
            else cabin[i] = under(c, facing, readers.values());
        }

        BlockEntityGateReader[] owner = new BlockEntityGateReader[n];
        for (int i = 0; i < n; i++) {
            owner[i] = direct[i] != null ? direct[i] : cabin[i];
            for (int d = 1; owner[i] == null && d < n; d++) {
                int l = i - d, h = i + d;
                BlockEntityGateReader before = l < 0 ? null : direct[l] != null ? direct[l] : cabin[l];
                BlockEntityGateReader after = h >= n ? null : direct[h] != null ? direct[h] : cabin[h];
                if (before != null && after != null) owner[i] = direct[l] == null && direct[h] != null ? after : before;
                else owner[i] = before != null ? before : after;
            }
        }

        for (int from = 0; from < n; ) {
            int to = from + 1;
            while (to < n && to - from < MAX_SPAN && owner[to] == owner[from]) to++;
            BlockEntityGateReader reader = owner[from];
            Sign sign = new Sign();
            sign.lead = true;
            sign.span = to - from;
            if (reader != null) {
                for (int i = from; i < to && sign.gate < 0; i++) if (direct[i] == reader) sign.gate = i - from;
                sign.state = reader.boothSignState();
                sign.look = reader.displayLook();
                sign.info = reader.overheadInfo();
                sign.title = reader.boothTitle();
                sign.staffed = reader.getBlockState().getValue(BlockGateReader.STAFFED);
            } else {
                for (int i = from; i < to; i++) {
                    if (results[i].kind() == OverheadLink.Kind.UNLINKED) continue;
                    sign.state = results[i].state(OverheadState.FAULT);
                    break;
                }
            }
            for (int i = from; i < to; i++) {
                if (level.getBlockEntity(cells.get(i)) instanceof BlockEntityBoothFascia be)
                    be.apply(level, i == from ? sign : new Sign(), reader == null ? null : reader.getBlockPos());
            }
            from = to;
        }
    }

    /** The booth or lane reader standing directly below a cell the lane's doors do not cover: the reader's own column, and a booth's cabin beside it. */
    private static BlockEntityGateReader under(BlockPos cell, Direction facing, Iterable<BlockEntityGateReader> readers) {
        for (BlockEntityGateReader r : readers) {
            BlockPos at = r.getBlockPos();
            BlockState rs = r.getBlockState();
            int height = cell.getY() - at.getY();
            if (height < OverheadLink.MIN_ABOVE_FLOOR || height > OverheadLink.MAX_ABOVE_FLOOR) continue;
            if (rs.getValue(BlockGateReader.FACING) != facing.getOpposite()) continue;
            boolean staffed = rs.getValue(BlockGateReader.STAFFED);
            BlockPos away = BlockBoothDesk.deskPos(at, rs).subtract(at);
            int width = staffed ? -CheckpointPlan.BOOTH_FAR : 1;
            for (int j = 0; j < width; j++) if (cell.getX() == at.getX() + away.getX() * j && cell.getZ() == at.getZ() + away.getZ() * j) return r;
        }
        return null;
    }

    /** What one cell shows: a lead carries its stretch's sign, every other cell the empty default. */
    private static final class Sign {
        boolean lead;
        int span = 1;
        OverheadState state = OverheadState.UNLINKED;
        Look look;
        OverheadInfo info = OverheadInfo.NONE;
        int gate = -1;
        String title = "";
        boolean staffed = true;
    }

    private void apply(Level level, Sign s, BlockPos reader) {
        linkedReader = reader;
        if (s.lead == lead && s.span == span && s.state == state && Objects.equals(s.look, look) && s.info.equals(info) && s.gate == gate && s.title.equals(title) && s.staffed == staffed) return;
        lead = s.lead;
        span = s.span;
        state = s.state;
        look = s.look;
        info = s.info;
        gate = s.gate;
        title = s.title;
        staffed = s.staffed;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** The sign is drawn across the whole row from its left-most block. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(MAX_SPAN, 1.0, MAX_SPAN);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        t.putBoolean("lead", lead);
        t.putInt("span", span);
        t.putInt("gate", gate);
        t.putBoolean("staffed", staffed);
        if (!title.isEmpty()) t.putString("title", title);
        BlockEntityCheckpointDisplay.writeSign(t, state, look, info);
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) handleUpdateTag(tag);
    }

    @Override
    public void handleUpdateTag(CompoundTag t) {
        lead = t.getBoolean("lead");
        span = Math.max(1, Math.min(MAX_SPAN, t.getInt("span")));
        staffed = !t.contains("staffed") || t.getBoolean("staffed");
        gate = t.contains("gate") ? Math.max(-1, Math.min(MAX_SPAN - 1, t.getInt("gate"))) : -1;
        String tt = t.getString("title");
        title = tt.length() > io.github.alexpitcher.borderlink.core.booth.BoothSettings.MAX_TITLE ? tt.substring(0, io.github.alexpitcher.borderlink.core.booth.BoothSettings.MAX_TITLE) : tt;
        state = BlockEntityCheckpointDisplay.readState(t);
        look = BlockEntityCheckpointDisplay.readLook(t);
        info = BlockEntityCheckpointDisplay.readInfo(t);
    }
}
