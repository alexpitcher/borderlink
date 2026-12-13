package io.github.alexpitcher.borderlink.net;

import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.Page;
import io.github.alexpitcher.borderlink.core.border.Stats;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Binary encoding of the Border Management System protocol. Like {@link DashboardCodec}: every count and string read from the
 * wire is bounded before anything is allocated, enums are validated, and anything malformed throws
 * {@link IllegalArgumentException}, so a hostile or corrupt packet cannot make the receiver allocate without limit.
 * Requests are tiny (a filter and a page window); responses are single pages.
 */
public final class BmsCodec {

    private static final int ID = 128, NAME = 128, TEXT = 512, CSV = 1 << 17;
    private static final int MAX_ROWS = 200, MAX_MAP = 600, MAX_DAYS = 31;

    private BmsCodec() {}

    // ------------------------------------------------------------------ helpers

    private static <E extends Enum<E>> E readEnum(FriendlyByteBuf b, Class<E> type) {
        int i = b.readVarInt();
        E[] all = type.getEnumConstants();
        if (i < 0 || i >= all.length) throw new IllegalArgumentException("bad " + type.getSimpleName() + " " + i);
        return all[i];
    }

    private static void writeEnum(FriendlyByteBuf b, Enum<?> e) { b.writeVarInt(e.ordinal()); }

    private static int count(FriendlyByteBuf b, int max) {
        int n = b.readVarInt();
        if (n < 0 || n > max) throw new IllegalArgumentException("count " + n + " exceeds " + max);
        return n;
    }

    private static <T> void list(FriendlyByteBuf b, List<T> l, java.util.function.BiConsumer<FriendlyByteBuf, T> w) {
        b.writeVarInt(l.size());
        for (T t : l) w.accept(b, t);
    }

    private static <T> List<T> readList(FriendlyByteBuf b, int max, Function<FriendlyByteBuf, T> r) {
        int n = count(b, max);
        List<T> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(r.apply(b));
        return out;
    }

    private static void names(FriendlyByteBuf b, Map<String, String> m) {
        b.writeVarInt(m.size());
        m.forEach((k, v) -> { b.writeUtf(k, ID); b.writeUtf(v, NAME); });
    }

    private static Map<String, String> readNames(FriendlyByteBuf b) {
        int n = count(b, MAX_MAP);
        Map<String, String> out = new HashMap<>();
        for (int i = 0; i < n; i++) out.put(b.readUtf(ID), b.readUtf(NAME));
        return out;
    }

    private static void optUuid(FriendlyByteBuf b, UUID u) { b.writeBoolean(u != null); if (u != null) b.writeUUID(u); }

    private static UUID readOptUuid(FriendlyByteBuf b) { return b.readBoolean() ? b.readUUID() : null; }

    // ------------------------------------------------------------------ query and events

    static void writeQuery(FriendlyByteBuf b, EventQuery q) {
        int mask = 0;
        for (Outcome o : q.outcomes()) mask |= 1 << o.ordinal();
        b.writeByte(mask);
        b.writeByte(q.clearance() == null ? 0 : q.clearance() == Clearance.ENTRY ? 1 : 2);
        b.writeLong(q.fromMillis());
        b.writeLong(q.toMillis());
        b.writeUtf(q.country(), ID);
        b.writeUtf(q.player(), 2 * EventQuery.MAX_TEXT);
        b.writeUtf(q.passport(), 2 * EventQuery.MAX_TEXT);
        b.writeUtf(q.checkpoint(), ID);
        b.writeVarInt(q.offset());
        b.writeVarInt(q.limit());
    }

    static EventQuery readQuery(FriendlyByteBuf b) {
        int mask = b.readByte();
        Set<Outcome> outcomes = EnumSet.noneOf(Outcome.class);
        for (Outcome o : Outcome.values()) if ((mask & (1 << o.ordinal())) != 0) outcomes.add(o);
        int c = b.readByte();
        if (c < 0 || c > 2) throw new IllegalArgumentException("bad clearance " + c);
        long from = b.readLong(), to = b.readLong();
        if (from < -1 || to < -1) throw new IllegalArgumentException("bad time bound");
        String country = b.readUtf(ID), player = b.readUtf(2 * EventQuery.MAX_TEXT), passport = b.readUtf(2 * EventQuery.MAX_TEXT), checkpoint = b.readUtf(ID);
        int offset = b.readVarInt(), limit = b.readVarInt();
        return new EventQuery(outcomes, c == 0 ? null : c == 1 ? Clearance.ENTRY : Clearance.DEPARTURE, from, to, country, player, passport, checkpoint, offset, limit);
    }

