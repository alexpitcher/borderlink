package io.github.alexpitcher.borderlink.net;

import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import net.minecraft.network.FriendlyByteBuf;

import java.util.Optional;

/**
 * Server to client for the Border Management System.
 *
 * @param kind     OPEN (show the screen), RESPONSE (an answer to a request of the open screen) or CLOSE (the server ended the session; {@code response} then holds an
 *                 {@link BmsResponse.Ack} saying why)
 */
public record BmsMessage(Kind kind, Optional<BmsResponse> response) {

    public enum Kind { OPEN, RESPONSE, CLOSE }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(kind.ordinal());
        b.writeBoolean(response.isPresent());
        response.ifPresent(r -> BmsCodec.writeResponse(b, r));
    }

    public static BmsMessage read(FriendlyByteBuf b) {
        int k = b.readVarInt();
        if (k < 0 || k >= Kind.values().length) throw new IllegalArgumentException("bad kind " + k);
        return new BmsMessage(Kind.values()[k], b.readBoolean() ? Optional.of(BmsCodec.readResponse(b)) : Optional.empty());
    }
}
