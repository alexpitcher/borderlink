package io.github.alexpitcher.borderlink.net;

import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot;
import io.github.alexpitcher.borderlink.core.dashboard.Reply;
import net.minecraft.network.FriendlyByteBuf;

import java.util.Optional;

/**
 * Server to client: show or refresh the dashboard, or close it.
 *
 * @param kind     OPEN (show the screen), UPDATE (new snapshot for the open screen) or CLOSE (the server ended the session)
 * @param snapshot present for OPEN and UPDATE
 * @param reply    the outcome of the request this answers, when it answers one
 * @param focus    OPEN only: a gate reader position whose setup screen the client opens straight away (the admin right-clicked that gate)
 */
public record DashboardMessage(Kind kind, Optional<DashboardSnapshot> snapshot, Optional<Reply> reply, Optional<net.minecraft.core.BlockPos> focus) {

    public DashboardMessage(Kind kind, Optional<DashboardSnapshot> snapshot, Optional<Reply> reply) {
        this(kind, snapshot, reply, Optional.empty());
    }

    public enum Kind { OPEN, UPDATE, CLOSE }

    public void write(FriendlyByteBuf b) {
        b.writeEnum(kind);
        b.writeBoolean(snapshot.isPresent());
        snapshot.ifPresent(s -> DashboardCodec.writeSnapshot(b, s));
        b.writeBoolean(reply.isPresent());
        reply.ifPresent(r -> DashboardCodec.writeReply(b, r));
        b.writeBoolean(focus.isPresent());
        focus.ifPresent(b::writeBlockPos);
    }

    public static DashboardMessage read(FriendlyByteBuf b) {
        Kind kind = b.readEnum(Kind.class);
        Optional<DashboardSnapshot> s = b.readBoolean() ? Optional.of(DashboardCodec.readSnapshot(b)) : Optional.empty();
        Optional<Reply> r = b.readBoolean() ? Optional.of(DashboardCodec.readReply(b)) : Optional.empty();
        Optional<net.minecraft.core.BlockPos> f = b.readBoolean() ? Optional.of(b.readBlockPos()) : Optional.empty();
        return new DashboardMessage(kind, s, r, f);
    }
}
