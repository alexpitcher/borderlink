package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.security.AlarmBoard;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * The state a red-flashing security device shows its clients (#65): when its red window began and ends (server game times, 0 = idle), how long one flash cycle is
 * and whether it is steady. The flash phase is derived from the server's activation time ({@link AlarmPhase}), so every device of the same incident flashes in step
 * and a client that arrives mid-incident is right at once. It is sent only when one of these values changes (an incident starting or ending), never per flash or per tick,
 * and carries no binding, target or identifier.
 */
public abstract class BlockEntitySecurityVisual extends BlockEntitySecurityDevice {

    private long redFrom, redUntil;
    private int periodTicks = 20;
    private boolean steady;
    private final AlarmPhase phase = new AlarmPhase();

    protected BlockEntitySecurityVisual(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }

    /** The block's {@code active} property (set while the incident output runs; the redstone output). */
    protected abstract BooleanProperty activeProperty();

    public long redUntil() { return redUntil; }

    public int periodTicks() { return periodTicks; }

    public boolean steady() { return steady; }

    /** Client: is the lens/diffuser red at this game time? */
    public boolean red(long gameTime) { return gameTime < redUntil; }

    /** Client: bright half of the flash cycle, counted from the server's activation time (always bright when steady). */
    public boolean bright(float clockNow) { return steady || GateLed.flash(phase.ticks(clockNow), periodTicks) >= 1F; }

    /** Server, every other tick: recompute and sync only on change. @return the output this device is showing */
    protected final AlarmBoard.Output updateVisual(ServerLevel sl, BlockState state) {
        AlarmBoard.Output o = output(sl, sl.getGameTime());
        long until = o.visual() ? o.visualUntil() : 0, from = o.visual() ? o.visualFrom() : 0;
        int period = (int) Math.max(10, Math.min(40, Math.round(20.0 / BorderLinkConfig.securityFlashHz())));
        boolean steadyNow = BorderLinkConfig.securitySteadyRed();
        if (until != redUntil || from != redFrom || period != periodTicks || steadyNow != steady) {
            redUntil = until;
            redFrom = from;
            periodTicks = period;
            steady = steadyNow;
            sl.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        boolean active = o.visual() || o.audible();
        if (state.getValue(activeProperty()) != active) sl.setBlock(worldPosition, state.setValue(activeProperty(), active), Block.UPDATE_ALL);
        return o;
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        t.putLong("red_until", redUntil);
        t.putLong("red_from", redFrom);
        t.putInt("period", periodTicks);
        t.putBoolean("steady", steady);
        return t;   // no binding, no target, no identifiers: nothing here identifies a lane, a passenger or a document
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) { handleUpdateTag(pkt.getTag()); }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        redUntil = tag.getLong("red_until");
        redFrom = tag.getLong("red_from");
        periodTicks = tag.getInt("period") == 0 ? 20 : tag.getInt("period");
        steady = tag.getBoolean("steady");
        phase.sync(redFrom, level == null ? redFrom : level.getGameTime(), io.github.alexpitcher.borderlink.client.AnimationClock.now(0));
    }

    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() { return new net.minecraft.world.phys.AABB(worldPosition); }
}
