package io.github.alexpitcher.borderlink.core.model;

import java.util.Objects;
import java.util.UUID;

/**
 * The authoritative server-side record of an issued passport. The passport <em>item</em> only carries the
 * {@link #id()} (plus display data); validity is decided exclusively from this record.
 *
 * <p>Only a pseudonymous in-game identity is stored: the player UUID and last-seen in-game name. No real-world
 * identity or biometric data is ever collected.
 */
public record PassportRecord(UUID id, String serial, UUID holderId, String holderName, String countryId,
                             long issuedAtTick, long expiresAtTick,
                             PassportStatus status, long statusChangedAtTick, String statusNote,
                             UUID successorId, String endReason) {

    /** Why a passport ended by being superseded (machine keys, stored). {@code ""} for a passport that has not been superseded. */
    public static final String RENEWED = "renewed", LOST = "lost", REISSUED = "reissued";

    /** A record without a successor (everything issued before renewal and replacement were tracked, and every active passport). */
    public PassportRecord(UUID id, String serial, UUID holderId, String holderName, String countryId,
                          long issuedAtTick, long expiresAtTick, PassportStatus status, long statusChangedAtTick, String statusNote) {
        this(id, serial, holderId, holderName, countryId, issuedAtTick, expiresAtTick, status, statusChangedAtTick, statusNote, null, "");
    }

    public PassportRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(serial, "serial");
        Objects.requireNonNull(holderId, "holderId");
        Objects.requireNonNull(holderName, "holderName");
        Objects.requireNonNull(countryId, "countryId");
        Objects.requireNonNull(status, "status");
        statusNote = statusNote == null ? "" : statusNote;
        endReason = endReason == null ? "" : endReason;
        if (expiresAtTick <= issuedAtTick) {
            throw new IllegalArgumentException("expiresAtTick must be after issuedAtTick");
        }
    }

    public boolean isExpiredAt(long nowTick) {
        return nowTick >= expiresAtTick;
    }

    public PassportRecord withStatus(PassportStatus newStatus, long nowTick, String note) {
        return new PassportRecord(id, serial, holderId, holderName, countryId, issuedAtTick, expiresAtTick,
                newStatus, nowTick, note, successorId, endReason);
    }

    /** This passport, superseded by {@code successor} (renewal, replacement of a lost one, or an administrator's reissue). It is never valid again. */
    public PassportRecord supersededBy(UUID successor, String reason, long nowTick) {
        return new PassportRecord(id, serial, holderId, holderName, countryId, issuedAtTick, expiresAtTick,
                PassportStatus.REPLACED, nowTick, reason + " by " + successor, successor, reason);
    }

    public PassportRecord withHolderName(String name) {
        return new PassportRecord(id, serial, holderId, name, countryId, issuedAtTick, expiresAtTick,
                status, statusChangedAtTick, statusNote, successorId, endReason);
    }
}
