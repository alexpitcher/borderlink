package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.Csv;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.Page;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.EquipmentInfo;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.immigration.StayWatch;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * The Border Management System's server side: answers {@link BmsRequest}s for one acting player. Pure with respect to Minecraft
 * (the world is reached through {@link Env}), so every rule here is unit-tested.
 *
 * <p>The scope is derived from the {@link TerritoryService.Actor} the server built from the live player: a server administrator
 * reads everything, a country administrator only records of the countries they administer (a record belongs to the country whose
 * authority ran the checkpoint; passports belong to their issuing country). Nothing here trusts a client-supplied identity.
 * Lists are pages; nothing returns a whole register.
 */
public final class BmsService {

    /** The world, as far as the service needs it. @param livePhase the gate's current phase, or {@code UNLOADED} if its chunk is not loaded */
    public record Env(long nowMillis, long gameTick, Function<Equipment, String> livePhase) {}

    public static final int MAX_EXPORT_ROWS = 5000;
    private static final int MAX_NOTE = 80;
    private static final int TICKS_PER_DAY = 24_000;

    private BmsService() {}

    public static Scope scopeOf(TerritoryService.Actor a) { return Scope.of(a.authorized(), a.countries()); }

    public static BmsResponse handle(BorderLinkData data, TerritoryService.Actor actor, BmsRequest req, Env env) {
        Scope scope = scopeOf(actor);
        if (!scope.any()) return BmsResponse.Ack.fail("borderlink.bms.err.unauthorized");
        if (req instanceof BmsRequest.Overview) return overview(data, actor, scope, env);
        if (req instanceof BmsRequest.Events r) { var p = data.ledger().query(scope, r.query()); return new BmsResponse.Events(p, names(data, p.rows())); }
        if (req instanceof BmsRequest.Visitors r) { var p = data.ledger().visitors(scope, r.query()); return new BmsResponse.Visitors(p, names(data, p.rows())); }
        if (req instanceof BmsRequest.Profiles r) return people(data, scope, r);
        if (req instanceof BmsRequest.Profile r) return profile(data, scope, r.player(), env);
        if (req instanceof BmsRequest.Passports r) return passports(data, scope, r, env);
        if (req instanceof BmsRequest.Revoke r) return revoke(data, actor, r, env);
        if (req instanceof BmsRequest.Checkpoints r) return gates(data, actor, scope, env, r.offset());
        if (req instanceof BmsRequest.FacilityOps r) return facilityOps(data, actor, r, env);
        if (req instanceof BmsRequest.FacilityReset r) return facilityReset(data, actor, r, env);
        if (req instanceof BmsRequest.SetOps r) return setOps(data, actor, r, env);
        if (req instanceof BmsRequest.Reset r) return reset(data, actor, r, env);
        if (req instanceof BmsRequest.Authorizations r) return authorizations(data, scope, r, env);
        if (req instanceof BmsRequest.RevokeAuthorization r) return revokeAuthorization(data, actor, r, env);
        if (req instanceof BmsRequest.Alerts r) return alerts(data, scope, r, env);
        if (req instanceof BmsRequest.Audit r) return audit(data, actor, r);
        if (req instanceof BmsRequest.Export r) return export(data, actor, scope, r, env);
        if (req instanceof BmsRequest.GetNotifications) return new BmsResponse.Notifications(data.bms().notificationsOf(actor.id()));
        if (req instanceof BmsRequest.SetNotifications r) {
            data.bms().setNotifications(actor.id(), r.kinds());
            return new BmsResponse.Notifications(data.bms().notificationsOf(actor.id()));
        }
        return BmsResponse.Ack.fail("borderlink.bms.err.unknown_request");
    }

    // ------------------------------------------------------------------ overview

