package io.github.alexpitcher.borderlink.core.border;

import io.github.alexpitcher.borderlink.core.model.Clearance;

import java.util.Objects;
import java.util.UUID;

/**
 * One authoritative border event: a clearance attempt at a checkpoint and how it ended. It is a <em>snapshot</em>: names and
 * checkpoint labels are copied at the time, so renaming a player, a checkpoint or a country later never rewrites history.
 *
 * <p>Fields that were not known are empty ({@code ""}) or {@code null}, never invented. In particular {@link #epochMillisUtc()} is
 * {@link #UNKNOWN_TIME} for records migrated from the old crossing log, which only stored a game tick; the tick cannot be turned
 * into a real date without guessing, so it is not.
 *
 * @param id             unique id of this event
 * @param txId           the gate transaction (one attempt = one transaction); at most one event exists per transaction. Null only for legacy records without one
 * @param journeyId      optional correlation id of an international journey this clearance belongs to (empty when none); BorderLink never infers journeys
 * @param clearance      DEPARTURE (the authority is the origin) or ENTRY (the authority is the destination)
 * @param reason         for non-{@link Outcome#CLEARED} outcomes, a stable machine key (e.g. {@code document_expired}, {@code server_restart}); empty for CLEARED
 * @param passportId     the presented passport, or null if none was presented
 * @param authorityCountryId the country whose authority ran the checkpoint (who owns this record)
 * @param equipmentId    the physical gate, or null if unknown
 * @param epochMillisUtc real UTC time of the event, or {@link #UNKNOWN_TIME}
 * @param legacy         true when migrated from the pre-BMS crossing log (so less is known)
 * @param policyRevision the authority country's immigration policy revision the decision used (0 = none recorded / legacy)
 * @param basis          machine key of why an entry was admitted ({@code visa_free:group:union}, {@code authorization:eta:...}); empty otherwise
 * @param authorizationId the authorization a CLEARED entry consumed (null if none)
 * @param stayUntilMillis the real UTC time the permitted stay ended for a CLEARED entry (0 = no limit or not an entry)
 */
public record BorderEvent(UUID id, UUID txId, String journeyId, Clearance clearance, Outcome outcome, String reason,
                          UUID playerId, String playerName, UUID passportId, String passportSerial, String passportCountryId,
                          String authorityCountryId, String checkpointId, String checkpointName, UUID equipmentId,
                          String fromCountryId, String toCountryId, long epochMillisUtc, boolean legacy,
                          long policyRevision, String basis, UUID authorizationId, long stayUntilMillis) {

    public static final long UNKNOWN_TIME = -1L;

    /** An event without immigration details (everything recorded before the immigration system, and plain departures). */
    public BorderEvent(UUID id, UUID txId, String journeyId, Clearance clearance, Outcome outcome, String reason,
                       UUID playerId, String playerName, UUID passportId, String passportSerial, String passportCountryId,
                       String authorityCountryId, String checkpointId, String checkpointName, UUID equipmentId,
                       String fromCountryId, String toCountryId, long epochMillisUtc, boolean legacy) {
        this(id, txId, journeyId, clearance, outcome, reason, playerId, playerName, passportId, passportSerial, passportCountryId,
                authorityCountryId, checkpointId, checkpointName, equipmentId, fromCountryId, toCountryId, epochMillisUtc, legacy, 0, "", null, 0);
    }

    public BorderEvent {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(clearance, "clearance");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(playerId, "playerId");
        journeyId = nz(journeyId);
        reason = nz(reason);
        playerName = nz(playerName);
        passportSerial = nz(passportSerial);
        passportCountryId = nz(passportCountryId);
        authorityCountryId = nz(authorityCountryId);
        checkpointId = nz(checkpointId);
        checkpointName = nz(checkpointName);
        fromCountryId = nz(fromCountryId);
        toCountryId = nz(toCountryId);
        if (epochMillisUtc < 0 && epochMillisUtc != UNKNOWN_TIME) throw new IllegalArgumentException("epochMillisUtc");
        if (policyRevision < 0 || stayUntilMillis < 0) throw new IllegalArgumentException("revision/stay must be >= 0");
        basis = nz(basis);
    }

    /** This event with the immigration details of the decision it came from. */
    public BorderEvent withDecision(long revision, String basisKey, UUID authorization, long stayUntil) {
        return new BorderEvent(id, txId, journeyId, clearance, outcome, reason, playerId, playerName, passportId, passportSerial, passportCountryId,
                authorityCountryId, checkpointId, checkpointName, equipmentId, fromCountryId, toCountryId, epochMillisUtc, legacy, revision, basisKey, authorization, stayUntil);
    }

    private static String nz(String s) { return s == null ? "" : s; }

    /**
     * False for events whose governing authority (and so whether this was an entry or a departure clearance) is not known:
     * records imported from before the ledger, whose checkpoint has since changed. They are visible to global administrators only
     * and are never counted as an entry or a departure.
     */
    public boolean directionKnown() { return !authorityCountryId.isEmpty(); }

    public boolean hasTime() { return epochMillisUtc != UNKNOWN_TIME; }

    /** Visible to someone who administers these countries: the record belongs to the authority that ran the checkpoint. */
    public boolean belongsTo(String countryId) { return authorityCountryId.equals(countryId); }
}
