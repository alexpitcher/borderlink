package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.core.dashboard.TableMap;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Transient public geometry only. Never persist or accept a dashboard snapshot. */
public final class BlockEntityCountryAdmin extends BlockEntity {
    private int[] areas = new int[0];

    public BlockEntityCountryAdmin(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.COUNTRY_ADMIN.get(), pos, state);
    }

    public int[] areas() { return areas; }

    static void tick(Level level, BlockPos pos, BlockState state, BlockEntityCountryAdmin table) {
        if ((level.getGameTime() + pos.hashCode()) % 40 != 0) return;
        var data = BorderLinkData.get(level.getServer());
        var countries = data.definitions().countries();
        int[] next = TableMap.clip(pos.getX(), pos.getZ(), level.dimension().location().toString(),
                data.territory().map().asMap().values(), id -> {
                    var country = countries.get(id);
                    return country == null ? 0x888888 : country.colour();
                });
        if (Arrays.equals(next, table.areas)) return;
        table.areas = next;
        level.sendBlockUpdated(pos, state, state, 2);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("areas", areas);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet) {
        if (packet.getTag() != null) handleUpdateTag(packet.getTag());
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        areas = tag.getIntArray("areas");
    }
}