    static void writeEvent(FriendlyByteBuf b, BorderEvent e) {
        b.writeUUID(e.id());
        optUuid(b, e.txId());
        b.writeUtf(e.journeyId(), ID);
        writeEnum(b, e.clearance());
        writeEnum(b, e.outcome());
        b.writeUtf(e.reason(), ID);
        b.writeUUID(e.playerId());
        b.writeUtf(e.playerName(), NAME);
        optUuid(b, e.passportId());
        b.writeUtf(e.passportSerial(), NAME);
        b.writeUtf(e.passportCountryId(), ID);
        b.writeUtf(e.authorityCountryId(), ID);
        b.writeUtf(e.checkpointId(), ID);
        b.writeUtf(e.checkpointName(), NAME);
        optUuid(b, e.equipmentId());
        b.writeUtf(e.fromCountryId(), ID);
        b.writeUtf(e.toCountryId(), ID);
        b.writeLong(e.epochMillisUtc());
        b.writeBoolean(e.legacy());
        b.writeVarLong(e.policyRevision());
        b.writeUtf(e.basis(), ID);
        optUuid(b, e.authorizationId());
        b.writeLong(e.stayUntilMillis());
    }

    static BorderEvent readEvent(FriendlyByteBuf b) {
        return new BorderEvent(b.readUUID(), readOptUuid(b), b.readUtf(ID), readEnum(b, Clearance.class), readEnum(b, Outcome.class), b.readUtf(ID),
                b.readUUID(), b.readUtf(NAME), readOptUuid(b), b.readUtf(NAME), b.readUtf(ID), b.readUtf(ID), b.readUtf(ID), b.readUtf(NAME),
                readOptUuid(b), b.readUtf(ID), b.readUtf(ID), b.readLong(), b.readBoolean(), b.readVarLong(), b.readUtf(ID), readOptUuid(b), b.readLong());
    }

    private static <T> void page(FriendlyByteBuf b, Page<T> p, java.util.function.BiConsumer<FriendlyByteBuf, T> w) {
        b.writeVarInt(p.total());
        b.writeVarInt(p.offset());
        list(b, p.rows(), w);
    }

    private static <T> Page<T> readPage(FriendlyByteBuf b, Function<FriendlyByteBuf, T> r) {
        int total = b.readVarInt(), offset = b.readVarInt();
        if (total < 0 || offset < 0) throw new IllegalArgumentException("bad page");
        return new Page<>(readList(b, MAX_ROWS, r), total, offset);
    }

    // ------------------------------------------------------------------ requests

