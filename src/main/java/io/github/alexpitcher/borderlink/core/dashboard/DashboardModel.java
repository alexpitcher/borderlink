package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.CountryInfo;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.EquipmentInfo;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.Status;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Everything the dashboard screen remembers: the latest snapshot from the server, the admin's unsaved territory changes,
 * what is selected, the search text and the status line. No rendering and no Minecraft types, so the behaviour that matters
 * (what Save sends, what happens when the server answers, what survives a refresh) is covered by unit tests; the screen on
 * top only draws this and forwards the mouse.
 */
public final class DashboardModel {

    private DashboardSnapshot snapshot;
    private final DraftMap draft;
    private String selectedCountry;     // null = none
    private String selectedRegion;      // null = none
    private String dimension;
    private String search = "";
    private String selectAfterAdd;      // a preset just added: select the country when it arrives
    private String selectNewCountryNamed;   // a custom country just created: select it when it arrives
    private boolean busy;
    private Request inFlight;

    private String statusKey = "";
    private List<String> statusArgs = List.of();
    private boolean statusOk = true;

    public DashboardModel(DashboardSnapshot snapshot) {
        this.snapshot = snapshot;
        this.draft = new DraftMap(snapshot.revision(), snapshot.regions());
        this.dimension = snapshot.dimension();
        List<CountryInfo> cs = snapshot.countries();
        if (!cs.isEmpty()) this.selectedCountry = cs.get(0).id();
    }

    // ------------------------------------------------------------------ reading

    public DashboardSnapshot snapshot() { return snapshot; }
    public DraftMap draft() { return draft; }
    public String dimension() { return dimension; }
    public String search() { return search; }
    public boolean busy() { return busy; }
    public String statusKey() { return statusKey; }
    public List<String> statusArgs() { return statusArgs; }
    public boolean statusOk() { return statusOk; }
    public Optional<String> selectedCountryId() { return Optional.ofNullable(selectedCountry); }
    public Optional<String> selectedRegionId() { return Optional.ofNullable(selectedRegion); }

    public Optional<CountryInfo> country(String id) {
        return id == null ? Optional.empty() : snapshot.countries().stream().filter(c -> c.id().equals(id)).findFirst();
    }

    public Optional<CountryInfo> selectedCountry() { return country(selectedCountry); }

    /** Countries matching the search box (name, code or id; case-insensitive), in the server's order. */
    public List<CountryInfo> filteredCountries() {
        String q = search.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return snapshot.countries();
        List<CountryInfo> out = new ArrayList<>();
        for (CountryInfo c : snapshot.countries()) {
            if (c.name().toLowerCase(Locale.ROOT).contains(q) || c.code().toLowerCase(Locale.ROOT).contains(q) || c.id().toLowerCase(Locale.ROOT).contains(q)) out.add(c);
        }
        return out;
    }

    /** The regions on the map right now, with the admin's unsaved changes applied. */
    public List<DraftMap.Item> visibleItems() {
        List<DraftMap.Item> out = new ArrayList<>();
        for (DraftMap.Item i : draft.items()) if (i.dimension().equals(dimension)) out.add(i);
        return out;
    }

    public List<EquipmentInfo> equipmentHere() {
        List<EquipmentInfo> out = new ArrayList<>();
        for (EquipmentInfo e : snapshot.equipment()) if (e.dimension().equals(dimension)) out.add(e);
        return out;
    }

    /** Machines only an admin can resolve, in every dimension (they are the one thing worth interrupting for). */
    public List<EquipmentInfo> needsDirection() {
        List<EquipmentInfo> out = new ArrayList<>();
        for (EquipmentInfo e : snapshot.equipment()) if (e.status() == Status.NEEDS_DIRECTION || e.status() == Status.INVALID_SETTING) out.add(e);
        return out;
    }

    /** Dimensions worth offering: the one the admin stands in, plus any that already hold territory or equipment. */
    public List<String> dimensions() {
        Set<String> d = new LinkedHashSet<>();
        d.add(snapshot.dimension());
        for (var r : draft.items()) d.add(r.dimension());
        for (var e : snapshot.equipment()) d.add(e.dimension());
        return List.copyOf(d);
    }

