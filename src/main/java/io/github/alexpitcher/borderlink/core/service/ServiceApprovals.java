package io.github.alexpitcher.borderlink.core.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Each crossed country's approval for an international railway service (ADR 0016, #234). A service is an opaque id supplied by another mod; BorderLink
 * only keeps one record per (service, country). Pure data and rules: who may answer is decided by the caller (the service layer).
 */
public final class ServiceApprovals {

    public static final int MAX = 2000;
    public static final int MAX_ID = 64;

    public enum State { REQUESTED, APPROVED, DENIED, WITHDRAWN }

    /**
     * @param reason a short note from the deciding administrator (at most 120 characters), or empty
     * @param decidedAt 0 while still requested
     */
    public record Approval(String serviceId, String countryId, State state, String requestedBy, long requestedAt, String decidedBy, long decidedAt, String reason) {}

    public enum Result { OK, UNCHANGED, FULL, BAD_ID, NOT_FOUND, BAD_TRANSITION }

    private final Map<String, Approval> byKey = new LinkedHashMap<>();
    private Runnable onChange = () -> {};
    private long version;

    public void setChangeListener(Runnable r) { onChange = r == null ? () -> {} : r; }

    /** Increases on every change, so a holder can notice cheaply that something moved. */
    public long version() { return version; }

    private static String key(String serviceId, String countryId) { return serviceId + "\u0000" + countryId; }

    public static boolean validServiceId(String id) { return id != null && !id.isBlank() && id.length() <= MAX_ID && id.indexOf('\u0000') < 0; }

    public Optional<Approval> get(String serviceId, String countryId) { return Optional.ofNullable(byKey.get(key(serviceId, countryId))); }

    public List<Approval> forService(String serviceId) {
        List<Approval> out = new ArrayList<>();
        for (Approval a : byKey.values()) if (a.serviceId().equals(serviceId)) out.add(a);
        out.sort(Comparator.comparing(Approval::countryId));
        return out;
    }

    public List<Approval> forCountry(String countryId) {
        List<Approval> out = new ArrayList<>();
        for (Approval a : byKey.values()) if (a.countryId().equals(countryId)) out.add(a);
        out.sort(Comparator.comparing(Approval::serviceId));
        return out;
    }

    public List<Approval> all() {
        List<Approval> out = new ArrayList<>(byKey.values());
        out.sort(Comparator.comparing(Approval::serviceId).thenComparing(Approval::countryId));
        return out;
    }

    public int size() { return byKey.size(); }

    /** A service may enter a country only while that country's approval is APPROVED: not requested, denied, withdrawn, or never asked all mean no. */
    public boolean mayEnter(String serviceId, String countryId) {
        return get(serviceId, countryId).map(a -> a.state() == State.APPROVED).orElse(false);
    }

    /**
     * Cleared only when every one of {@code requiredCountryIds} (the countries the route crosses, supplied by the caller) has approved. Fails closed: an empty
     * set is never cleared, and a country with no record (never asked, or dropped because the store was full) is not approved.
     */
    public boolean cleared(String serviceId, Collection<String> requiredCountryIds) {
        if (requiredCountryIds == null || requiredCountryIds.isEmpty()) return false;
        for (String c : requiredCountryIds) if (!mayEnter(serviceId, c)) return false;
        return true;
    }

    /** Which of these countries have no record for the service (for example because {@link #MAX} was reached): a request must report them, not hide them. */
    public List<String> missing(String serviceId, Collection<String> countryIds) {
        List<String> out = new ArrayList<>();
        for (String c : countryIds) if (!byKey.containsKey(key(serviceId, c)) && !out.contains(c)) out.add(c);
        return out;
    }

    /**
     * Ask each country to approve. A country with no record gets one in REQUESTED; one that was DENIED or WITHDRAWN goes back to REQUESTED; one already
     * REQUESTED or APPROVED is left as it is (a request never undoes an approval).
     *
     * @return the number of records created or reopened
     */
    public int request(String serviceId, Collection<String> countryIds, String requestedBy, long now) {
        if (!validServiceId(serviceId)) return 0;
        int changed = 0;
        for (String c : countryIds) {
            Approval old = byKey.get(key(serviceId, c));
            if (old == null) {
                if (byKey.size() >= MAX) break;
                byKey.put(key(serviceId, c), new Approval(serviceId, c, State.REQUESTED, requestedBy, now, "", 0, ""));
                changed++;
            } else if (old.state() == State.DENIED || old.state() == State.WITHDRAWN) {
                byKey.put(key(serviceId, c), new Approval(serviceId, c, State.REQUESTED, requestedBy, now, "", 0, ""));
                changed++;
            }
        }
        if (changed > 0) { version++; onChange.run(); }
        return changed;
    }

    /**
     * A country's answer. REQUESTED may become APPROVED or DENIED; APPROVED may be WITHDRAWN; DENIED and WITHDRAWN may be APPROVED (the country
     * changed its mind). Nothing else.
     */
    public Result decide(String serviceId, String countryId, State to, String by, long now, String reason) {
        Approval a = byKey.get(key(serviceId, countryId));
        if (a == null) return Result.NOT_FOUND;
        if (to == State.REQUESTED) return Result.BAD_TRANSITION;
        if (a.state() == to) return Result.UNCHANGED;
        boolean ok = switch (a.state()) {
            case REQUESTED -> to == State.APPROVED || to == State.DENIED;
            case APPROVED -> to == State.WITHDRAWN;
            case DENIED, WITHDRAWN -> to == State.APPROVED;
        };
        if (!ok) return Result.BAD_TRANSITION;
        String note = reason == null ? "" : reason.strip();
        if (note.length() > 120) note = note.substring(0, 120);
        byKey.put(key(serviceId, countryId), new Approval(serviceId, countryId, to, a.requestedBy(), a.requestedAt(), by == null ? "" : by, Math.max(1, now), note));
        version++;
        onChange.run();
        return Result.OK;
    }

    /** Forget a service entirely (for example when the other mod deletes it). */
    public int clear(String serviceId) {
        int n = 0;
        var it = byKey.values().iterator();
        while (it.hasNext()) if (it.next().serviceId().equals(serviceId)) { it.remove(); n++; }
        if (n > 0) { version++; onChange.run(); }
        return n;
    }

    /** The country is gone: so are its approvals. */
    public int removeCountry(String countryId) {
        int n = 0;
        var it = byKey.values().iterator();
        while (it.hasNext()) if (it.next().countryId().equals(countryId)) { it.remove(); n++; }
        if (n > 0) { version++; onChange.run(); }
        return n;
    }

    /** Load from storage without notifying. */
    public void restore(Collection<Approval> records) {
        byKey.clear();
        for (Approval a : records) if (byKey.size() < MAX) byKey.put(key(a.serviceId(), a.countryId()), a);
    }

    public Set<String> serviceIds() {
        java.util.TreeSet<String> out = new java.util.TreeSet<>();
        for (Approval a : byKey.values()) out.add(a.serviceId());
        return out;
    }
}