    public static void writeRequest(FriendlyByteBuf b, BmsRequest r) {
        if (r instanceof BmsRequest.Overview) b.writeByte(0);
        else if (r instanceof BmsRequest.Events e) { b.writeByte(1); writeQuery(b, e.query()); }
        else if (r instanceof BmsRequest.Visitors e) { b.writeByte(2); writeQuery(b, e.query()); }
        else if (r instanceof BmsRequest.Profiles p) { b.writeByte(3); b.writeUtf(p.text(), 2 * EventQuery.MAX_TEXT); b.writeVarInt(p.offset()); b.writeVarInt(p.limit()); }
        else if (r instanceof BmsRequest.Profile p) { b.writeByte(4); b.writeUUID(p.player()); }
        else if (r instanceof BmsRequest.Passports p) { b.writeByte(5); b.writeUtf(p.text(), 2 * EventQuery.MAX_TEXT); b.writeVarInt(p.status()); b.writeVarInt(p.offset()); b.writeVarInt(p.limit()); }
        else if (r instanceof BmsRequest.Revoke p) { b.writeByte(6); b.writeUUID(p.passport()); b.writeUtf(p.note(), 256); }
        else if (r instanceof BmsRequest.Checkpoints p) { b.writeByte(7); b.writeVarInt(p.offset()); }
        else if (r instanceof BmsRequest.SetOps p) { b.writeByte(8); b.writeUUID(p.equipment()); writeEnum(b, p.ops()); }
        else if (r instanceof BmsRequest.Reset p) { b.writeByte(9); b.writeUUID(p.equipment()); }
        else if (r instanceof BmsRequest.Audit p) { b.writeByte(10); b.writeVarInt(p.offset()); b.writeVarInt(p.limit()); }
        else if (r instanceof BmsRequest.Export p) { b.writeByte(11); writeQuery(b, p.query()); b.writeVarInt(p.offset()); }
        else if (r instanceof BmsRequest.GetNotifications) b.writeByte(12);
        else if (r instanceof BmsRequest.SetNotifications p) { b.writeByte(13); list(b, List.copyOf(p.kinds()), BmsCodec::writeEnum); }
        else if (r instanceof BmsRequest.Close) b.writeByte(14);
        else if (r instanceof BmsRequest.Authorizations p) { b.writeByte(15); b.writeUtf(p.text(), 2 * EventQuery.MAX_TEXT); b.writeVarInt(p.status()); b.writeVarInt(p.offset()); b.writeVarInt(p.limit()); }
        else if (r instanceof BmsRequest.RevokeAuthorization p) { b.writeByte(16); b.writeUUID(p.id()); b.writeUtf(p.note(), 256); }
        else if (r instanceof BmsRequest.Alerts p) { b.writeByte(17); b.writeVarInt(p.offset()); b.writeVarInt(p.limit()); }
        else if (r instanceof BmsRequest.FacilityOps p) { b.writeByte(18); b.writeUUID(p.facility()); writeEnum(b, p.ops()); }
        else if (r instanceof BmsRequest.FacilityReset p) { b.writeByte(19); b.writeUUID(p.facility()); }
        else throw new IllegalArgumentException("unknown request " + r);
    }

    public static BmsRequest readRequest(FriendlyByteBuf b) {
        int tag = b.readUnsignedByte();
        return switch (tag) {
            case 0 -> new BmsRequest.Overview();
            case 1 -> new BmsRequest.Events(readQuery(b));
            case 2 -> new BmsRequest.Visitors(readQuery(b));
            case 3 -> new BmsRequest.Profiles(b.readUtf(2 * EventQuery.MAX_TEXT), b.readVarInt(), b.readVarInt());
            case 4 -> new BmsRequest.Profile(b.readUUID());
            case 5 -> new BmsRequest.Passports(b.readUtf(2 * EventQuery.MAX_TEXT), b.readVarInt(), b.readVarInt(), b.readVarInt());
            case 6 -> new BmsRequest.Revoke(b.readUUID(), b.readUtf(256));
            case 7 -> new BmsRequest.Checkpoints(b.readVarInt());
            case 8 -> new BmsRequest.SetOps(b.readUUID(), readEnum(b, BmsState.Ops.class));
            case 9 -> new BmsRequest.Reset(b.readUUID());
            case 10 -> new BmsRequest.Audit(b.readVarInt(), b.readVarInt());
            case 11 -> new BmsRequest.Export(readQuery(b), b.readVarInt());
            case 12 -> new BmsRequest.GetNotifications();
            case 13 -> new BmsRequest.SetNotifications(Set.copyOf(readNotifyKinds(b)));
            case 14 -> new BmsRequest.Close();
            case 15 -> new BmsRequest.Authorizations(b.readUtf(2 * EventQuery.MAX_TEXT), b.readVarInt(), b.readVarInt(), b.readVarInt());
            case 16 -> new BmsRequest.RevokeAuthorization(b.readUUID(), b.readUtf(256));
            case 17 -> new BmsRequest.Alerts(b.readVarInt(), b.readVarInt());
            case 18 -> new BmsRequest.FacilityOps(b.readUUID(), readEnum(b, BmsState.Ops.class));
            case 19 -> new BmsRequest.FacilityReset(b.readUUID());
            default -> throw new IllegalArgumentException("unknown request tag " + tag);
        };
    }