    public int regionsOf(String countryId) {
        int n = 0;
        for (DraftMap.Item i : draft.items()) if (i.countryId().equals(countryId)) n++;
        return n;
    }

    public boolean dirty() { return draft.dirty() || !draft.conflicts().isEmpty(); }

    /** Unsaved changes of mine that clashed with someone else's save and need a choice. */
    public List<DraftMap.Conflict> conflicts() { return draft.conflicts(); }

    /** Apply my side of a conflict over the server's map; returns what blocks it, or empty when done. */
    public Optional<DraftMap.Problem> keepMine(String conflictId) { return draft.keepMine(conflictId); }

    public void useTheirs(String conflictId) { draft.useTheirs(conflictId); }

    public int pendingCount() { return draft.pendingCount(); }

    // ------------------------------------------------------------------ choosing

    public void setSearch(String text) { this.search = text == null ? "" : text; }

    public void selectCountry(String id) {
        if (id != null && country(id).isEmpty()) return;
        selectedCountry = id;
        if (selectedRegion != null && draft.item(selectedRegion).map(i -> !i.countryId().equals(id)).orElse(true)) selectedRegion = null;
    }

    /** Selecting a region also selects the country that owns it. */
    public void selectRegion(String regionId) {
        if (regionId == null) { selectedRegion = null; return; }
        draft.item(regionId).ifPresent(i -> { selectedRegion = regionId; selectedCountry = i.countryId(); });
    }

    public void setDimension(String dimension) {
        if (dimension.equals(this.dimension)) return;
        this.dimension = dimension;
        selectedRegion = null;
    }

    // ------------------------------------------------------------------ editing (all local until Save)

    /** Claim {@code rect} for the selected country. Returns the new region's temporary id, or empty with the reason in {@link #check}. */
    public Optional<String> addRegion(Rect rect) {
        if (selectedCountry == null) return Optional.empty();
        Optional<String> id = draft.add(selectedCountry, dimension, rect);
        id.ifPresent(i -> selectedRegion = i);
        return id;
    }

    public Optional<DraftMap.Problem> check(String regionIdOrNull, Rect rect, String countryId) {
        return draft.check(regionIdOrNull, countryId, dimension, rect);
    }

    public boolean reshapeRegion(String id, Rect rect) { return draft.reshape(id, rect); }

    public void removeSelectedRegion() {
        if (selectedRegion == null) return;
        draft.remove(selectedRegion);
        selectedRegion = null;
    }

    /** Throw away every unsaved change (Cancel / "discard"). */
    public void discard() {
        draft.discard();
        selectedRegion = null;
    }

    // ------------------------------------------------------------------ talking to the server

    /** The Save request, or empty when there is nothing to save, a request is already in flight, or the plan is not valid. */
    public Optional<Request> save() {
        if (busy) return Optional.empty();
        if (!draft.conflicts().isEmpty()) { status(false, "borderlink.dash.status.resolve_first", String.valueOf(draft.conflicts().size())); return Optional.empty(); }
        if (!draft.dirty()) { status(true, "borderlink.dash.status.nothing_to_save"); return Optional.empty(); }
        var plan = draft.plan(id -> country(id).isPresent());
        if (!plan.ok()) {
            status(false, "borderlink.dash.err." + plan.problem().rejection().name().toLowerCase(Locale.ROOT), plan.problem().detail());
            return Optional.empty();
        }
        return Optional.of(send(new Request.ApplyEdits(draft.baseRevision(), plan.edits())));
    }

    public Optional<Request> addCountry(String presetId) {
        if (busy) return Optional.empty();
        selectAfterAdd = presetId;
        return Optional.of(send(new Request.AddCountry(presetId)));
    }

    /** Operators only (the server checks again): accept passports of one dimension's countries in the others. */
    public Optional<Request> setPassportsAcrossDimensions(boolean enabled) {
        if (busy || !snapshot.viewer().global()) return Optional.empty();
        return Optional.of(send(new Request.SetPassportsAcrossDimensions(enabled)));
    }

    public Optional<Request> removeCountry(String countryId) {
        if (busy) return Optional.empty();
        return Optional.of(send(new Request.RemoveCountry(countryId)));
    }

