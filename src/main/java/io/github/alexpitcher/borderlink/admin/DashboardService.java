package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.EquipmentInfo;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.Status;
import io.github.alexpitcher.borderlink.core.dashboard.Reply;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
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
    public static DashboardSnapshot snapshot(BorderLinkData data, PresetCatalog presets, TerritoryService.Actor viewer, String dimension,
                                             int playerX, int playerZ, List<DashboardSnapshot.PlayerInfo> onlinePlayers,
                                             Predicate<Equipment> stillPresent) {
        // Forget machines whose block has gone (broken by something that bypassed onRemove, e.g. world edit tools).
        for (Equipment e : data.territory().equipment().all()) {
            if (!stillPresent.test(e)) EquipmentSync.forget(data, e.id());
        }
        var defs = data.definitions();
        var map = data.territory().map();
        // One dashboard is one dimension's network: another dimension's machines, territory and countries are not sent at all.
        var equipmentAll = data.territory().equipment().all().stream().filter(e -> e.dimension().equals(dimension)).toList();
        var inDimension = countriesIn(data, dimension);

        List<DashboardSnapshot.CountryInfo> countries = new ArrayList<>();
        for (Country c : defs.countries().values().stream().filter(c -> inDimension.contains(c.id()))
                .sorted(Comparator.comparing(Country::displayName, String.CASE_INSENSITIVE_ORDER)).toList()) {
            if (countries.size() >= DashboardSnapshot.MAX_COUNTRIES) break;
            // Administrative figures (passports issued, who administers) are only for the people who administer this country.
            boolean mine = viewer.canAdminister(c.id());
            int passports = mine ? (int) data.passports().all().stream().filter(p -> p.countryId().equals(c.id())).count() : DashboardSnapshot.HIDDEN;
            var block = TerritoryService.removalBlock(data, c.id());
            int homed = 0;
            for (Equipment e : equipmentAll) if (countryOf(data, e).equals(c.id())) homed++;
            List<DashboardSnapshot.PlayerInfo> admins = new ArrayList<>();
            if (mine) for (var a : data.territory().admins().of(c.id())) admins.add(new DashboardSnapshot.PlayerInfo(a.id(), a.name()));
            int zones = (int) map.regionsOf(c.id()).stream().filter(r -> r.dimension().equals(dimension)).count();
            countries.add(new DashboardSnapshot.CountryInfo(c, zones, homed, passports, mine && block.isEmpty(), mine ? block.orElse("") : "", admins));
        }

        List<DashboardSnapshot.PresetInfo> presetInfos = new ArrayList<>();
        for (CountryPreset p : presets.all()) {
            if (presetInfos.size() >= DashboardSnapshot.MAX_PRESETS) break;
            Country c = p.country();
            presetInfos.add(new DashboardSnapshot.PresetInfo(c, p.source(), defs.country(c.id()).isPresent()));
        }

        List<EquipmentInfo> infos = new ArrayList<>();
        for (Equipment e : equipmentAll) infos.add(redact(info(data, e), viewer));
        // When there is more than fits: unresolved machines first (they need the admin), then those nearest the admin.
        infos.sort(Comparator.<EquipmentInfo>comparingInt(i -> i.status() == Status.NEEDS_DIRECTION || i.status() == Status.INVALID_SETTING ? 0 : 1)
                .thenComparingLong(i -> dist2(i.x(), i.z(), playerX, playerZ)));
        boolean truncated = infos.size() > DashboardSnapshot.MAX_EQUIPMENT;
        if (truncated) infos = new ArrayList<>(infos.subList(0, DashboardSnapshot.MAX_EQUIPMENT));

        List<DashboardSnapshot.AuditInfo> audit = new ArrayList<>();
        for (var a : data.territory().audit().latestVisibleTo(DashboardSnapshot.MAX_AUDIT, viewer.authorized(), viewer.countries())) audit.add(new DashboardSnapshot.AuditInfo(a.epochMillisUtc(), a.actorName(), a.summary()));

        // The online-player list exists only to appoint administrators, which only a global administrator may do.
        List<DashboardSnapshot.PlayerInfo> players = !viewer.authorized() ? List.of()
                : onlinePlayers.size() > DashboardSnapshot.MAX_PLAYERS ? onlinePlayers.subList(0, DashboardSnapshot.MAX_PLAYERS) : onlinePlayers;
        var who = new DashboardSnapshot.Viewer(viewer.authorized(), viewer.countries());
        return new DashboardSnapshot(map.revision(), dimension, playerX, playerZ, who, countries, presetInfos, map.regions().stream().filter(r -> r.dimension().equals(dimension)).toList(), infos, truncated, players, audit);
    }

    /**
     * What a viewer who does not administer a machine's country (or the authority running it) may know about it: that it
     * is there and what kind of thing it is (public geography), not how its owners configured it.
     */
    static EquipmentInfo redact(EquipmentInfo e, TerritoryService.Actor viewer) {
        if (viewer.authorized() || viewer.canAdminister(e.location()) || (!e.authority().isEmpty() && viewer.canAdminister(e.authority()))) return e;
        return new EquipmentInfo(e.id(), e.type(), e.dimension(), e.x(), e.y(), e.z(), e.status() == Status.CROSSING ? Status.CROSSING : e.status(),
                e.location(), "", "", "", Clearance.ENTRY, io.github.alexpitcher.borderlink.core.territory.GateSetting.NONE, false);
    }

    /**
     * The countries this dimension's network can see and change: those with territory or a machine here, and those placed nowhere yet
     * (they have no dimension until placed). A country whose only footprint is in another dimension belongs to that dimension's network.
     */
    static java.util.Set<String> countriesIn(BorderLinkData data, String dimension) {
        java.util.Set<String> here = new java.util.HashSet<>(), elsewhere = new java.util.HashSet<>();
        for (var r : data.territory().map().regions()) (r.dimension().equals(dimension) ? here : elsewhere).add(r.countryId());
        for (Equipment e : data.territory().equipment().all()) {
            String country = countryOf(data, e);
            if (!country.isEmpty()) (e.dimension().equals(dimension) ? here : elsewhere).add(country);
        }
        java.util.Set<String> out = new java.util.HashSet<>(here);
        for (Country c : data.definitions().countries().values()) if (!elsewhere.contains(c.id())) out.add(c.id());
        return out;
    }

    private static long dist2(int x, int z, int px, int pz) {
        long dx = (long) x - px, dz = (long) z - pz;
        return dx * dx + dz * dz;
    }

    private static String countryOf(BorderLinkData data, Equipment e) {
        Assignment a = BorderLinkServices.equipmentTypes().assign(data.territory().map(), e, id -> data.definitions().country(id).isPresent());
        if (a instanceof Assignment.Home h) return h.country();
        if (a instanceof Assignment.Crossing c) return c.location();
        if (a instanceof Assignment.Unassigned u) return u.location();
        return "";
    }

    static EquipmentInfo info(BorderLinkData data, Equipment e) {
        Assignment a = BorderLinkServices.equipmentTypes().assign(data.territory().map(), e, id -> data.definitions().country(id).isPresent());
        if (a instanceof Assignment.Crossing c) {
            return new EquipmentInfo(e.id(), e.type(), e.dimension(), e.x(), e.y(), e.z(), Status.CROSSING, c.location(), c.authority(),
                    c.origin(), c.destination(), c.clearance(), e.setting(), c.basis() == Assignment.Basis.ADMIN_SETTING);
        }
        if (a instanceof Assignment.Home h) {
            return new EquipmentInfo(e.id(), e.type(), e.dimension(), e.x(), e.y(), e.z(), Status.HOME, h.country(), h.country(), "", "",
                    Clearance.ENTRY, e.setting(), false);
        }
        Assignment.Unassigned u = (Assignment.Unassigned) a;
        Status status = switch (u.reason()) {
            case NEEDS_DIRECTION -> Status.NEEDS_DIRECTION;
            case INVALID_SETTING -> Status.INVALID_SETTING;
            case UNKNOWN_TYPE -> Status.UNKNOWN_TYPE;
            case OUTSIDE_ANY_COUNTRY -> Status.OUTSIDE;
        };
        return new EquipmentInfo(e.id(), e.type(), e.dimension(), e.x(), e.y(), e.z(), status, u.location(), "", "", "", Clearance.ENTRY, e.setting(), false);
    }

    // ------------------------------------------------------------------ requests

    /**
     * Execute one request for the network of {@code dimension} (where the admin's dashboard was opened). Anything that names another
     * dimension's territory, machine or country is refused up front rather than silently acted on.
     * The caller sends the admin a fresh snapshot afterwards whatever the outcome.
     */
    public static Reply handle(BorderLinkData data, PresetCatalog presets, TerritoryService.Actor actor, String dimension, Request request, long nowMillisUtc,
                               Function<UUID, Optional<String>> playerNames) {
        if (!actor.any()) return Reply.fail("borderlink.dash.err.unauthorized");
        if (request instanceof Request.Close) return Reply.ok("borderlink.dash.ok.refreshed");
        if (request instanceof Request.Refresh) return Reply.ok("borderlink.dash.ok.refreshed");
        if (crossesDimension(data, dimension, request)) return Reply.fail("borderlink.dash.err.other_dimension");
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
        if (request instanceof Request.SaveCountry r) {
            var res = TerritoryService.saveCountry(data, actor, r.countryId(), r.draft(), nowMillisUtc);
            return reply(res, r.countryId().isEmpty() ? "borderlink.dash.ok.country_created" : "borderlink.dash.ok.country_saved", r.draft().displayName());
        }
        if (request instanceof Request.AddAdmin r) {
            String name = playerNames.apply(r.player()).orElse("");
            return reply(TerritoryService.addAdmin(data, actor, r.countryId(), r.player(), name, nowMillisUtc), "borderlink.dash.ok.admin_added", name);
        }
        if (request instanceof Request.RemoveAdmin r) return reply(TerritoryService.removeAdmin(data, actor, r.countryId(), r.player(), nowMillisUtc), "borderlink.dash.ok.admin_removed");
        if (request instanceof Request.ConfigureGate r) {
            return reply(TerritoryService.configureGate(data, actor, r.equipmentId(), r.direction(), r.foreign(), r.authority(), r.lane(), nowMillisUtc), "borderlink.dash.ok.gate_set");
        }
        if (request instanceof Request.ClearGateChoice r) return reply(TerritoryService.clearGateChoice(data, actor, r.equipmentId(), nowMillisUtc), "borderlink.dash.ok.gate_cleared");
        return Reply.fail("borderlink.dash.err.unknown_request");
    }

    private static boolean crossesDimension(BorderLinkData data, String dimension, Request request) {
        var visible = countriesIn(data, dimension);
        if (request instanceof Request.ApplyEdits r) {
            for (var edit : r.edits()) {
                if (edit instanceof io.github.alexpitcher.borderlink.core.territory.Edit.Add a && !a.dimension().equals(dimension)) return true;
                String regionId = edit instanceof io.github.alexpitcher.borderlink.core.territory.Edit.Reshape s ? s.regionId()
                        : edit instanceof io.github.alexpitcher.borderlink.core.territory.Edit.Remove d ? d.regionId() : null;
                if (regionId != null && data.territory().map().region(regionId).map(x -> !x.dimension().equals(dimension)).orElse(false)) return true;
            }
            return false;
        }
        if (request instanceof Request.RemoveCountry r) return !visibleOrNew(data, visible, r.countryId());
        if (request instanceof Request.SaveCountry r) return !r.countryId().isEmpty() && !visibleOrNew(data, visible, r.countryId());
        if (request instanceof Request.AddAdmin r) return !visibleOrNew(data, visible, r.countryId());
        if (request instanceof Request.RemoveAdmin r) return !visibleOrNew(data, visible, r.countryId());
        if (request instanceof Request.ConfigureGate r) {
            return machineElsewhere(data, dimension, r.equipmentId()) || !visibleOrNew(data, visible, r.foreign()) || !visibleOrNew(data, visible, r.authority());
        }
        if (request instanceof Request.ClearGateChoice r) return machineElsewhere(data, dimension, r.equipmentId());
        return false;
    }

    /** A blank or unknown id is not a cross-dimension reference (the territory rules reject unknown ids themselves). */
    private static boolean visibleOrNew(BorderLinkData data, java.util.Set<String> visible, String countryId) {
        return countryId == null || countryId.isEmpty() || data.definitions().country(countryId).isEmpty() || visible.contains(countryId);
    }

    private static boolean machineElsewhere(BorderLinkData data, String dimension, UUID id) {
        return data.territory().equipment().get(id).map(e -> !e.dimension().equals(dimension)).orElse(false);
    }

    private static Reply reply(TerritoryService.Result r, String okKey, String... okArgs) {
        if (r.ok()) return Reply.ok(okKey, okArgs);
        if (r.failure() == TerritoryService.Failure.TERRITORY) return Reply.fail("borderlink.dash.err." + r.rejection().name().toLowerCase(java.util.Locale.ROOT), r.detail());
        return Reply.fail("borderlink.dash.err." + r.failure().name().toLowerCase(java.util.Locale.ROOT), r.detail());
    }
}