    private static List<BmsState.NotifyKind> readNotifyKinds(FriendlyByteBuf b) {
        return readList(b, BmsState.NotifyKind.values().length, x -> readEnum(x, BmsState.NotifyKind.class));
    }

    // ------------------------------------------------------------------ responses

    private static void passport(FriendlyByteBuf b, BmsResponse.PassportRow p) {
        b.writeUUID(p.id()); b.writeUtf(p.serial(), NAME); b.writeUUID(p.holderId()); b.writeUtf(p.holderName(), NAME); b.writeUtf(p.countryId(), ID);
        writeEnum(b, p.status()); b.writeInt(p.daysLeft()); b.writeUtf(p.note(), 256);
    }

    private static void authRow(FriendlyByteBuf b, BmsResponse.AuthRow a) {
        b.writeUUID(a.id()); writeEnum(b, a.kind()); b.writeUtf(a.issuerCountryId(), ID); b.writeUtf(a.nationalityId(), ID); b.writeUUID(a.holderId());
        b.writeUtf(a.holderName(), NAME); writeEnum(b, a.status()); b.writeVarInt(a.used()); b.writeVarInt(a.entries()); b.writeLong(a.validFrom());
        b.writeLong(a.validUntil()); b.writeVarInt(a.stayDays()); b.writeUtf(a.revokedBy(), NAME); b.writeUtf(a.revokedReason(), 256);
    }

    private static BmsResponse.AuthRow readAuthRow(FriendlyByteBuf b) {
        return new BmsResponse.AuthRow(b.readUUID(), readEnum(b, io.github.alexpitcher.borderlink.core.immigration.AuthKind.class), b.readUtf(ID), b.readUtf(ID), b.readUUID(),
                b.readUtf(NAME), readEnum(b, io.github.alexpitcher.borderlink.core.immigration.Authorization.Status.class), b.readVarInt(), b.readVarInt(), b.readLong(),
                b.readLong(), b.readVarInt(), b.readUtf(NAME), b.readUtf(256));
    }

    private static void alertRow(FriendlyByteBuf b, BmsResponse.AlertRow a) {
        b.writeUUID(a.playerId()); b.writeUtf(a.playerName(), NAME); b.writeUtf(a.countryId(), ID); b.writeLong(a.enteredAtMillis()); b.writeLong(a.stayUntilMillis()); b.writeUtf(a.basis(), ID);
    }

    private static BmsResponse.AlertRow readAlertRow(FriendlyByteBuf b) {
        return new BmsResponse.AlertRow(b.readUUID(), b.readUtf(NAME), b.readUtf(ID), b.readLong(), b.readLong(), b.readUtf(ID));
    }

    private static BmsResponse.PassportRow readPassport(FriendlyByteBuf b) {
        return new BmsResponse.PassportRow(b.readUUID(), b.readUtf(NAME), b.readUUID(), b.readUtf(NAME), b.readUtf(ID), readEnum(b, PassportStatus.class), b.readInt(), b.readUtf(256));
    }

