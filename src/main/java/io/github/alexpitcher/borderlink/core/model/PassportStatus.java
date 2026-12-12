package io.github.alexpitcher.borderlink.core.model;

public enum PassportStatus {
    ACTIVE,
    /** Administratively cancelled. Never valid again. */
    REVOKED,
    /** Superseded by a replacement issued to the same holder. Never valid again. */
    REPLACED
}
