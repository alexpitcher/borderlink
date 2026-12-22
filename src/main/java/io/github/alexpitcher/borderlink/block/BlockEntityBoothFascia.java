package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.core.gate.OverheadInfo;
import io.github.alexpitcher.borderlink.core.gate.OverheadLink;
import io.github.alexpitcher.borderlink.core.gate.OverheadState;
import io.github.alexpitcher.borderlink.core.model.Look;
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
import java.util.List;
import java.util.Objects;

/**
 * A booth's sign band: a lane sign like the overhead display, with the same data and the same link. Every refresh the block works out the row of
 * band blocks it belongs to (same facing, side by side); the row's left-most block (as the passengers see it) links to a lane exactly as an
 * overhead display does ({@link OverheadLink}: the one lane directly below one of the row's cells, read from the side the passengers come from)
 * and synchronises that lane's public state, governing look and {@link OverheadInfo} (category and lane label), plus which cell stands over the
 * lane, to clients. The client draws it across the row with the shared {@code SignFace}. Public presentation only.
 */
public final class BlockEntityBoothFascia extends BlockEntity {

    /** Often enough that the sign changes with the stamp and the gate's lights, not a moment after them. */
    public static final int REFRESH_TICKS = 2;
    /** The longest row a single sign spans. A longer run of fascia is one sign per twelve cells; cells past the first are read as part of it, not drawn black (#261). */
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
    /** The gate reader this row is linked to, server side only (never synced): the brush opens its dashboard on the title (#261). */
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
        be.refresh(level, pos, bs.getValue(BlockBoothFascia.FACING));
    }

    /** Re-evaluate the row, its link and its lane's state now (the tick does this periodically; tests call it directly). */
    public void refresh(Level level, BlockPos pos, Direction facing) {
        Direction right = right(facing);
        boolean nextLead = !sameRow(level, pos.relative(right.getOpposite()), facing);
        int nextSpan = 1;
        while (nextSpan < MAX_SPAN && sameRow(level, pos.relative(right, nextSpan), facing)) nextSpan++;
        OverheadState nextState = OverheadState.UNLINKED;
        Look nextLook = null;
        OverheadInfo nextInfo = OverheadInfo.NONE;
        int nextGate = -1;
        boolean nextStaffed = true;
        String nextTitle = "";
        BlockPos nextReader = null;
        if (nextLead) {
            List<BlockEntityGateReader> readers = ReaderIndex.near(level, pos, SEARCH_RADIUS);
            List<OverheadLink.Candidate> candidates = new ArrayList<>();
            for (BlockEntityGateReader r : readers) candidates.add(r.overheadCandidate());
            OverheadLink.Result best = null;
            for (int i = 0; i < nextSpan; i++) {
                BlockPos c = pos.relative(right, i);
                // the band faces the passengers, i.e. against the lane's direction of travel, exactly like an overhead display's screen
                OverheadLink.Result res = OverheadLink.resolve(c.getX(), c.getY(), c.getZ(), facing.getStepX(), facing.getStepZ(), candidates);
                if (res.kind() == OverheadLink.Kind.LINKED) { best = res; nextGate = i; break; }
                if (res.kind() != OverheadLink.Kind.UNLINKED && best == null) best = res;
            }
            if (best != null && best.kind() == OverheadLink.Kind.LINKED) {
                BlockEntityGateReader reader = null;
                for (BlockEntityGateReader r : readers) if (r.overheadCandidate().id().equals(best.id())) reader = r;
                nextState = reader == null ? OverheadState.FAULT : reader.boothSignState();
                nextLook = reader == null ? null : reader.displayLook();
                nextInfo = reader == null ? OverheadInfo.NONE : reader.overheadInfo();
                nextTitle = reader == null ? "" : reader.boothTitle();
                nextStaffed = reader == null || reader.getBlockState().getValue(BlockGateReader.STAFFED);
                nextReader = reader == null ? null : reader.getBlockPos();
            } else if (best != null) {
                nextState = best.state(OverheadState.FAULT);
            }
        }
        linkedReader = nextReader;
        if (nextLead != lead || nextSpan != span || nextState != state || !Objects.equals(nextLook, look) || !nextInfo.equals(info) || nextGate != gate || !nextTitle.equals(title) || nextStaffed != staffed) {
            lead = nextLead;
            span = nextSpan;
            state = nextState;
            look = nextLook;
            info = nextInfo;
            gate = nextGate;
            title = nextTitle;
            staffed = nextStaffed;
            level.sendBlockUpdated(pos, getBlockState(), getBlockState(), 3);
        }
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