    public static void writeResponse(FriendlyByteBuf b, BmsResponse r) {
        if (r instanceof BmsResponse.Overview o) {
            b.writeByte(0);
            b.writeBoolean(o.viewer().global());
            list(b, List.copyOf(o.viewer().countries()), (x, s) -> x.writeUtf(s, ID));
            b.writeLong(o.nowMillis());
            b.writeVarInt(o.stats().total()); b.writeVarInt(o.stats().undated());
            list(b, o.stats().periods(), (x, p) -> { x.writeVarInt(p.days()); x.writeVarInt(p.cleared()); x.writeVarInt(p.refused()); x.writeVarInt(p.interrupted());
                x.writeVarInt(p.abandoned()); x.writeVarInt(p.entries()); x.writeVarInt(p.departures()); x.writeVarInt(p.travellers()); });
            list(b, o.stats().daily(), (x, d) -> { x.writeLong(d.dayStartMillis()); x.writeVarInt(d.cleared()); x.writeVarInt(d.refused()); x.writeVarInt(d.other()); });
            b.writeVarInt(o.passportsValid()); b.writeVarInt(o.passportsNotValid()); b.writeVarInt(o.gates()); b.writeVarInt(o.gatesClosed()); b.writeVarInt(o.gatesMaintenance()); b.writeVarInt(o.possibleOverstays());
            names(b, o.countries());
        } else if (r instanceof BmsResponse.Events e) { b.writeByte(1); page(b, e.page(), BmsCodec::writeEvent); names(b, e.countries()); }
        else if (r instanceof BmsResponse.Visitors e) { b.writeByte(2); page(b, e.page(), BmsCodec::writeEvent); names(b, e.countries()); }
        else if (r instanceof BmsResponse.People p) {
            b.writeByte(3);
            page(b, p.page(), (x, row) -> { x.writeUUID(row.id()); x.writeUtf(row.lastName(), NAME); x.writeVarInt(row.events()); x.writeVarInt(row.passports()); x.writeLong(row.lastEventMillis()); });
        } else if (r instanceof BmsResponse.Passports p) { b.writeByte(4); page(b, p.page(), BmsCodec::passport); names(b, p.countries()); }
        else if (r instanceof BmsResponse.ProfileDetail d) {
            b.writeByte(5);
            b.writeUUID(d.id()); b.writeUtf(d.name(), NAME);
            b.writeVarInt(d.cleared()); b.writeVarInt(d.refused()); b.writeVarInt(d.interrupted()); b.writeVarInt(d.abandoned());
            list(b, d.passports(), BmsCodec::passport);
            list(b, d.recent(), BmsCodec::writeEvent);
            list(b, d.authorizations(), BmsCodec::authRow);
            list(b, d.alerts(), BmsCodec::alertRow);
            names(b, d.countries());
        } else if (r instanceof BmsResponse.Gates g) {
            b.writeByte(6);
            b.writeBoolean(g.truncated());
            b.writeVarInt(g.total()); b.writeVarInt(g.offset());
            list(b, g.gates(), (x, row) -> {
                x.writeUUID(row.equipment()); x.writeUtf(row.name(), NAME); x.writeUtf(row.dimension(), ID); x.writeInt(row.x()); x.writeInt(row.y()); x.writeInt(row.z());
                x.writeUtf(row.authority(), ID); x.writeUtf(row.origin(), ID); x.writeUtf(row.destination(), ID); writeEnum(x, row.clearance()); writeEnum(x, row.ops());
                x.writeUtf(row.opsBy(), NAME); x.writeLong(row.opsSinceMillis()); x.writeUtf(row.phase(), 32); x.writeBoolean(row.resetPending());
                x.writeVarInt(row.cleared7d()); x.writeVarInt(row.refused7d()); x.writeVarInt(row.other7d());
                x.writeUUID(row.facilityId()); x.writeUtf(row.facility(), NAME); x.writeVarInt(row.number());
            });
            names(b, g.countries());
        } else if (r instanceof BmsResponse.AuditPage a) {
            b.writeByte(7);
            page(b, a.page(), (x, row) -> { x.writeLong(row.epochMillisUtc()); x.writeUtf(row.actor(), NAME); x.writeUtf(row.summary(), TEXT); });
        } else if (r instanceof BmsResponse.ExportChunk c) {
            b.writeByte(8); b.writeUtf(c.csv(), CSV); b.writeVarInt(c.next()); b.writeVarInt(c.total()); b.writeBoolean(c.done()); b.writeBoolean(c.capped());
        } else if (r instanceof BmsResponse.Notifications n) { b.writeByte(9); list(b, List.copyOf(n.kinds()), BmsCodec::writeEnum); }
        else if (r instanceof BmsResponse.Authorizations a) { b.writeByte(11); page(b, a.page(), BmsCodec::authRow); names(b, a.countries()); }
        else if (r instanceof BmsResponse.Alerts a) { b.writeByte(12); page(b, a.page(), BmsCodec::alertRow); names(b, a.countries()); }
        else if (r instanceof BmsResponse.Ack a) { b.writeByte(10); b.writeBoolean(a.ok()); b.writeUtf(a.key(), ID); list(b, a.args(), (x, s) -> x.writeUtf(s, NAME)); }
        else throw new IllegalArgumentException("unknown response " + r);
    }

