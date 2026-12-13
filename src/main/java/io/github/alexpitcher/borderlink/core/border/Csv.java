package io.github.alexpitcher.borderlink.core.border;

import java.time.Instant;
import java.util.List;

/** CSV text for the register (RFC 4180 quoting). Text cells that a spreadsheet could read as a formula are neutralised. */
public final class Csv {

    public static final String HEADER = "event_id,tx_id,journey_id,time_utc,clearance,outcome,reason,player_id,player_name,passport_id,"
            + "passport_serial,passport_country,authority_country,checkpoint_id,checkpoint_name,equipment_id,from_country,to_country,legacy,policy_revision,basis,authorization_id,stay_until_utc";

    private Csv() {}

    public static String row(BorderEvent e) {
        StringBuilder b = new StringBuilder();
        cell(b, e.id().toString()); b.append(',');
        cell(b, e.txId() == null ? "" : e.txId().toString()); b.append(',');
        cell(b, e.journeyId()); b.append(',');
        cell(b, e.hasTime() ? Instant.ofEpochMilli(e.epochMillisUtc()).toString() : ""); b.append(',');
        cell(b, e.directionKnown() ? e.clearance().name() : ""); b.append(',');
        cell(b, e.outcome().name()); b.append(',');
        cell(b, e.reason()); b.append(',');
        cell(b, e.playerId().toString()); b.append(',');
        cell(b, e.playerName()); b.append(',');
        cell(b, e.passportId() == null ? "" : e.passportId().toString()); b.append(',');
        cell(b, e.passportSerial()); b.append(',');
        cell(b, e.passportCountryId()); b.append(',');
        cell(b, e.authorityCountryId()); b.append(',');
        cell(b, e.checkpointId()); b.append(',');
        cell(b, e.checkpointName()); b.append(',');
        cell(b, e.equipmentId() == null ? "" : e.equipmentId().toString()); b.append(',');
        cell(b, e.fromCountryId()); b.append(',');
        cell(b, e.toCountryId()); b.append(',');
        cell(b, Boolean.toString(e.legacy())); b.append(',');
        cell(b, e.policyRevision() == 0 ? "" : Long.toString(e.policyRevision())); b.append(',');
        cell(b, e.basis()); b.append(',');
        cell(b, e.authorizationId() == null ? "" : e.authorizationId().toString()); b.append(',');
        cell(b, e.stayUntilMillis() > 0 ? Instant.ofEpochMilli(e.stayUntilMillis()).toString() : "");
        return b.toString();
    }

    public static String document(List<BorderEvent> events) {
        StringBuilder b = new StringBuilder(HEADER).append("\r\n");
        for (BorderEvent e : events) b.append(row(e)).append("\r\n");
        return b.toString();
    }

    static void cell(StringBuilder b, String s) {
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        boolean quote = s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0;
        if (!quote) { b.append(s); return; }
        b.append('"').append(s.replace("\"", "\"\"")).append('"');
    }
}
