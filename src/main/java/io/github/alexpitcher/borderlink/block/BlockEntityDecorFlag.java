package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.core.model.Look;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Objects;

/**
 * Decorative national flag. It is NOT equipment: nothing is registered, recorded or persisted. Every couple of seconds the server
 * looks up which country's territory the block stands in (the same territory map the gates use) and mirrors that country's Flag to
 * clients, so a flagpole is French in France and British in Britain, follows an edited territory, and shows a neutral cloth outside
 * every country. Copying or moving it needs no configuration.
 */
public final class BlockEntityDecorFlag extends BlockEntity {

    public static final int REFRESH_TICKS = 40;

    private Look look;

    public BlockEntityDecorFlag(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.DECOR_FLAG.get(), pos, state);
    }

    /** The flagstaff's cloth flies beyond its own block: keep it rendered while only that part is on screen. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        int extra = getBlockState().hasProperty(BlockDecorFlag.HEIGHT) ? getBlockState().getValue(BlockDecorFlag.HEIGHT) - 1 : 0;
        return new net.minecraft.world.phys.AABB(worldPosition).expandTowards(0, extra, 0).inflate(2.1, 0.3, 2.1);
    }

    /** The country whose territory this flag stands in, or null (neutral cloth). */
    public Look look() { return look; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BlockEntityDecorFlag be) {
        if (level instanceof ServerLevel sl && (sl.getGameTime() + Math.floorMod(pos.asLong(), REFRESH_TICKS)) % REFRESH_TICKS == 0) be.refresh(sl);
    }

    public void refresh(ServerLevel sl) {
        if (getBlockState().getBlock() instanceof BlockDecorFlag f && !f.isWall()) FlagStack.recount(sl, worldPosition);   // heal a stack that lost or was pasted without its pieces
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        Look next = data.territory().map().countryAt(EquipmentSync.dimensionOf(sl), worldPosition.getX(), worldPosition.getZ())
                .flatMap(id -> data.definitions().country(id)).map(Look::of).orElse(null);
        if (!Objects.equals(next, look)) {
            look = next;
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        if (look != null) t.put("look", LookNbt.write(look));
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag());
    }

    @Override
    public void handleUpdateTag(CompoundTag t) { look = t.contains("look") ? LookNbt.read(t.getCompound("look")) : null; }
}