    public static BmsResponse readResponse(FriendlyByteBuf b) {
        int tag = b.readUnsignedByte();
        switch (tag) {
            case 0: {
                boolean global = b.readBoolean();
                Set<String> countries = new java.util.HashSet<>(readList(b, MAX_MAP, x -> x.readUtf(ID)));
                long nowMillis = b.readLong();
                int total = b.readVarInt(), undated = b.readVarInt();
                List<Stats.Period> periods = readList(b, 8, x -> new Stats.Period(x.readVarInt(), x.readVarInt(), x.readVarInt(), x.readVarInt(), x.readVarInt(), x.readVarInt(), x.readVarInt(), x.readVarInt()));
                List<Stats.Day> daily = readList(b, MAX_DAYS, x -> new Stats.Day(x.readLong(), x.readVarInt(), x.readVarInt(), x.readVarInt()));
                return new BmsResponse.Overview(new BmsResponse.Viewer(global, countries), nowMillis, new Stats(periods, daily, undated, total),
                        b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), readNames(b));
            }
            case 1: return new BmsResponse.Events(readPage(b, BmsCodec::readEvent), readNames(b));
            case 2: return new BmsResponse.Visitors(readPage(b, BmsCodec::readEvent), readNames(b));
            case 3: return new BmsResponse.People(readPage(b, x -> new BmsResponse.PersonRow(x.readUUID(), x.readUtf(NAME), x.readVarInt(), x.readVarInt(), x.readLong())));
            case 4: return new BmsResponse.Passports(readPage(b, BmsCodec::readPassport), readNames(b));
            case 5: {
                UUID id = b.readUUID();
                String name = b.readUtf(NAME);
                int c = b.readVarInt(), rf = b.readVarInt(), i = b.readVarInt(), a = b.readVarInt();
                return new BmsResponse.ProfileDetail(id, name, c, rf, i, a, readList(b, MAX_ROWS, BmsCodec::readPassport), readList(b, MAX_ROWS, BmsCodec::readEvent),
                        readList(b, MAX_ROWS, BmsCodec::readAuthRow), readList(b, MAX_ROWS, BmsCodec::readAlertRow), readNames(b));
            }
            case 6: {
                boolean truncated = b.readBoolean();
                int gateTotal = b.readVarInt(), gateOffset = b.readVarInt();
                List<BmsResponse.GateRow> rows = readList(b, BmsResponse.Gates.MAX, x -> new BmsResponse.GateRow(x.readUUID(), x.readUtf(NAME), x.readUtf(ID), x.readInt(), x.readInt(), x.readInt(),
                        x.readUtf(ID), x.readUtf(ID), x.readUtf(ID), readEnum(x, Clearance.class), readEnum(x, BmsState.Ops.class), x.readUtf(NAME), x.readLong(), x.readUtf(32),
                        x.readBoolean(), x.readVarInt(), x.readVarInt(), x.readVarInt(),
                        x.readUUID(), x.readUtf(NAME), x.readVarInt()));
                return new BmsResponse.Gates(rows, truncated, readNames(b), gateTotal, gateOffset);
            }
            case 11: return new BmsResponse.Authorizations(readPage(b, BmsCodec::readAuthRow), readNames(b));
            case 12: return new BmsResponse.Alerts(readPage(b, BmsCodec::readAlertRow), readNames(b));
            case 7: return new BmsResponse.AuditPage(readPage(b, x -> new BmsResponse.AuditRow(x.readLong(), x.readUtf(NAME), x.readUtf(TEXT))));
            case 8: return new BmsResponse.ExportChunk(b.readUtf(CSV), b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readBoolean());
            case 9: return new BmsResponse.Notifications(Set.copyOf(readNotifyKinds(b)));
            case 10: return new BmsResponse.Ack(b.readBoolean(), b.readUtf(ID), readList(b, 8, x -> x.readUtf(NAME)));
            default: throw new IllegalArgumentException("unknown response tag " + tag);
        }
    }
}