    public Optional<Request> configureGate(java.util.UUID id, Direction direction, String foreign, String authority, LaneMode lane) {
        if (busy) return Optional.empty();
        return Optional.of(send(new Request.ConfigureGate(id, direction, foreign, authority, lane)));
    }

    /** Save a staffed booth's settings, with the gate's setup when {@code gate} is not null. */
    public Optional<Request> configureBooth(java.util.UUID id, Request.ConfigureGate gate, io.github.alexpitcher.borderlink.core.booth.BoothSettings booth) {
        if (busy) return Optional.empty();
        return Optional.of(send(new Request.ConfigureBooth(id, gate, booth)));
    }

    /** Create ({@code existingId} empty) or edit a country. */
    public Optional<Request> saveCountry(String existingId, Country draft) {
        if (busy) return Optional.empty();
        if (existingId.isEmpty()) selectNewCountryNamed = draft.displayName();
        return Optional.of(send(new Request.SaveCountry(existingId, draft)));
    }

    public Optional<Request> addAdmin(String countryId, java.util.UUID player) {
        if (busy) return Optional.empty();
        return Optional.of(send(new Request.AddAdmin(countryId, player)));
    }

    public Optional<Request> removeAdmin(String countryId, java.util.UUID player) {
        if (busy) return Optional.empty();
        return Optional.of(send(new Request.RemoveAdmin(countryId, player)));
    }

    public Optional<Request> clearGateChoice(java.util.UUID id) {
        if (busy) return Optional.empty();
        return Optional.of(send(new Request.ClearGateChoice(id)));
    }

    public Request refresh() { return new Request.Refresh(); }

    private Request send(Request r) {
        busy = true;
        inFlight = r;
        return r;
    }

    /**
     * The server sent a new snapshot, possibly answering the request in flight. A successful Save makes the server's map
     * authoritative (the draft is dropped). Anything else keeps the admin's unsaved changes wherever they still make sense:
     * their work is never silently thrown away by someone else's edit or by an unrelated request.
     */
    public void onSnapshot(DashboardSnapshot s, Reply reply) {
        boolean savedOk = reply != null && reply.ok() && inFlight instanceof Request.ApplyEdits;
        int dropped = 0;
        this.snapshot = s;
        if (savedOk) draft.reset(s.revision(), s.regions());
        else dropped = draft.rebase(s.revision(), s.regions());
        busy = false;
        inFlight = null;

        if (selectedCountry != null && country(selectedCountry).isEmpty()) selectedCountry = null;
        if (selectedRegion != null && draft.item(selectedRegion).isEmpty()) selectedRegion = null;
        if (selectAfterAdd != null && country(selectAfterAdd).isPresent()) selectedCountry = selectAfterAdd;
        selectAfterAdd = null;
        if (selectNewCountryNamed != null && reply != null && reply.ok()) {
            for (var c : s.countries()) if (c.name().equalsIgnoreCase(selectNewCountryNamed.trim())) selectedCountry = c.id();
        }
        selectNewCountryNamed = null;
        if (selectedCountry == null && !s.countries().isEmpty()) selectedCountry = s.countries().get(0).id();

        if (reply != null) {
            status(reply.ok(), reply.key(), reply.args().toArray(new String[0]));
            if (dropped > 0) status(false, "borderlink.dash.status.rebased", String.valueOf(dropped));
        }
    }

    /** The connection to the server's session ended (admin walked away, block removed, ...). */
    public void onClosed(Reply reply) {
        busy = false;
        if (reply != null) status(reply.ok(), reply.key(), reply.args().toArray(new String[0]));
    }

    public void status(boolean ok, String key, String... args) {
        this.statusOk = ok;
        this.statusKey = key;
        this.statusArgs = List.of(args);
    }

    /** A one-line size label for a rectangle being drawn, e.g. {@code 120 × 80}. */
    public static String sizeLabel(Rect r) {
        return r.width() + " × " + r.depth();
    }

    /** For tests and tooltips: the edits Save would send, or empty when it cannot. */
    public List<Edit> plannedEdits() {
        var plan = draft.plan(id -> country(id).isPresent());
        return plan.ok() ? plan.edits() : List.of();
    }
}
