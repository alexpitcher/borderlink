package io.github.alexpitcher.borderlink.core.bms;

import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.EventQuery;

import java.util.Set;
import java.util.UUID;

/**
 * Everything the Border Management System screen can ask the server. The client sends a question and a page window, never a
 * "who am I": the server decides from the live player what may be answered, and every list is a bounded page.
 */
public sealed interface BmsRequest {

    int MAX_PAGE = 50;
    int EXPORT_PAGE = 200;

    /** Statistics, counts and the viewer's scope. */
    record Overview() implements BmsRequest {}

    /** Entry, departure, refusal and interrupted registers are all this request with different filters. */
    record Events(EventQuery query) implements BmsRequest {}

    /** The visitor register: the last recorded event of each person. */
    record Visitors(EventQuery query) implements BmsRequest {}

    /** People known to the viewer's records (by events or passports), filtered by a text. */
    record Profiles(String text, int offset, int limit) implements BmsRequest {}

    record Profile(UUID player) implements BmsRequest {}

    /** @param status 0 all, 1 valid, 2 not valid (revoked, replaced or expired) */
    record Passports(String text, int status, int offset, int limit) implements BmsRequest {}

    record Revoke(UUID passport, String note) implements BmsRequest {}

    /** One page of the gate list (see {@link BmsResponse.Gates#PAGE}); gates are ordered by facility, then lane number, so a facility's lanes sit together. */
    record Checkpoints(int offset) implements BmsRequest {
        public Checkpoints { offset = Math.max(0, offset); }
        public Checkpoints() { this(0); }
    }

    /** Close, put in maintenance or reopen every lane of a facility in one action (all-or-nothing: the actor must be allowed to operate every one). */
    record FacilityOps(UUID facility, BmsState.Ops ops) implements BmsRequest {}

    /** A safe reset of every lane of a facility. */
    record FacilityReset(UUID facility) implements BmsRequest {}

    record SetOps(UUID equipment, BmsState.Ops ops) implements BmsRequest {}

    record Reset(UUID equipment) implements BmsRequest {}

    record Audit(int offset, int limit) implements BmsRequest {}

    /** One page of CSV for the filtered register; the client asks again with {@code offset} until done. */
    record Export(EventQuery query, int offset) implements BmsRequest {}

    record GetNotifications() implements BmsRequest {}

    record SetNotifications(Set<BmsState.NotifyKind> kinds) implements BmsRequest {}

    /** @param status 0 all, 1 usable now, 2 not usable (expired, exhausted, revoked, not yet valid) */
    record Authorizations(String text, int status, int offset, int limit) implements BmsRequest {}

    record RevokeAuthorization(java.util.UUID id, String note) implements BmsRequest {}

    /** Possible overstays within the viewer's scope. */
    record Alerts(int offset, int limit) implements BmsRequest {}

    record Close() implements BmsRequest {}
}
