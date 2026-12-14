package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.admin.EquipmentCopy;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import io.github.alexpitcher.borderlink.core.model.Look;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class BlockEntityPassportKiosk extends BlockEntity {
    /** A hand-bound issuing country (command). Empty means "the country this kiosk stands in", derived from the territory map. */
    private String countryId = "";
    private UUID equipmentId;
    /** The issuing country's presentation shown on the screen (null: not in service). Synced to clients. */
    private Look look;
    private long stampSeen = -1;

    public BlockEntityPassportKiosk(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.PASSPORT_KIOSK.get(), pos, state);
    }

    /** The hand-bound country, or empty if this kiosk follows the territory map. */
    public String countryId() { return countryId; }

    public void bind(String id) {
        countryId = id == null ? "" : id;
        stampSeen = -1;       // re-read the country on the next tick
        setChanged();
    }

    public UUID equipmentId() { return equipmentId; }

    /** The registry assignment for this kiosk (registering it first if needed). */
    public Assignment assignment(ServerLevel sl) {
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        var original = EquipmentCopy.originalOf(sl, equipmentId, worldPosition);
        Equipment e = EquipmentSync.register(sl, equipmentId, BuiltinEquipmentTypes.KIOSK, worldPosition);
        if (!e.id().equals(equipmentId)) {
            equipmentId = e.id();
            setChanged();
        }
        // a copy keeps a hand-set issuing country only where the original stands in the same country
        if (original.isPresent() && !countryId.isEmpty() && !EquipmentCopy.keepsHandBinding(data, original.get(), e)) bind("");
        return BorderLinkServices.equipmentTypes().assign(data.territory().map(), e, id -> data.definitions().country(id).isPresent());
    }

    /** The country this kiosk issues for: a hand binding if set, else the country it stands in; empty if neither. */
    public String effectiveCountryId(ServerLevel sl) {
        Assignment a = assignment(sl);   // always: it registers the kiosk's identity, which is how a copy is noticed
        if (!countryId.isEmpty()) return countryId;
        return a instanceof Assignment.Home h ? h.country() : "";
    }

    /**
     * Server tick (a few times a second): keep the screen in step with the territory map and the country's configuration. One
     * stamp comparison unless something changed; a changed country is sent to nearby clients.
     */
    public static void serverTick(Level level, BlockPos pos, BlockState state, BlockEntityPassportKiosk be) {
        if (!(level instanceof ServerLevel sl) || sl.getGameTime() % 10 != Math.floorMod(be.worldPosition.hashCode(), 10)) return;   // staggered so kiosks do not all check on the same tick
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        long stamp = data.territory().stamp();
        if (stamp == be.stampSeen) return;
        be.stampSeen = stamp;
        be.refreshLook(sl, data);
    }

    void refreshLook(ServerLevel sl, BorderLinkData data) {
        Look next = data.definitions().country(effectiveCountryId(sl)).map(Look::of).orElse(null);
        if (!Objects.equals(next, look)) {
            look = next;
            setChanged();
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    /** The issuing country's presentation, or null when this kiosk is not inside any country. */
    public Look displayLook() { return look; }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        if (look != null) t.put("look", LookNbt.write(look));
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public void onDataPacket(net.minecraft.network.Connection net, ClientboundBlockEntityDataPacket pkt) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag());
    }

    @Override
    public void handleUpdateTag(CompoundTag t) {
        look = t.contains("look") ? LookNbt.read(t.getCompound("look")) : null;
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
