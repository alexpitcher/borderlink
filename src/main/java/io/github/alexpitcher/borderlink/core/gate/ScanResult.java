package io.github.alexpitcher.borderlink.core.gate;

import io.github.alexpitcher.borderlink.core.policy.Decision;

public record ScanResult(Kind kind, Decision refusal) {
    public enum Kind {
        /** Document read OK, entry door opening for this passenger. */
        ACCEPTED,
        /** Refused at the reader; no door opens. */
        REFUSED,
        /** Another passenger is being processed (or the chamber is occupied). Nothing changed. */
        BUSY,
        /** This same player already has the transaction in progress. Nothing changed. */
        IN_PROGRESS,
        OUT_OF_SERVICE
    }

    static ScanResult of(Kind kind) { return new ScanResult(kind, null); }
}
