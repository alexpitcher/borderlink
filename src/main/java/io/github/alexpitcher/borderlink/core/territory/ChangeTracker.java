package io.github.alexpitcher.borderlink.core.territory;

import io.github.alexpitcher.borderlink.core.model.Country;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Works out what changed about countries, territory regions and country administrators between two moments, so a change can be announced once
 * however it was made (dashboard, command, import, deletion). Pure: it only compares what it is given.
 */
public final class ChangeTracker {

    public enum Kind { COUNTRY_CREATED, COUNTRY_UPDATED, COUNTRY_DELETED, BORDER_ADDED, BORDER_CHANGED, BORDER_REMOVED, ADMINS_CHANGED,
        CONTROL_POINT_ADDED, CONTROL_POINT_CHANGED, CONTROL_POINT_REMOVED,
        ADVISORY_STARTED, ADVISORY_ENDED,
        APPROVAL_REQUESTED, APPROVAL_APPROVED, APPROVAL_DENIED, APPROVAL_WITHDRAWN, APPROVAL_REMOVED }

    /**
     * @param regionId       the region for the border kinds, otherwise {@code ""}
     * @param controlPointId the gate for the control point kinds, otherwise {@code ""}
     * @param serviceId      the service for the approval kinds, otherwise {@code ""}
     */
    public record Change(Kind kind, String countryId, String regionId, String controlPointId, String serviceId) {
        public Change(Kind kind, String countryId, String regionId) { this(kind, countryId, regionId, "", ""); }
        public Change(Kind kind, String countryId, String regionId, String controlPointId) { this(kind, countryId, regionId, controlPointId, ""); }
    }

    /** What the tracker needs to know about a control point: the country that runs it, and a fingerprint that differs whenever anything about it does. */
    public record ControlPointState(String authorityCountryId, String fingerprint) {}


    private Map<String, Country> countries = Map.of();
    private Map<String, Region> regions = Map.of();
    private Map<String, Set<UUID>> admins = Map.of();
    private Map<String, ControlPointState> controlPoints = Map.of();
    private Map<String, ControlPointState> advisories = Map.of();
    private Map<String, String> approvals = Map.of();

    /** Takes the current state as the starting point without reporting anything. */
    public synchronized void baseline(Map<String, Country> countries, Collection<Region> regions, CountryAdmins admins) {
        baseline(countries, regions, admins, Map.of());
    }

    public synchronized void baseline(Map<String, Country> countries, Collection<Region> regions, CountryAdmins admins, Map<String, ControlPointState> controlPoints) {
        baseline(countries, regions, admins, controlPoints, Map.of());
    }

    /** @param advisories advisory id to its authority country (the fingerprint is ignored for advisories: only start and end are events) */
    public synchronized void baseline(Map<String, Country> countries, Collection<Region> regions, CountryAdmins admins, Map<String, ControlPointState> controlPoints,
                                      Map<String, ControlPointState> advisories) {
        baseline(countries, regions, admins, controlPoints, advisories, Map.of());
    }

    /** @param approvals {@code serviceId + NUL + countryId} to the approval's state name */
    public synchronized void baseline(Map<String, Country> countries, Collection<Region> regions, CountryAdmins admins, Map<String, ControlPointState> controlPoints,
                                      Map<String, ControlPointState> advisories, Map<String, String> approvals) {
        this.approvals = Map.copyOf(approvals);
        this.advisories = Map.copyOf(advisories);
        this.controlPoints = Map.copyOf(controlPoints);
        this.countries = Map.copyOf(countries);
        this.regions = index(regions);
        this.admins = adminSnapshot(admins);
    }

    /** Reports every difference from the last call (or baseline), ordered by country then kind, and makes the current state the new reference. */
    public synchronized List<Change> diff(Map<String, Country> nowCountries, Collection<Region> nowRegions, CountryAdmins nowAdmins) {
        return diff(nowCountries, nowRegions, nowAdmins, controlPoints, advisories, approvals);
    }

    public synchronized List<Change> diff(Map<String, Country> nowCountries, Collection<Region> nowRegions, CountryAdmins nowAdmins,
                                          Map<String, ControlPointState> nowControlPoints) {
        return diff(nowCountries, nowRegions, nowAdmins, nowControlPoints, advisories, approvals);
    }

    public synchronized List<Change> diff(Map<String, Country> nowCountries, Collection<Region> nowRegions, CountryAdmins nowAdmins,
                                          Map<String, ControlPointState> nowControlPoints, Map<String, ControlPointState> nowAdvisories) {
        return diff(nowCountries, nowRegions, nowAdmins, nowControlPoints, nowAdvisories, approvals);
    }

