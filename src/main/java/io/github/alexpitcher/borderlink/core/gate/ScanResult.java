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
        OUT_OF_SERVICE,
        /** Chamber-scan lanes: the reader only works for the passenger standing in the chamber. Nothing changed. */
        NOT_IN_CHAMBER,
        /** Chamber-scan lanes: the passenger is in the chamber but the entry has not finished closing yet. Nothing changed. */
        NOT_READY
    }

    static ScanResult of(Kind kind) { return new ScanResult(kind, null); }
}
