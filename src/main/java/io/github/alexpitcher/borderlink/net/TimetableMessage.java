package io.github.alexpitcher.borderlink.net;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** Server to client for the Railway Services screen. OPEN shows it with the first view; ACK answers a cancel or reinstate; CLOSE means the server ended the session. */
public record TimetableMessage(Kind kind, CompoundTag body) {

    public enum Kind { OPEN, VIEW, ACK, CLOSE }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(kind.ordinal());
        b.writeNbt(body);
    }

    public static TimetableMessage read(FriendlyByteBuf b) {
        int k = b.readVarInt();
        if (k < 0 || k >= Kind.values().length) throw new IllegalArgumentException("bad kind " + k);
        CompoundTag t = b.readNbt();
        return new TimetableMessage(Kind.values()[k], t == null ? new CompoundTag() : t);
    }
}
