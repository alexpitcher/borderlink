package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.EquipmentInfo;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.Status;
import io.github.alexpitcher.borderlink.core.dashboard.Reply;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Everything the dashboard does on the server, free of networking so it can be tested directly: build the snapshot an
 * admin sees, and execute the {@link Request}s they send. Authorisation is decided by the caller from the live player and
 * handed in as an {@link TerritoryService.Actor}; every operation re-checks it.
 */
public final class DashboardService {

    private DashboardService() {}

    // ------------------------------------------------------------------ snapshot

    /**
     * @param stillPresent asks the world whether a registered machine's block is still standing. Called only for machines in
     *                     chunks that are already loaded (it must say "present" for anything it cannot see), and only here,
     *                     when an admin opens or refreshes the dashboard: never per tick, never by scanning the world.
     */
    public static DashboardSnapshot snapshot(BorderLinkData data, PresetCatalog presets, String dimension, int playerX, int playerZ,
                                             Predicate<Equipment> stillPresent) {
        // Forget machines whose block has gone (broken by something that bypassed onRemove, e.g. world edit tools).
        for (Equipment e : data.territory().equipment().all()) {
            if (!stillPresent.test(e)) EquipmentSync.forget(data, e.id());
        }
        var defs = data.definitions();
        var map = data.territory().map();
        var equipmentAll = data.territory().equipment().all();

        List<DashboardSnapshot.CountryInfo> countries = new ArrayList<>();
        for (Country c : defs.countries().values().stream().sorted(Comparator.comparing(Country::displayName, String.CASE_INSENSITIVE_ORDER)).toList()) {
            if (countries.size() >= DashboardSnapshot.MAX_COUNTRIES) break;
            int passports = (int) data.passports().all().stream().filter(p -> p.countryId().equals(c.id())).count();
            var block = TerritoryService.removalBlock(data, c.id());
            int homed = 0;
            for (Equipment e : equipmentAll) if (countryOf(data, e).equals(c.id())) homed++;
            countries.add(new DashboardSnapshot.CountryInfo(c.id(), c.displayName(), c.code(), c.colour(), c.languages(), c.flag(),
                    map.regionsOf(c.id()).size(), homed, passports, block.isEmpty(), block.orElse("")));
        }

        List<DashboardSnapshot.PresetInfo> presetInfos = new ArrayList<>();
        for (CountryPreset p : presets.all()) {
            if (presetInfos.size() >= DashboardSnapshot.MAX_PRESETS) break;
            Country c = p.country();
            presetInfos.add(new DashboardSnapshot.PresetInfo(c.id(), c.displayName(), c.code(), c.colour(), c.languages(), c.flag(), p.source(),
                    defs.country(c.id()).isPresent()));
        }

        List<EquipmentInfo> infos = new ArrayList<>();
        for (Equipment e : equipmentAll) infos.add(info(data, e));
        // When there is more than fits: unresolved machines first (they need the admin), then those nearest the admin.
        infos.sort(Comparator.<EquipmentInfo>comparingInt(i -> i.status() == Status.NEEDS_DIRECTION ? 0 : 1)
                .thenComparingLong(i -> i.dimension().equals(dimension) ? dist2(i.x(), i.z(), playerX, playerZ) : Long.MAX_VALUE));
        boolean truncated = infos.size() > DashboardSnapshot.MAX_EQUIPMENT;
        if (truncated) infos = new ArrayList<>(infos.subList(0, DashboardSnapshot.MAX_EQUIPMENT));

        List<DashboardSnapshot.AuditInfo> audit = new ArrayList<>();
        for (var a : data.territory().audit().latest(DashboardSnapshot.MAX_AUDIT)) audit.add(new DashboardSnapshot.AuditInfo(a.epochMillisUtc(), a.actorName(), a.summary()));

        return new DashboardSnapshot(map.revision(), dimension, playerX, playerZ, countries, presetInfos, map.regions(), infos, truncated, audit);
    }

    private static long dist2(int x, int z, int px, int pz) {
        long dx = (long) x - px, dz = (long) z - pz;
        return dx * dx + dz * dz;
    }

