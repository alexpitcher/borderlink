package io.github.alexpitcher.borderlink.api;

import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Read-only view of BorderLink's countries, borders and administrators for other mods. Server side only; call it from the server thread. Every call
 * reads the live state, so keep the {@link BorderLinkApi} only as long as the server runs.
 *
 * <p><b>Version.</b> {@link #API_VERSION} changes only by a deliberate decision: the major number when something existing is removed or changes
 * meaning, the minor number when something is added. A consumer checks {@link #isCompatible(int)} once at startup.
 *
 * <p><b>Overlap rule.</b> Regions of <em>different</em> countries never overlap (the server refuses the edit), so a position is in at most one country.
 * Regions of the same country may overlap and are one territory. A position in no region is in no country: {@link #countryAt} returns {@code ""}.
 *
 * <p><b>Edges.</b> A region covers whole block columns and both of its corner coordinates are inside it. A line is measured between the centres of its
 * two end block columns. See {@link #crossings}.
 */
public final class BorderLinkApi {

    /** Incremented on a breaking change. */
    public static final int API_MAJOR = 1;
    /** Incremented when something is added; resets to 0 with a new major. */
    public static final int API_MINOR = 4;
    /** {@code major * 1000 + minor}, for a single comparison. */
    public static final int API_VERSION = API_MAJOR * 1000 + API_MINOR;

    private final MinecraftServer server;

    private BorderLinkApi(MinecraftServer server) { this.server = server; }

    public static BorderLinkApi of(MinecraftServer server) {
        return new BorderLinkApi(java.util.Objects.requireNonNull(server, "server"));
    }

    /** True when a consumer written against {@code requiredVersion} (a value of {@link #API_VERSION}) can run: same major, and this build is not older. */
    public static boolean isCompatible(int requiredVersion) {
        return requiredVersion / 1000 == API_MAJOR && requiredVersion <= API_VERSION;
    }

    private BorderView view() {
        BorderLinkData d = BorderLinkData.get(server);
        return new BorderView(d.definitions().countries(), d.territory().map(), d.territory().admins());
    }

    // ---- #230 countries, regions, administrators

    /** Every country, ordered by id. */
    public List<ApiCountry> countries() { return view().countries(); }

    public Optional<ApiCountry> country(String id) { return view().country(id); }

    /** Every territory region in the given dimension, or all dimensions when {@code dimension} is null. Ordered by creation. */
    public List<ApiRegion> regions(String dimension) { return view().regions(dimension); }

    /** The ids of the countries this player administers (not counting global administrators, see {@link #isGlobalAdministrator}). */
    public Set<String> countriesAdministeredBy(UUID player) { return view().administeredBy(player); }

    /** Whether this player is named an administrator of that country. A global administrator is not automatically named. */
    public boolean isCountryAdministrator(UUID player, String countryId) { return view().isAdministrator(player, countryId); }

    /** Whether the live player is a BorderLink administrator over every country (operator level or the singleplayer owner). */
    public boolean isGlobalAdministrator(ServerPlayer player) { return Authorization.isAdmin(player); }

    // ---- #233 border control points

    /** The gates that currently check a border crossing in the given dimension (null = all), ordered by position. See {@link ApiControlPoint}. */
    public List<ApiControlPoint> controlPoints(String dimension) {
        BorderLinkData d = BorderLinkData.get(server);
        var types = io.github.alexpitcher.borderlink.BorderLinkServices.equipmentTypes();
        var all = d.territory().equipment().all().stream().filter(e -> dimension == null || e.dimension().equals(dimension)).toList();
        return ControlPoints.of(all, e -> types.assign(d.territory().map(), e, id -> d.definitions().country(id).isPresent()), d.bms()::opsOf);
    }

    // ---- #229 advisories

    /** The advisories in force now, ordered by id: a closed or maintenance crossing, each with a translation key, arguments and a start time. Read-only. */
    public List<ApiAdvisory> advisories() {
        BorderLinkData d = BorderLinkData.get(server);
        return Advisories.of(controlPoints(null), id -> d.bms().overrideOf(id),
                cid -> d.definitions().country(cid).map(io.github.alexpitcher.borderlink.core.model.Country::displayName).orElse(cid));
    }

    // ---- #234 approvals for international services (ADR 0016)

    /** Every country's approval for the service, ordered by country id. Empty when it was never requested. */
    public List<ApiApproval> approvals(String serviceId) {
        return BorderLinkData.get(server).approvals().forService(serviceId).stream().map(BorderLinkApi::toApi).toList();
    }

    /**
     * True only when <b>every country in {@code requiredCountryIds}</b> (the countries your route crosses: you supply the complete current set) has approved the
     * service. Fails closed: an empty set, a country never asked, or one asked but dropped is not cleared. Recompute the set whenever the route changes. It never
     * changes by itself; listen for {@code APPROVAL_*} events. For a single border use {@link #mayEnter}.
     */
    public boolean isCleared(String serviceId, java.util.Collection<String> requiredCountryIds) { return BorderLinkData.get(server).approvals().cleared(serviceId, requiredCountryIds); }

    /**
     * The rule for entering a country: a service may enter it only while that country has approved it. Not asked, requested, denied and withdrawn all mean
     * no. Check this before a service departs towards a country and again at each border; a service must not enter a country for which it is false.
     */
    public boolean mayEnter(String serviceId, String countryId) { return BorderLinkData.get(server).approvals().mayEnter(serviceId, countryId); }

    /**
     * Ask each of these countries to approve a service. Unknown countries are ignored; a country that already approved is left as it is; one that denied or
     * withdrew is asked again. A mod can only <em>ask</em>: answers come from that country's administrators in BorderLink. {@code serviceId} is yours to choose
     * (up to 64 characters, stable for the life of the service). Posts {@code APPROVAL_REQUESTED} per country.
     *
     * @return what happened, including every country that could <em>not</em> be asked (unknown, or the approval store is full). If {@link ApiApprovalRequest#complete()}
     *         is false the service is only partly asked: do not run it across those borders.
     */
    public ApiApprovalRequest requestApprovals(String serviceId, java.util.Collection<String> countryIds, String requestedBy) {
        var o = io.github.alexpitcher.borderlink.admin.ServiceApprovalService.request(BorderLinkData.get(server), serviceId, countryIds, requestedBy, System.currentTimeMillis());
        return new ApiApprovalRequest(o.changed(), o.unknown(), o.notStored());
    }

    /**
     * Forget a service's approvals once the service no longer exists. Only for a service id your mod created. Posts {@code APPROVAL_REMOVED} per country, so
     * everything that cached an approval for it can drop it. Records are otherwise kept until this, a global administrator, or the country's deletion removes them.
     */
    public boolean forgetService(String serviceId) { return BorderLinkData.get(server).approvals().clear(serviceId) > 0; }

    private static ApiApproval toApi(io.github.alexpitcher.borderlink.core.service.ServiceApprovals.Approval a) {
        return new ApiApproval(a.serviceId(), a.countryId(), ApiApproval.State.valueOf(a.state().name()), a.requestedBy(), a.requestedAt(), a.decidedBy(), a.decidedAt(), a.reason());
    }

    // ---- #232 where is this

    /** The country owning the block column, or {@code ""} when it is in none. */
    public String countryAt(String dimension, int x, int z) { return view().countryAt(dimension, x, z); }

    /** The countries with territory inside the inclusive area (corners in any order), ordered by id. Empty when it touches none. */
    public Set<String> countriesIn(String dimension, int x1, int z1, int x2, int z2) { return view().countriesIn(dimension, x1, z1, x2, z2); }

    /**
     * Every change of country along the straight line between two block columns, in order from the first to the second. Includes passing to or from
     * open land (see {@link BorderCrossing#betweenCountries()}). Empty when the whole line is in one country or in none.
     */
    public List<BorderCrossing> crossings(String dimension, int fromX, int fromZ, int toX, int toZ) { return view().crossings(dimension, fromX, fromZ, toX, toZ); }

    /** The distinct countries the line visits, in the order it first enters each; the start column counts. Empty when it never touches one. */
    public List<String> countriesAlong(String dimension, int fromX, int fromZ, int toX, int toZ) { return view().countriesAlong(dimension, fromX, fromZ, toX, toZ); }
}
