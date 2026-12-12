package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.server.level.ServerLevel;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class BlockEntityPassportKiosk extends BlockEntity {
    /** A hand-bound issuing country (command). Empty means "the country this kiosk stands in", derived from the territory map. */
    private String countryId = "";
    private UUID equipmentId;

    public BlockEntityPassportKiosk(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.PASSPORT_KIOSK.get(), pos, state);
    }

    /** The hand-bound country, or empty if this kiosk follows the territory map. */
    public String countryId() { return countryId; }

    public void bind(String id) {
        countryId = id == null ? "" : id;
        setChanged();
    }

    public UUID equipmentId() { return equipmentId; }

    /** The registry assignment for this kiosk (registering it first if needed). */
    public Assignment assignment(ServerLevel sl) {
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        Equipment e = EquipmentSync.register(sl, equipmentId, BuiltinEquipmentTypes.KIOSK, worldPosition);
        if (!e.id().equals(equipmentId)) {
            equipmentId = e.id();
            setChanged();
        }
        return BorderLinkServices.equipmentTypes().assign(data.territory().map(), e, id -> data.definitions().country(id).isPresent());
    }

    /** The country this kiosk issues for: a hand binding if set, else the country it stands in; empty if neither. */
    public String effectiveCountryId(ServerLevel sl) {
        if (!countryId.isEmpty()) return countryId;
        return assignment(sl) instanceof Assignment.Home h ? h.country() : "";
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl && sl.getServer() != null && sl.getServer().overworld() != null) {
            try {
                assignment(sl);   // registers so the dashboard lists it even before anyone uses it
            } catch (RuntimeException e) {
                // Registration is retried on first use; never let it break chunk loading.
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("country", countryId);
        if (equipmentId != null) tag.putUUID("equipment", equipmentId);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        countryId = tag.getString("country");
        equipmentId = tag.hasUUID("equipment") ? tag.getUUID("equipment") : null;
    }
}
