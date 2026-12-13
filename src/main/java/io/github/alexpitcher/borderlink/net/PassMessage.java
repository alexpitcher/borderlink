package io.github.alexpitcher.borderlink.net;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Server to client for the booklet and the kiosk. {@code body} is what {@code PassengerApi} produced. OPEN_BOOK / OPEN_KIOSK show the
 * matching screen with its first view; ACK is the result of an action; CLOSE means the server ended the session ({@code body.key} says why).
 */
public record PassMessage(Kind kind, CompoundTag body) {

    public enum Kind { OPEN_BOOK, OPEN_KIOSK, VIEW, ACK, CLOSE }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(kind.ordinal());
        b.writeNbt(body);
    }

    public static PassMessage read(FriendlyByteBuf b) {
        int k = b.readVarInt();
        if (k < 0 || k >= Kind.values().length) throw new IllegalArgumentException("bad kind " + k);
        CompoundTag t = b.readNbt();
        return new PassMessage(Kind.values()[k], t == null ? new CompoundTag() : t);
    }
}