    private static BmsResponse overview(BorderLinkData data, TerritoryService.Actor actor, Scope scope, Env env) {
        var stats = data.ledger().stats(scope, env.nowMillis(), 14);
        int valid = 0, notValid = 0;
        for (PassportRecord p : data.passports().all()) {
            if (!scope.allowsCountry(p.countryId())) continue;
            if (p.status() == PassportStatus.ACTIVE && !p.isExpiredAt(env.gameTick())) valid++; else notValid++;
        }
        int gates = 0, closed = 0, maint = 0;
        for (Equipment e : data.territory().equipment().all()) {
            if (gateInfo(data, e, scope) == null) continue;
            gates++;
            switch (data.bms().opsOf(e.id())) { case CLOSED -> closed++; case MAINTENANCE -> maint++; default -> { } }
        }
        Map<String, String> countries = new HashMap<>();
        for (Country c : data.definitions().countries().values()) if (scope.allowsCountry(c.id())) countries.put(c.id(), c.displayName());
        return new BmsResponse.Overview(new BmsResponse.Viewer(actor.authorized(), actor.countries()), env.nowMillis(), stats, valid, notValid, gates, closed, maint,
                StayWatch.find(data.ledger().all(), scope, env.nowMillis(), null).size(), countries);
    }

    /** What the BMS needs to know about one monitored gate. @param checkpointId the checkpoint its events are recorded under */
    record Monitored(String checkpointId, String authority, String origin, String destination, io.github.alexpitcher.borderlink.core.model.Clearance clearance) {}

    /**
     * A gate that is a border crossing run by an authority the viewer may see, or null. Two ways to be one: bound by the territory
     * system (classified from the map), or bound by hand to a known checkpoint (the gate reports that binding; the checkpoint
     * says who runs it). A hand-bound gate is never reclassified from the map, matching how the gate itself behaves.
     */
    static Monitored gateInfo(BorderLinkData data, Equipment e, Scope scope) {
        if (!e.type().equals(BuiltinEquipmentTypes.GATE)) return null;
        String bound = data.bms().handBoundCheckpoint(e.id());
        Monitored m = null;
        if (!bound.isEmpty()) {
            var cp = data.definitions().checkpoint(bound).orElse(null);
            if (cp != null) m = new Monitored(cp.id(), cp.authorityCountryId(), cp.fromCountryId(), cp.toCountryId(),
                    cp.authorityCountryId().equals(cp.toCountryId()) ? io.github.alexpitcher.borderlink.core.model.Clearance.ENTRY : io.github.alexpitcher.borderlink.core.model.Clearance.DEPARTURE);
        }
        if (m == null) {
            EquipmentInfo i = DashboardService.info(data, e);
            if (i.status() != io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.Status.CROSSING) return null;
            m = new Monitored(AutoCheckpoints.idFor(e.id()), i.authority(), i.origin(), i.destination(), i.clearance());
        }
        return scope.allowsCountry(m.authority()) ? m : null;
    }

    // ------------------------------------------------------------------ names

    /** Display names of the countries a page mentions: enough to read it, nothing about the rest. */
    private static Map<String, String> names(BorderLinkData data, List<BorderEvent> rows) {
        Map<String, String> out = new HashMap<>();
        for (BorderEvent e : rows) for (String id : new String[]{e.authorityCountryId(), e.fromCountryId(), e.toCountryId(), e.passportCountryId()}) {
            if (!id.isEmpty() && !out.containsKey(id)) out.put(id, data.definitions().country(id).map(Country::displayName).orElse(id));
        }
        return out;
    }

    private static Map<String, String> countryNames(BorderLinkData data, Iterable<String> ids) {
        Map<String, String> out = new HashMap<>();
        for (String id : ids) if (!id.isEmpty() && !out.containsKey(id)) out.put(id, data.definitions().country(id).map(Country::displayName).orElse(id));
        return out;
    }

    // ------------------------------------------------------------------ people and passports

