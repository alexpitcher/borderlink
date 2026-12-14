package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.security.AlarmBoard;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;

/**
 * The state a security light shows its clients: when its red window ends (a game time, 0 = idle), how long one flash cycle is and whether it is steady.
 * Clients derive the flash phase from the shared game time, so every light in a zone flashes together and a client that arrives mid-incident shows the right
 * thing straight away; this is sent only when one of the three values changes (an incident starting or ending), never per flash or per tick.
 */
public final class BlockEntitySecurityLight extends BlockEntitySecurityDevice {

    private long redUntil;
    private int periodTicks = 20;
    private boolean steady;

    public BlockEntitySecurityLight(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.SECURITY_LIGHT.get(), pos, state);
    }

    @Override
    protected String equipmentType() { return BuiltinEquipmentTypes.SECURITY_LIGHT; }

    public long redUntil() { return redUntil; }

    public int periodTicks() { return periodTicks; }

    public boolean steady() { return steady; }

    /** Client: is the diffuser red at this game time? */
    public boolean red(long gameTime) { return gameTime < redUntil; }

    /** Client: bright half of the flash cycle on the client animation clock (always bright when steady). */
    public boolean bright(float clockTicks) { return steady || io.github.alexpitcher.borderlink.block.GateLed.flash(clockTicks, periodTicks) >= 1F; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BlockEntitySecurityLight be) {
        if (!(level instanceof ServerLevel sl)) return;
        be.ensureIdentity(sl);
        if (sl.getGameTime() % 2 != Math.floorMod(pos.asLong(), 2)) return;   // spread over two ticks
        be.update(sl, state);
    }

    private void update(ServerLevel sl, BlockState state) {
        AlarmBoard.Output o = output(sl, sl.getGameTime());
        long until = o.visual() ? o.visualUntil() : 0;
        int period = (int) Math.max(10, Math.min(40, Math.round(20.0 / BorderLinkConfig.securityFlashHz())));
        boolean steadyNow = BorderLinkConfig.securitySteadyRed();
        if (until != redUntil || period != periodTicks || steadyNow != steady) {
            redUntil = until;
            periodTicks = period;
            steady = steadyNow;
            sl.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        boolean active = o.visual();
        if (state.getValue(BlockSecurityCeilingLight.ACTIVE) != active) sl.setBlock(worldPosition, state.setValue(BlockSecurityCeilingLight.ACTIVE, active), Block.UPDATE_ALL);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        t.putLong("red_until", redUntil);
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
        periodTicks = tag.getInt("period") == 0 ? 20 : tag.getInt("period");
        steady = tag.getBoolean("steady");
    }

    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() { return new net.minecraft.world.phys.AABB(worldPosition); }
}
