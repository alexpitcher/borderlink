package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.core.gate.OverheadInfo;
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

import java.util.Objects;

/**
 * A booth's header sign. Every refresh the block works out the row of header blocks it belongs to (the same facing, side by side) and, if it is the
 * row's left-most block as the passengers see it, the lane of the booth desk below the row; that lane's public state, governing look and lane
 * number are synchronised to clients, which draw the sign across the whole row. Public presentation only: nothing about a passenger or a decision.
 */
public final class BlockEntityBoothFascia extends BlockEntity {

    public static final int REFRESH_TICKS = 10;
    /** The longest row a single sign spans. */
    public static final int MAX_SPAN = 6;
    /** How far below the band the booth's counter row is. */
    private static final int COUNTER_BELOW = 2;

    private boolean lead;
    private int span = 1;
    private OverheadState state = OverheadState.UNLINKED;
    private Look look;
    private String lane = "";
    /** Which cell of the row stands over the gate's entry door (-1: none), so the lane's state is shown over the gate itself. */
    private int gate = -1;

    public BlockEntityBoothFascia(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.BOOTH_FASCIA.get(), pos, state);
    }

    public boolean lead() { return lead; }
    public int span() { return span; }
    public OverheadState state() { return state; }
    public Look look() { return look; }
    public String lane() { return lane; }
    public int gate() { return gate; }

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

    /** Re-evaluate the row and its lane now (the tick does this periodically). */
    public void refresh(Level level, BlockPos pos, Direction facing) {
        Direction right = right(facing);
        boolean nextLead = !sameRow(level, pos.relative(right.getOpposite()), facing);
        int nextSpan = 1;
        while (nextSpan < MAX_SPAN && sameRow(level, pos.relative(right, nextSpan), facing)) nextSpan++;
        OverheadState nextState = OverheadState.UNLINKED;
        Look nextLook = null;
        String nextLane = "";
        int nextGate = -1;
        if (nextLead) {
            for (int i = 0; i < nextSpan && nextGate < 0; i++) if (level.getBlockState(pos.relative(right, i).below(COUNTER_BELOW)).getBlock() instanceof BlockGateDoor) nextGate = i;
            BlockEntityGateReader reader = null;
            for (int i = 0; i < nextSpan && reader == null; i++) {
                BlockPos below = pos.relative(right, i).below(COUNTER_BELOW);
                if (level.getBlockEntity(below) instanceof BlockEntityBoothDesk desk) reader = desk.reader();
                else if (level.getBlockEntity(below) instanceof BlockEntityGateReader r) reader = r;
            }
            if (reader != null) {
                nextState = reader.overheadState();
                nextLook = reader.displayLook();
                OverheadInfo info = reader.overheadInfo();
                nextLane = info.lane();
            }
        }
        if (nextLead != lead || nextSpan != span || nextState != state || !Objects.equals(nextLook, look) || !nextLane.equals(lane) || nextGate != gate) {
            lead = nextLead;
            span = nextSpan;
            state = nextState;
            look = nextLook;
            lane = nextLane;
            gate = nextGate;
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
        t.putString("state", state.name());
        if (look != null) t.put("look", LookNbt.write(look));
        if (!lane.isEmpty()) t.putString("lane", lane);
        t.putInt("gate", gate);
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
        try { state = OverheadState.valueOf(t.getString("state")); } catch (IllegalArgumentException unreadable) { state = OverheadState.UNLINKED; }
        look = t.contains("look") ? LookNbt.read(t.getCompound("look")) : null;
        String l = OverheadInfo.cleanLabel(t.getString("lane"));
        lane = l == null ? "" : l;
        gate = t.contains("gate") ? Math.max(-1, Math.min(MAX_SPAN - 1, t.getInt("gate"))) : -1;
    }
}