    private static BmsResponse people(BorderLinkData data, Scope scope, BmsRequest.Profiles r) {
        record Acc(UUID id, String[] name, int[] events, int[] passports, long[] last) {}
        Map<UUID, Acc> by = new HashMap<>();
        String needle = text(r.text());
        for (BorderEvent e : data.ledger().all()) {   // oldest first, so the latest name wins
            if (!scope.allows(e)) continue;
            Acc a = by.computeIfAbsent(e.playerId(), id -> new Acc(id, new String[]{""}, new int[1], new int[1], new long[]{-1}));
            if (!e.playerName().isEmpty()) a.name()[0] = e.playerName();
            a.events()[0]++;
            a.last()[0] = Math.max(a.last()[0], e.epochMillisUtc());
        }
        for (PassportRecord p : data.passports().all()) {
            if (!scope.allowsCountry(p.countryId())) continue;
            Acc a = by.computeIfAbsent(p.holderId(), id -> new Acc(id, new String[]{""}, new int[1], new int[1], new long[]{-1}));
            if (a.name()[0].isEmpty()) a.name()[0] = p.holderName();
            a.passports()[0]++;
        }
        List<BmsResponse.PersonRow> rows = new ArrayList<>();
        for (Acc a : by.values()) {
            if (!needle.isEmpty() && !a.name()[0].toLowerCase(Locale.ROOT).contains(needle) && !a.id().toString().startsWith(needle)) continue;
            rows.add(new BmsResponse.PersonRow(a.id(), a.name()[0], a.events()[0], a.passports()[0], a.last()[0]));
        }
        rows.sort(Comparator.<BmsResponse.PersonRow>comparingLong(BmsResponse.PersonRow::lastEventMillis).reversed().thenComparing(BmsResponse.PersonRow::lastName, String.CASE_INSENSITIVE_ORDER));
        return new BmsResponse.People(window(rows, r.offset(), r.limit()));
    }

    private static BmsResponse profile(BorderLinkData data, Scope scope, UUID player, Env env) {
        String name = "";
        int[] counts = new int[4];
        List<BorderEvent> recent = new ArrayList<>();
        var page = data.ledger().query(scope, EventQuery.all(0, 10).withPlayer(player.toString()));
        for (BorderEvent e : data.ledger().all()) {
            if (!scope.allows(e) || !e.playerId().equals(player)) continue;
            counts[e.outcome().ordinal()]++;
            if (!e.playerName().isEmpty()) name = e.playerName();
        }
        recent.addAll(page.rows().stream().filter(e -> e.playerId().equals(player)).toList());
        List<BmsResponse.PassportRow> docs = new ArrayList<>();
        for (PassportRecord p : data.passports().forHolder(player)) {
            if (!scope.allowsCountry(p.countryId())) continue;
            docs.add(row(p, env));
            if (name.isEmpty()) name = p.holderName();
        }
        List<BmsResponse.AuthRow> auths = data.immigration().authorizations().forHolder(player).stream().filter(a -> scope.allowsCountry(a.issuerCountryId()))
                .map(a -> authRow(a, env)).sorted(Comparator.comparingLong(BmsResponse.AuthRow::validUntil).reversed()).limit(20).toList();
        List<BmsResponse.AlertRow> alerts = StayWatch.find(data.ledger().all(), scope, env.nowMillis(), player).stream().map(BmsService::alertRow).toList();
        if (docs.isEmpty() && recent.isEmpty() && auths.isEmpty()) return BmsResponse.Ack.fail("borderlink.bms.err.unknown_person");
        List<String> ids = new ArrayList<>();
        for (var a : auths) { ids.add(a.issuerCountryId()); ids.add(a.nationalityId()); }
        for (var a : alerts) ids.add(a.countryId());
        for (BorderEvent e : recent) { ids.add(e.authorityCountryId()); ids.add(e.fromCountryId()); ids.add(e.toCountryId()); }
        for (var d : docs) ids.add(d.countryId());
        return new BmsResponse.ProfileDetail(player, name, counts[Outcome.CLEARED.ordinal()], counts[Outcome.REFUSED.ordinal()],
                counts[Outcome.INTERRUPTED.ordinal()], counts[Outcome.ABANDONED.ordinal()], docs, recent, auths, alerts, countryNames(data, ids));
    }

    private static BmsResponse.PassportRow row(PassportRecord p, Env env) {
        int days = (int) Math.floorDiv(p.expiresAtTick() - env.gameTick(), TICKS_PER_DAY);
        return new BmsResponse.PassportRow(p.id(), p.serial(), p.holderId(), p.holderName(), p.countryId(), p.status(), days, p.statusNote());
    }