    private static String countryOf(BorderLinkData data, Equipment e) {
        Assignment a = BorderLinkServices.equipmentTypes().assign(data.territory().map(), e, id -> data.definitions().country(id).isPresent());
        if (a instanceof Assignment.Home h) return h.country();
        if (a instanceof Assignment.Border b) return b.to();
        return "";
    }

    static EquipmentInfo info(BorderLinkData data, Equipment e) {
        Assignment a = BorderLinkServices.equipmentTypes().assign(data.territory().map(), e, id -> data.definitions().country(id).isPresent());
        Status status;
        String from = "", to = "";
        boolean choice = false;
        if (a instanceof Assignment.Border b) {
            status = Status.BORDER; from = b.from(); to = b.to(); choice = b.byOverride();
        } else if (a instanceof Assignment.Home h) {
            status = Status.HOME; to = h.country();
        } else {
            Assignment.Unassigned u = (Assignment.Unassigned) a;
            switch (u.reason()) {
                case NEEDS_DIRECTION -> {
                    status = Status.NEEDS_DIRECTION;
                    if (u.knownIsEntrySide()) from = u.knownCountry(); else to = u.knownCountry();
                }
                case NOT_A_BORDER -> { status = Status.NOT_BORDER; to = u.knownCountry(); }
                case UNKNOWN_TYPE -> status = Status.UNKNOWN_TYPE;
                default -> status = Status.OUTSIDE;
            }
        }
        return new EquipmentInfo(e.id(), e.type(), e.dimension(), e.x(), e.y(), e.z(), status, from, to, choice);
    }

    // ------------------------------------------------------------------ requests

    /** Execute one request. The caller sends the admin a fresh snapshot afterwards whatever the outcome. */
    public static Reply handle(BorderLinkData data, PresetCatalog presets, TerritoryService.Actor actor, Request request, long nowMillisUtc) {
        if (!actor.authorized()) return Reply.fail("borderlink.dash.err.unauthorized");
        if (request instanceof Request.Close) return Reply.ok("borderlink.dash.ok.refreshed");
        if (request instanceof Request.Refresh) return Reply.ok("borderlink.dash.ok.refreshed");
        if (request instanceof Request.ApplyEdits r) return reply(TerritoryService.applyEdits(data, actor, r.revision(), r.edits(), nowMillisUtc), "borderlink.dash.ok.saved", String.valueOf(r.edits().size()));
        if (request instanceof Request.AddCountry r) {
            var res = TerritoryService.addCountry(data, presets, actor, r.presetId(), nowMillisUtc);
            String name = presets.get(r.presetId()).map(p -> p.country().displayName()).orElse(r.presetId());
            return reply(res, "borderlink.dash.ok.country_added", name);
        }
        if (request instanceof Request.RemoveCountry r) {
            String name = data.definitions().country(r.countryId()).map(Country::displayName).orElse(r.countryId());
            return reply(TerritoryService.removeCountry(data, actor, r.countryId(), nowMillisUtc), "borderlink.dash.ok.country_removed", name);
        }
        if (request instanceof Request.ResolveGate r) return reply(TerritoryService.resolveGate(data, actor, r.equipmentId(), r.from(), r.to(), nowMillisUtc), "borderlink.dash.ok.gate_set");
        if (request instanceof Request.ClearGateChoice r) return reply(TerritoryService.clearGateChoice(data, actor, r.equipmentId(), nowMillisUtc), "borderlink.dash.ok.gate_cleared");
        return Reply.fail("borderlink.dash.err.unknown_request");
    }

    private static Reply reply(TerritoryService.Result r, String okKey, String... okArgs) {
        if (r.ok()) return Reply.ok(okKey, okArgs);
        if (r.failure() == TerritoryService.Failure.TERRITORY) return Reply.fail("borderlink.dash.err." + r.rejection().name().toLowerCase(java.util.Locale.ROOT), r.detail());
        return Reply.fail("borderlink.dash.err." + r.failure().name().toLowerCase(java.util.Locale.ROOT), r.detail());
    }
}
