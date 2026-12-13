package io.github.alexpitcher.borderlink.net;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** Client to server: one operation of an open immigration screen. The server believes none of it beyond what it names (see {@code ImmApi}). */
public record ImmRequestMessage(String op, CompoundTag args) {

    public static final int MAX_OP = 32;

    public void write(FriendlyByteBuf b) {
        b.writeUtf(op, MAX_OP);
        b.writeNbt(args);
    }

    public static ImmRequestMessage read(FriendlyByteBuf b) {
        String op = b.readUtf(MAX_OP);
        CompoundTag t = b.readNbt();
        return new ImmRequestMessage(op, t == null ? new CompoundTag() : t);
    }
}
