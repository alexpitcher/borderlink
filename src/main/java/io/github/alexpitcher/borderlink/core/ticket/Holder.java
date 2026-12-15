package io.github.alexpitcher.borderlink.core.ticket;

import java.util.UUID;

/** Who a ticket belongs to. Simulated passengers use the same rules as players (#176, #89) and are told apart only so a log can say which. */
public record Holder(Kind kind, UUID id) {

    public enum Kind { PLAYER, SIMULATED }

    public static Holder player(UUID id) {
        return new Holder(Kind.PLAYER, id);
    }

    public static Holder simulated(UUID id) {
        return new Holder(Kind.SIMULATED, id);
    }
}
