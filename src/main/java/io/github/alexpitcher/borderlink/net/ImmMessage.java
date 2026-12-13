package io.github.alexpitcher.borderlink.net;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Server to client for the immigration screens. {@code body} is what {@code ImmApi} produced (a view, a preview or an acknowledgement).
 * OPEN_ADMIN / OPEN_KIOSK show the matching screen with the first view; CLOSE means the server ended the session ({@code body.key} says why).
 */
public record ImmMessage(Kind kind, CompoundTag body) {

    public enum Kind { OPEN_ADMIN, OPEN_KIOSK, VIEW, PREVIEW, ACK, CLOSE }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(kind.ordinal());
        b.writeNbt(body);
    }

    public static ImmMessage read(FriendlyByteBuf b) {
        int k = b.readVarInt();
        if (k < 0 || k >= Kind.values().length) throw new IllegalArgumentException("bad kind " + k);
        CompoundTag t = b.readNbt();
        return new ImmMessage(Kind.values()[k], t == null ? new CompoundTag() : t);
    }
}
