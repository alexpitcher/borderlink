package io.github.alexpitcher.borderlink.net;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Server to client: the passenger-information cancellations passenger displays should show, as the server holds them. Replaces the client's copy
 * whole every time (never a delta), so a lost or repeated message cannot leave a stale entry.
 */
public record CancelSyncMessage(CompoundTag body) {

    public void write(FriendlyByteBuf b) { b.writeNbt(body); }

    public static CancelSyncMessage read(FriendlyByteBuf b) {
        CompoundTag t = b.readNbt();
        return new CancelSyncMessage(t == null ? new CompoundTag() : t);
    }
}
