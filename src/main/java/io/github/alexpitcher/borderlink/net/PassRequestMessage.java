package io.github.alexpitcher.borderlink.net;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Client to server: one operation of the passport booklet or the self-service kiosk. The server believes none of it beyond what it
 * names: who is asking, where they stand and which document they own are all decided server side (see {@code PassengerSessions}).
 */
public record PassRequestMessage(String op, CompoundTag args) {

    public static final int MAX_OP = 32;

    public void write(FriendlyByteBuf b) {
        b.writeUtf(op, MAX_OP);
        b.writeNbt(args);
    }

    public static PassRequestMessage read(FriendlyByteBuf b) {
        String op = b.readUtf(MAX_OP);
        CompoundTag t = b.readNbt();
        return new PassRequestMessage(op, t == null ? new CompoundTag() : t);
    }
}
