package io.github.alexpitcher.borderlink.core.security;

import io.github.alexpitcher.borderlink.core.policy.DenialReason;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Which refusals are a <em>security</em> matter and the pure timing rules of a lane's alarm (issue #65).
 *
 * <p>There is deliberately no new blacklist: an administratively cancelled passport ({@code PassportStatus.REVOKED}, with its note, its audit and
 * its admin controls) already is the blacklisted document, and a passport presented by someone other than its holder is already
 * {@link DenialReason#WRONG_HOLDER}. Both are refused by the one policy evaluator; this class only decides that they also raise the alarm.
 * An ordinary refusal (expired, replaced, no visa, wrong lane...) does not.
 *
 * <p>{@link Lane} is the per-lane state: one alarm per inspection attempt (a retried or replayed attempt id never rings again), a bounded duration,
 * and a cooldown so a run of incidents cannot keep a lane screaming. It is transient on purpose: a restart silences it, the incident itself is in the ledger.
 */
public final class SecurityAlarm {
    private SecurityAlarm() {}

    public enum Kind {
        HOLDER_MISMATCH, BLACKLISTED_DOCUMENT;

        /** Lang key of the short, public reason (no names, no passport identifiers). */
        public String translationKey() { return "borderlink.security.alarm." + name().toLowerCase(Locale.ROOT); }
    }

    public static Optional<Kind> classify(DenialReason reason) {
        if (reason == null) return Optional.empty();
        return switch (reason) {
            case WRONG_HOLDER -> Optional.of(Kind.HOLDER_MISMATCH);
            case DOCUMENT_REVOKED -> Optional.of(Kind.BLACKLISTED_DOCUMENT);
            default -> Optional.empty();
        };
    }

    /** The same, from the machine key a ledger event stores ({@code wrong_holder}, {@code document_revoked}). */
    public static Optional<Kind> classify(String reasonKey) {
        if (reasonKey == null) return Optional.empty();
        try { return classify(DenialReason.valueOf(reasonKey.toUpperCase(Locale.ROOT))); } catch (IllegalArgumentException e) { return Optional.empty(); }
    }

    public enum Raised {
        /** A new alarm started. */
        STARTED,
        /** The same attempt again (a retry, a reconnect, a replay): nothing happens. */
        DUPLICATE,
        /** A different incident inside the cooldown: it is still recorded, but the lane does not ring again. */
        COOLDOWN
    }

    public static final class Lane {
        private UUID lastAttempt;
        private Kind kind;
        private long startedAt = Long.MIN_VALUE;
        private long activeUntil = Long.MIN_VALUE;
        private long quietUntil = Long.MIN_VALUE;
        private int started;

        /**
         * @param attemptId     the inspection attempt that was refused (one per incident)
         * @param durationTicks how long the alarm sounds and flashes (bounded by the caller's config)
         * @param cooldownTicks minimum gap between two alarms on this lane, counted from the start of the previous one
         */
        public Raised raise(UUID attemptId, Kind k, long now, long durationTicks, long cooldownTicks) {
            if (attemptId != null && attemptId.equals(lastAttempt)) return Raised.DUPLICATE;
            lastAttempt = attemptId;
            if (now < quietUntil) return Raised.COOLDOWN;
            kind = k;
            startedAt = now;
            activeUntil = now + Math.max(1, durationTicks);
            quietUntil = now + Math.max(Math.max(1, durationTicks), cooldownTicks);
            started++;
            return Raised.STARTED;
        }

        public boolean active(long now) { return now >= startedAt && now < activeUntil; }

        public Kind kind() { return kind; }

        /** How many alarms this lane has started since it was loaded. */
        public int started() { return started; }

        /** True on the ticks a beep is due: once every {@code intervalTicks} while active, never more often. */
        public boolean beat(long now, int intervalTicks) {
            return active(now) && (now - startedAt) % Math.max(1, intervalTicks) == 0;
        }
    }
}