    private static BmsResponse passports(BorderLinkData data, Scope scope, BmsRequest.Passports r, Env env) {
        String needle = text(r.text());
        List<PassportRecord> all = new ArrayList<>();
        for (PassportRecord p : data.passports().all()) {
            if (!scope.allowsCountry(p.countryId())) continue;
            boolean valid = p.status() == PassportStatus.ACTIVE && !p.isExpiredAt(env.gameTick());
            if (r.status() == 1 && !valid) continue;
            if (r.status() == 2 && valid) continue;
            if (!needle.isEmpty() && !p.holderName().toLowerCase(Locale.ROOT).contains(needle) && !p.serial().toLowerCase(Locale.ROOT).contains(needle)
                    && !p.id().toString().startsWith(needle) && !p.holderId().toString().startsWith(needle)) continue;
            all.add(p);
        }
        all.sort(Comparator.comparingLong(PassportRecord::issuedAtTick).reversed().thenComparing(PassportRecord::serial));
        var page = window(all, r.offset(), r.limit());
        List<BmsResponse.PassportRow> rows = page.rows().stream().map(p -> row(p, env)).toList();
        return new BmsResponse.Passports(new Page<>(rows, page.total(), page.offset()), countryNames(data, rows.stream().map(BmsResponse.PassportRow::countryId).toList()));
    }

    private static BmsResponse revoke(BorderLinkData data, TerritoryService.Actor actor, BmsRequest.Revoke r, Env env) {
        PassportRecord p = data.passports().get(r.passport()).orElse(null);
        // A passport that does not exist and one the actor may not administer get the identical answer: foreign passports are not confirmed.
        if (p == null || !actor.canAdminister(p.countryId())) return BmsResponse.Ack.fail("borderlink.bms.err.unknown_passport");
        String note = clip(r.note(), MAX_NOTE);
        if (!data.passports().revoke(p.id(), env.gameTick(), note)) return BmsResponse.Ack.fail("borderlink.bms.err.not_valid");
        audit(data, actor, env, "revoked passport " + p.serial() + " of " + p.holderName() + (note.isEmpty() ? "" : " (" + note + ")"), p.countryId());
        return BmsResponse.Ack.ok("borderlink.bms.ok.revoked", p.serial());
    }

    // ------------------------------------------------------------------ travel authorizations and stays

    private static BmsResponse.AuthRow authRow(Authorization a, Env env) {
        return new BmsResponse.AuthRow(a.id(), a.kind(), a.issuerCountryId(), a.nationalityId(), a.holderId(), a.holderName(), a.statusAt(env.nowMillis()),
                a.used(), a.entries(), a.validFrom(), a.validUntil(), a.stayDays(), a.revokedBy(), a.revokedReason());
    }

    private static BmsResponse.AlertRow alertRow(StayWatch w) {
        return new BmsResponse.AlertRow(w.playerId(), w.playerName(), w.countryId(), w.enteredAtMillis(), w.stayUntilMillis(), w.basis());
    }

    /** Authorizations issued by a country the viewer may see; other countries' records are never listed. */
    private static BmsResponse authorizations(BorderLinkData data, Scope scope, BmsRequest.Authorizations r, Env env) {
        String needle = text(r.text());
        List<Authorization> all = new ArrayList<>();
        for (Authorization a : data.immigration().authorizations().all()) {
            if (!scope.allowsCountry(a.issuerCountryId())) continue;
            boolean usable = a.usableAt(env.nowMillis());
            if (r.status() == 1 && !usable) continue;
            if (r.status() == 2 && usable) continue;
            if (!needle.isEmpty() && !a.holderName().toLowerCase(Locale.ROOT).contains(needle) && !a.id().toString().startsWith(needle)
                    && !a.holderId().toString().startsWith(needle)) continue;
            all.add(a);
        }
        all.sort(Comparator.comparingLong(Authorization::issuedAt).reversed().thenComparing(a -> a.id().toString()));
        var page = window(all, r.offset(), r.limit());
        List<BmsResponse.AuthRow> rows = page.rows().stream().map(a -> authRow(a, env)).toList();
        List<String> ids = new ArrayList<>();
        for (var a : rows) { ids.add(a.issuerCountryId()); ids.add(a.nationalityId()); }
        return new BmsResponse.Authorizations(new Page<>(rows, page.total(), page.offset()), countryNames(data, ids));
    }

