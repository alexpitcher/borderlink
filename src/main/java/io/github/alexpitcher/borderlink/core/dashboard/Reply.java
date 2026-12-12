package io.github.alexpitcher.borderlink.core.dashboard;

import java.util.List;

/**
 * The server's answer to a {@link Request}: whether it worked, and a language key for the status line (the client
 * translates it, so the server never needs to know the player's language).
 */
public record Reply(boolean ok, String key, List<String> args) {
    public Reply { args = List.copyOf(args); }

    public static Reply ok(String key, String... args) { return new Reply(true, key, List.of(args)); }

    public static Reply fail(String key, String... args) { return new Reply(false, key, List.of(args)); }
}
