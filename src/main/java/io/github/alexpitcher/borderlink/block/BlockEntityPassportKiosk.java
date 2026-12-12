package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class BlockEntityPassportKiosk extends BlockEntity {
    private String countryId = "";

    public BlockEntityPassportKiosk(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.PASSPORT_KIOSK.get(), pos, state);
    }

    public String countryId() { return countryId; }

    public void bind(String id) {
        countryId = id == null ? "" : id;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("country", countryId);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        countryId = tag.getString("country");
    }
}