    private static BmsResponse revokeAuthorization(BorderLinkData data, TerritoryService.Actor actor, BmsRequest.RevokeAuthorization r, Env env) {
        var res = ImmigrationService.revoke(data, actor, r.id(), clip(r.note(), MAX_NOTE), env.nowMillis());
        if (res.ok()) return BmsResponse.Ack.ok("borderlink.bms.ok.auth_revoked");
        return BmsResponse.Ack.fail(switch (res.key()) {
            case "borderlink.imm.err.reason_needed" -> "borderlink.bms.err.reason_needed";
            case "borderlink.imm.err.already_revoked" -> "borderlink.bms.err.auth_not_valid";
            default -> "borderlink.bms.err.unknown_authorization";   // missing and not-yours are indistinguishable
        });
    }

    private static BmsResponse alerts(BorderLinkData data, Scope scope, BmsRequest.Alerts r, Env env) {
        List<BmsResponse.AlertRow> all = StayWatch.find(data.ledger().all(), scope, env.nowMillis(), null).stream().map(BmsService::alertRow).toList();
        var page = window(all, r.offset(), r.limit());
        return new BmsResponse.Alerts(page, countryNames(data, page.rows().stream().map(BmsResponse.AlertRow::countryId).toList()));
    }

    // ------------------------------------------------------------------ checkpoints

    private static BmsResponse gates(BorderLinkData data, TerritoryService.Actor actor, Scope scope, Env env, int offset) {
        var counts = data.ledger().perCheckpoint(scope, env.nowMillis(), 7);
        List<BmsResponse.GateRow> rows = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (Equipment e : data.territory().equipment().all()) {
            Monitored i = gateInfo(data, e, scope);
            if (i == null) continue;
            var cp = data.definitions().checkpoint(i.checkpointId());
            int[] c = counts.getOrDefault(i.checkpointId(), new int[4]);
            var ov = data.bms().overrideOf(e.id());
            rows.add(new BmsResponse.GateRow(e.id(), cp.map(x -> x.displayName()).orElse(""), e.dimension(), e.x(), e.y(), e.z(), i.authority(), i.origin(), i.destination(),
                    i.clearance(), data.bms().opsOf(e.id()), ov.map(BmsState.Override::byName).orElse(""), ov.map(BmsState.Override::sinceMillisUtc).orElse(0L),
                    env.livePhase().apply(e), data.bms().resetPending(e.id()), c[Outcome.CLEARED.ordinal()], c[Outcome.REFUSED.ordinal()],
                    c[Outcome.INTERRUPTED.ordinal()] + c[Outcome.ABANDONED.ordinal()],
                    data.territory().facilities().facilityOf(e.id()).map(f -> f.id()).orElse(BmsResponse.GateRow.NO_FACILITY),
                    data.territory().facilities().facilityOf(e.id()).map(f -> f.name()).orElse(""),
                    data.territory().facilities().membershipOf(e.id()).map(m -> m.number()).orElse(0)));
            ids.add(i.authority()); ids.add(i.origin()); ids.add(i.destination());
        }
        // A facility's lanes sit together, in lane-number order; gates in no facility follow, by name.
        rows.sort(Comparator.comparing((BmsResponse.GateRow g) -> g.facility().isEmpty() ? 1 : 0)
                .thenComparing(BmsResponse.GateRow::facility, String.CASE_INSENSITIVE_ORDER)
                .thenComparingInt(BmsResponse.GateRow::number)
                .thenComparing(BmsResponse.GateRow::name, String.CASE_INSENSITIVE_ORDER).thenComparing(g -> g.equipment().toString()));
        int total = rows.size();
        int from = Math.min(Math.max(0, offset), total);
        int to = Math.min(total, from + BmsResponse.Gates.PAGE);
        return new BmsResponse.Gates(new ArrayList<>(rows.subList(from, to)), to < total, countryNames(data, ids), total, from);
    }

    /** The gate, if it is a crossing the actor may operate. */
    private static Monitored operable(BorderLinkData data, TerritoryService.Actor actor, UUID equipment) {
        Equipment e = data.territory().equipment().get(equipment).orElse(null);
        return e == null ? null : gateInfo(data, e, scopeOf(actor));
    }