    public synchronized List<Change> diff(Map<String, Country> nowCountries, Collection<Region> nowRegions, CountryAdmins nowAdmins,
                                          Map<String, ControlPointState> nowControlPoints, Map<String, ControlPointState> nowAdvisories,
                                          Map<String, String> nowApprovals) {
        List<Change> out = new ArrayList<>();
        Map<String, Region> nowRegionMap = index(nowRegions);
        Map<String, Set<UUID>> nowAdminMap = adminSnapshot(nowAdmins);

        for (String id : new TreeSet<>(nowCountries.keySet())) {
            Country before = countries.get(id);
            if (before == null) out.add(new Change(Kind.COUNTRY_CREATED, id, ""));
            else if (!before.equals(nowCountries.get(id))) out.add(new Change(Kind.COUNTRY_UPDATED, id, ""));
        }
        for (String id : new TreeSet<>(countries.keySet())) if (!nowCountries.containsKey(id)) out.add(new Change(Kind.COUNTRY_DELETED, id, ""));

        for (String id : new TreeSet<>(nowRegionMap.keySet())) {
            Region now = nowRegionMap.get(id), before = regions.get(id);
            if (before == null) out.add(new Change(Kind.BORDER_ADDED, now.countryId(), id));
            else if (!before.equals(now)) {
                if (before.countryId().equals(now.countryId())) out.add(new Change(Kind.BORDER_CHANGED, now.countryId(), id));
                else { // the land changed hands: both countries' borders changed
                    out.add(new Change(Kind.BORDER_REMOVED, before.countryId(), id));
                    out.add(new Change(Kind.BORDER_ADDED, now.countryId(), id));
                }
            }
        }
        for (String id : new TreeSet<>(regions.keySet())) if (!nowRegionMap.containsKey(id)) out.add(new Change(Kind.BORDER_REMOVED, regions.get(id).countryId(), id));

        Set<String> adminCountries = new TreeSet<>(nowAdminMap.keySet());
        adminCountries.addAll(admins.keySet());
        for (String id : adminCountries) {
            if (!nowAdminMap.getOrDefault(id, Set.of()).equals(admins.getOrDefault(id, Set.of()))) out.add(new Change(Kind.ADMINS_CHANGED, id, ""));
        }

        for (String id : new TreeSet<>(nowControlPoints.keySet())) {
            ControlPointState now = nowControlPoints.get(id), before = controlPoints.get(id);
            if (before == null) out.add(new Change(Kind.CONTROL_POINT_ADDED, now.authorityCountryId(), "", id));
            else if (!before.equals(now)) out.add(new Change(Kind.CONTROL_POINT_CHANGED, now.authorityCountryId(), "", id));
        }
        for (String id : new TreeSet<>(controlPoints.keySet())) if (!nowControlPoints.containsKey(id)) out.add(new Change(Kind.CONTROL_POINT_REMOVED, controlPoints.get(id).authorityCountryId(), "", id));

        for (String id : new TreeSet<>(nowAdvisories.keySet())) if (!advisories.containsKey(id)) out.add(new Change(Kind.ADVISORY_STARTED, nowAdvisories.get(id).authorityCountryId(), "", id));
        for (String id : new TreeSet<>(advisories.keySet())) if (!nowAdvisories.containsKey(id)) out.add(new Change(Kind.ADVISORY_ENDED, advisories.get(id).authorityCountryId(), "", id));

        for (String key : new TreeSet<>(nowApprovals.keySet())) {
            String state = nowApprovals.get(key);
            if (state.equals(approvals.get(key))) continue;
            int cut = key.indexOf('\u0000');
            out.add(new Change(Kind.valueOf("APPROVAL_" + state), key.substring(cut + 1), "", "", key.substring(0, cut)));
        }

        for (String key : new TreeSet<>(approvals.keySet())) {
            if (nowApprovals.containsKey(key)) continue;
            int cut = key.indexOf('\u0000');
            out.add(new Change(Kind.APPROVAL_REMOVED, key.substring(cut + 1), "", "", key.substring(0, cut)));
        }

        this.approvals = Map.copyOf(nowApprovals);
        this.advisories = Map.copyOf(nowAdvisories);
        this.controlPoints = Map.copyOf(nowControlPoints);
        this.countries = Map.copyOf(nowCountries);
        this.regions = nowRegionMap;
        this.admins = nowAdminMap;
        out.sort(java.util.Comparator.comparing(Change::countryId).thenComparing(c -> c.kind().ordinal()).thenComparing(Change::regionId).thenComparing(Change::controlPointId).thenComparing(Change::serviceId));
        return out;
    }

    private static Map<String, Region> index(Collection<Region> regions) {
        Map<String, Region> m = new HashMap<>();
        for (Region r : regions) m.put(r.id(), r);
        return m;
    }

    private static Map<String, Set<UUID>> adminSnapshot(CountryAdmins admins) {
        Map<String, Set<UUID>> m = new HashMap<>();
        for (String c : admins.countries()) {
            Set<UUID> ids = new HashSet<>();
            for (var a : admins.of(c)) ids.add(a.id());
            m.put(c, ids);
        }
        return m;
    }
}
