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

    record Checkpoints() implements BmsRequest {}

    record SetOps(UUID equipment, BmsState.Ops ops) implements BmsRequest {}

    record Reset(UUID equipment) implements BmsRequest {}

    /**
     * A gate's daily opening hours on the game clock, as minutes of the day (0..1439); {@code openMinute} -1 clears them.
     * See {@link io.github.alexpitcher.borderlink.core.gate.GateSchedule}.
     */
    record SetHours(UUID equipment, int openMinute, int closeMinute) implements BmsRequest {}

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