    private static BmsResponse setOps(BorderLinkData data, TerritoryService.Actor actor, BmsRequest.SetOps r, Env env) {
        Monitored i = operable(data, actor, r.equipment());
        if (i == null) return BmsResponse.Ack.fail("borderlink.bms.err.unknown_gate");
        if (!data.bms().setOps(r.equipment(), r.ops(), actor.name(), env.nowMillis())) return BmsResponse.Ack.fail("borderlink.bms.err.no_change");
        String name = data.definitions().checkpoint(i.checkpointId()).map(c -> c.displayName()).orElse(r.equipment().toString());
        audit(data, actor, env, "set gate " + name + " to " + r.ops().name().toLowerCase(Locale.ROOT), i.authority());
        return BmsResponse.Ack.ok("borderlink.bms.ok.ops_" + r.ops().name().toLowerCase(Locale.ROOT), name);
    }

    private static BmsResponse reset(BorderLinkData data, TerritoryService.Actor actor, BmsRequest.Reset r, Env env) {
        Monitored i = operable(data, actor, r.equipment());
        if (i == null) return BmsResponse.Ack.fail("borderlink.bms.err.unknown_gate");
        data.bms().requestReset(r.equipment());
        String name = data.definitions().checkpoint(i.checkpointId()).map(c -> c.displayName()).orElse(r.equipment().toString());
        audit(data, actor, env, "requested a safe reset of gate " + name, i.authority());
        return BmsResponse.Ack.ok("borderlink.bms.ok.reset", name);
    }

    /** The lanes of a facility the actor sees, or null when it is unknown. Empty means none of them is operable by this actor. */
    private static List<UUID> lanesOf(BorderLinkData data, UUID facility) {
        return data.territory().facilities().get(facility).isPresent() ? data.territory().facilities().membersOf(facility) : null;
    }

    private static BmsResponse facilityOps(BorderLinkData data, TerritoryService.Actor actor, BmsRequest.FacilityOps r, Env env) {
        List<UUID> lanes = lanesOf(data, r.facility());
        if (lanes == null || lanes.isEmpty()) return BmsResponse.Ack.fail("borderlink.bms.err.unknown_facility");
        List<Monitored> infos = new ArrayList<>();
        for (UUID id : lanes) {
            Monitored i = operable(data, actor, id);
            if (i == null) return BmsResponse.Ack.fail("borderlink.bms.err.facility_scope");   // all or nothing: never half a facility
            infos.add(i);
        }
        int changed = 0;
        for (UUID id : lanes) if (data.bms().setOps(id, r.ops(), actor.name(), env.nowMillis())) changed++;
        if (changed == 0) return BmsResponse.Ack.fail("borderlink.bms.err.no_change");
        String name = data.territory().facilities().get(r.facility()).map(f -> f.name()).orElse("");
        audit(data, actor, env, "set facility " + name + " (" + lanes.size() + " lanes) to " + r.ops().name().toLowerCase(Locale.ROOT), infos.get(0).authority());
        return BmsResponse.Ack.ok("borderlink.bms.ok.facility_ops_" + r.ops().name().toLowerCase(Locale.ROOT), name, String.valueOf(lanes.size()));
    }

    private static BmsResponse facilityReset(BorderLinkData data, TerritoryService.Actor actor, BmsRequest.FacilityReset r, Env env) {
        List<UUID> lanes = lanesOf(data, r.facility());
        if (lanes == null || lanes.isEmpty()) return BmsResponse.Ack.fail("borderlink.bms.err.unknown_facility");
        Monitored first = null;
        for (UUID id : lanes) {
            Monitored i = operable(data, actor, id);
            if (i == null) return BmsResponse.Ack.fail("borderlink.bms.err.facility_scope");
            if (first == null) first = i;
        }
        for (UUID id : lanes) data.bms().requestReset(id);
        String name = data.territory().facilities().get(r.facility()).map(f -> f.name()).orElse("");
        audit(data, actor, env, "requested a safe reset of facility " + name + " (" + lanes.size() + " lanes)", first.authority());
        return BmsResponse.Ack.ok("borderlink.bms.ok.facility_reset", name, String.valueOf(lanes.size()));
    }

    // ------------------------------------------------------------------ audit, export

