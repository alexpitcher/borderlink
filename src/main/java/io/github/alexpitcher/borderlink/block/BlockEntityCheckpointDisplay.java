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
 * An overhead lane indicator. It stores nothing: every few ticks the server looks at which lane's cells stand directly below it
 * ({@link OverheadLink}) and mirrors that lane's real controller state ({@link BlockEntityGateReader#overheadState()}) to clients.
 * If it is not clearly above exactly one lane that faces it correctly, it shows an explicit "unavailable" state; it never binds to a
 * neighbouring lane, so copying, pasting or breaking blocks can never leave it pointing at the wrong one.
 *
 * <p>Only the coarse public state and the governing country's presentation are synchronised: no player, passport, refusal reason or
 * transaction detail ever reaches a display.
 */
public final class BlockEntityCheckpointDisplay extends BlockEntity {

    /** How often the link and state are re-evaluated, in ticks. Cheap: one comparison of a few cached values per lane in range. */
    public static final int REFRESH_TICKS = 5;
    private static final int SEARCH_RADIUS = 10;

    private OverheadState state = OverheadState.UNLINKED;
    private Look look;
    private String linkReason = "";
    private OverheadInfo info = OverheadInfo.NONE;

    public BlockEntityCheckpointDisplay(BlockPos pos, BlockState blockState) {
        super(BlockEntityTypes.CHECKPOINT_DISPLAY.get(), pos, blockState);
    }

    public OverheadState state() { return state; }

    /** The governing authority's presentation for a linked lane, else null (neutral display in the default languages). */
    public Look look() { return look; }

    /** Passport category and lane number of the linked lane (NONE when unlinked: a stale or ambiguous link never shows another lane's). */
    public OverheadInfo info() { return info; }

    /** Installer-facing note for an unlinked/ambiguous display (server side only; not synchronised). */
    public String linkReason() { return linkReason; }

    /** The panel is wider than its block (8 units each side): keep it rendered while only that part is on screen. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(2.0, 0.1, 2.0);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState bs, BlockEntityCheckpointDisplay be) {
        if (level.getGameTime() % REFRESH_TICKS != Math.floorMod(pos.asLong(), REFRESH_TICKS)) return; // spread displays over the ticks
        be.refresh(level, pos, bs.getValue(BlockCheckpointDisplay.FACING));
    }

    /** Re-evaluate link and state now (the tick does this periodically; tests call it directly). */
    public void refresh(Level level, BlockPos pos, Direction travel) {
        List<BlockEntityGateReader> readers = ReaderIndex.near(level, pos, SEARCH_RADIUS);
        List<OverheadLink.Candidate> candidates = new ArrayList<>();
        for (BlockEntityGateReader r : readers) candidates.add(r.overheadCandidate());
        // the screen faces the approach, i.e. opposite to the direction of travel the placement records
        OverheadLink.Result res = OverheadLink.resolve(pos.getX(), pos.getY(), pos.getZ(), -travel.getStepX(), -travel.getStepZ(), candidates);
        OverheadState next;
        Look nextLook = null;
        OverheadInfo nextInfo = OverheadInfo.NONE;
        if (res.kind() == OverheadLink.Kind.LINKED) {
            BlockEntityGateReader reader = null;
            for (BlockEntityGateReader r : readers) if (r.overheadCandidate().id().equals(res.id())) reader = r;
            next = reader == null ? OverheadState.FAULT : reader.overheadState();
            nextLook = reader == null ? null : reader.displayLook();
            nextInfo = reader == null ? OverheadInfo.NONE : reader.overheadInfo();
            if (reader != null) fitToLane(level, pos, spanForLane(reader.getBlockState().getValue(BlockGateReader.WIDTH)));
        } else {
            next = res.state(OverheadState.FAULT);
        }
        linkReason = res.reason();
        if (next != state || !Objects.equals(nextLook, look) || !nextInfo.equals(info)) {
            state = next;
            look = nextLook;
            info = nextInfo;
            level.sendBlockUpdated(pos, getBlockState(), getBlockState(), 3);
        }
    }

    /** Panel width in columns for a lane of {@code doorsPerLine} doors per line: one door + reader fills two columns, two doors + reader three. */
    public static int spanForLane(int doorsPerLine) {
        return Math.min(io.github.alexpitcher.borderlink.client.OverheadGeometry.MAX_SPAN, doorsPerLine + 1);
    }

    private void fitToLane(Level level, BlockPos pos, int span) {
        BlockState bs = getBlockState();
        // Fit the widest safe panel, rather than expanding into another lane's sign.
        Direction facing = bs.getValue(BlockCheckpointDisplay.FACING);
        while (span > 1 && BlockCheckpointDisplay.overlaps(level, pos, facing, span)) span--;
        if (!BlockCheckpointDisplay.overlaps(level, pos, facing, span) && bs.getValue(BlockCheckpointDisplay.SPAN) != span)
            level.setBlock(pos, bs.setValue(BlockCheckpointDisplay.SPAN, span), 3);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        writeSign(t, state, look, info);
        return t;
    }

    /** The public sign data every lane sign synchronises (this display, a booth's sign band): state, governing look, category and lane label. */
    public static void writeSign(CompoundTag t, OverheadState state, Look look, OverheadInfo info) {
        t.putString("state", state.name());
        if (look != null) t.put("look", LookNbt.write(look));
        if (info.category() != OverheadInfo.Category.NONE) t.putString("cat", info.category().name());
        if (info.eligible() != null) t.put("cat_look", LookNbt.write(info.eligible()));
        if (!info.lane().isEmpty()) t.putString("lane", info.lane());
    }

    public static OverheadState readState(CompoundTag t) {
        try {
            return OverheadState.valueOf(t.getString("state"));
        } catch (IllegalArgumentException unreadable) {
            return OverheadState.UNLINKED;
        }
    }

    public static Look readLook(CompoundTag t) { return t.contains("look") ? LookNbt.read(t.getCompound("look")) : null; }

    public static OverheadInfo readInfo(CompoundTag t) {
        OverheadInfo.Category cat;
        try { cat = t.contains("cat") ? OverheadInfo.Category.valueOf(t.getString("cat")) : OverheadInfo.Category.NONE; } catch (IllegalArgumentException unreadable) { cat = OverheadInfo.Category.NONE; }
        String lane = OverheadInfo.cleanLabel(t.getString("lane"));
        return new OverheadInfo(cat, t.contains("cat_look") ? LookNbt.read(t.getCompound("cat_look")) : null, lane == null ? "" : lane);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) handleUpdateTag(tag);
    }

    @Override
    public void handleUpdateTag(CompoundTag t) {
        state = readState(t);
        look = readLook(t);
        info = readInfo(t);
    }
}
