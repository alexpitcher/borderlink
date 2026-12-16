package io.github.alexpitcher.borderlink.net;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** Client to server: one operation of the open Railway Services screen. The server believes none of it beyond what it names (see {@code TimetableApi}). */
public record TimetableRequestMessage(String op, CompoundTag args) {

    public static final int MAX_OP = 32;

    public void write(FriendlyByteBuf b) {
        b.writeUtf(op, MAX_OP);
        b.writeNbt(args);
    }

    public static TimetableRequestMessage read(FriendlyByteBuf b) {
        String op = b.readUtf(MAX_OP);
        CompoundTag t = b.readNbt();
        return new TimetableRequestMessage(op, t == null ? new CompoundTag() : t);
    }
}