    private static BmsResponse audit(BorderLinkData data, TerritoryService.Actor actor, BmsRequest.Audit r) {
        var entries = data.territory().audit().latestVisibleTo(500, actor.authorized(), actor.countries());
        List<BmsResponse.AuditRow> rows = entries.stream().map(a -> new BmsResponse.AuditRow(a.epochMillisUtc(), a.actorName(), a.summary())).toList();
        return new BmsResponse.AuditPage(window(rows, r.offset(), r.limit()));
    }

    private static void audit(BorderLinkData data, TerritoryService.Actor actor, Env env, String summary, String country) {
        data.territory().audit().add(env.nowMillis(), actor.id(), actor.name(), "BMS: " + summary, country.isEmpty() ? List.of() : List.of(country));
    }

    /**
     * One export in progress. The first page freezes the matching rows (newest first, as the register shows them), so events arriving
     * or being pruned while the administrator's client fetches the later pages can neither duplicate nor skip a row; every row in the
     * file is a row that matched when the export started. Bounded by {@link #MAX_EXPORT_ROWS} per export and dropped when the last
     * page is read, when the administrator closes the screen, or when the scope they hold changes.
     */
    private record ExportSnapshot(Scope scope, List<BorderEvent> rows, boolean capped) {}

    private static final Map<UUID, ExportSnapshot> EXPORTS = new HashMap<>();

    /** Drop an administrator's export in progress (they closed the screen or left). */
    public static void endSession(UUID actor) { synchronized (EXPORTS) { EXPORTS.remove(actor); } }

    public static void endAllSessions() { synchronized (EXPORTS) { EXPORTS.clear(); } }

    private static BmsResponse export(BorderLinkData data, TerritoryService.Actor actor, Scope scope, BmsRequest.Export r, Env env) {
        ExportSnapshot snap;
        synchronized (EXPORTS) {
            if (r.offset() <= 0) {
                List<BorderEvent> all = data.ledger().matching(scope, r.query(), MAX_EXPORT_ROWS + 1);
                boolean capped = all.size() > MAX_EXPORT_ROWS;
                snap = new ExportSnapshot(scope, capped ? List.copyOf(all.subList(0, MAX_EXPORT_ROWS)) : List.copyOf(all), capped);
                EXPORTS.put(actor.id(), snap);
                audit(data, actor, env, "exported " + snap.rows().size() + " register row(s) to CSV" + (capped ? " (capped)" : ""),
                        actor.authorized() ? "" : actor.countries().stream().sorted().findFirst().orElse(""));
            } else {
                snap = EXPORTS.get(actor.id());
                // No snapshot (the server restarted, the screen was closed, another export replaced it) or the viewer's scope changed
                // meanwhile: say so instead of guessing where to continue.
                if (snap == null || !snap.scope().equals(scope)) return BmsResponse.Ack.fail("borderlink.bms.err.export_expired");
            }
            int from = Math.min(Math.max(0, r.offset()), snap.rows().size());
            int to = Math.min(snap.rows().size(), from + BmsRequest.EXPORT_PAGE);
            StringBuilder b = new StringBuilder();
            if (from == 0) b.append(Csv.HEADER).append("\r\n");
            for (BorderEvent e : snap.rows().subList(from, to)) b.append(Csv.row(e)).append("\r\n");
            boolean done = to >= snap.rows().size();
            if (done) EXPORTS.remove(actor.id());
            return new BmsResponse.ExportChunk(b.toString(), to, snap.rows().size(), done, snap.capped());
        }
    }

    // ------------------------------------------------------------------ helpers

    private static <T> Page<T> window(List<T> all, int offset, int limit) {
        int lim = Math.min(BmsRequest.MAX_PAGE, Math.max(1, limit));
        int from = Math.min(Math.max(0, offset), all.size());
        return new Page<>(all.subList(from, Math.min(all.size(), from + lim)), all.size(), from);
    }

    private static String text(String s) { return s == null ? "" : clip(s.strip().toLowerCase(Locale.ROOT), EventQuery.MAX_TEXT); }

    private static String clip(String s, int max) { return s == null ? "" : s.length() > max ? s.substring(0, max) : s; }
}
