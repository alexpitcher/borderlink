package io.github.alexpitcher.borderlink.core.immigration;

import io.github.alexpitcher.borderlink.core.model.Country;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Everything the immigration system stores, in one place so it is saved and restored atomically with the border ledger: country
 * policies (with their revision history), agreements, authorizations and individual restrictions.
 *
 * <p>A country that never saved a policy has none stored; its effective policy is derived from its legacy entry rules
 * ({@link ImmigrationPolicy#fromLegacy}) and its revision is 0. The first save is revision 1.
 */
public final class ImmigrationRegistry {

    public static final int HISTORY = 20;

    /** One saved revision of a country's policy, kept so a decision's revision number can always be explained later. */
    public record Version(long revision, ImmigrationPolicy policy, long atMillis, String byName) {}

    private final Map<String, Deque<Version>> versions = new LinkedHashMap<>();
    private final AgreementRegistry agreements;
    private final AuthorizationRegistry authorizations;
    private final RestrictionRegistry restrictions;
    private final BlacklistRegistry blacklist;
    private Runnable onChange = () -> {};

    public void setChangeListener(Runnable r) {
        onChange = r == null ? () -> {} : r;
        agreements.setChangeListener(onChange);
        authorizations.setChangeListener(onChange);
        restrictions.setChangeListener(onChange);
        blacklist.setChangeListener(onChange);
    }

    /** Replace the sub-registries when loading from storage (listeners are attached by the caller afterwards). */
    public static ImmigrationRegistry restored(Map<String, List<Version>> versions, AgreementRegistry agreements,
                                               AuthorizationRegistry authorizations, RestrictionRegistry restrictions) {
        return restored(versions, agreements, authorizations, restrictions, new BlacklistRegistry());
    }

    public static ImmigrationRegistry restored(Map<String, List<Version>> versions, AgreementRegistry agreements,
                                               AuthorizationRegistry authorizations, RestrictionRegistry restrictions, BlacklistRegistry blacklist) {
        ImmigrationRegistry r = new ImmigrationRegistry(agreements, authorizations, restrictions, blacklist);
        for (var e : versions.entrySet()) r.versions.put(e.getKey(), new ArrayDeque<>(e.getValue()));
        return r;
    }

    public ImmigrationRegistry() { this(new AgreementRegistry(), new AuthorizationRegistry(), new RestrictionRegistry(), new BlacklistRegistry()); }

    private ImmigrationRegistry(AgreementRegistry a, AuthorizationRegistry z, RestrictionRegistry r, BlacklistRegistry b) {
        this.agreements = a;
        this.authorizations = z;
        this.restrictions = r;
        this.blacklist = b;
    }

    public AgreementRegistry agreements() { return agreements; }

    public AuthorizationRegistry authorizations() { return authorizations; }

    public RestrictionRegistry restrictions() { return restrictions; }

    /** The authority-scoped passport blacklist (#65). */
    public BlacklistRegistry blacklist() { return blacklist; }

    // ------------------------------------------------------------------ policies

    /** The policy in force for a country: its latest saved revision, else the one its legacy entry rules stand for. */
    public ImmigrationPolicy effective(Country country) {
        Deque<Version> d = versions.get(country.id());
        return d == null || d.isEmpty() ? ImmigrationPolicy.fromLegacy(country.entry()) : d.peekLast().policy();
    }

    /** The latest saved revision number; 0 when the country is still on its derived (never saved) policy. */
    public long revision(String countryId) {
        Deque<Version> d = versions.get(countryId);
        return d == null || d.isEmpty() ? 0 : d.peekLast().revision();
    }

    public boolean hasSavedPolicy(String countryId) { return revision(countryId) > 0; }

    public List<Version> history(String countryId) {
        Deque<Version> d = versions.get(countryId);
        return d == null ? List.of() : new ArrayList<>(d);
    }

    public Optional<Version> version(String countryId, long revision) {
        for (Version v : history(countryId)) if (v.revision() == revision) return Optional.of(v);
        return Optional.empty();
    }

    /**
     * Save a new revision. Saving a policy identical to the current one (same rules and preset) changes nothing and returns the
     * current revision, so a "Save" without edits never inflates the version history.
     * @return the revision now in force
     */
    public long save(Country country, ImmigrationPolicy policy, long nowMillis, String byName) {
        Deque<Version> d = versions.computeIfAbsent(country.id(), k -> new ArrayDeque<>());
        ImmigrationPolicy current = effective(country);
        if (!d.isEmpty() && current.equals(policy)) return d.peekLast().revision();
        long next = revision(country.id()) + 1;
        d.addLast(new Version(next, policy, nowMillis, byName == null ? "" : byName));
        while (d.size() > HISTORY) d.removeFirst();
        onChange.run();
        return next;
    }

    /** A country was deleted: its policy, agreements, authorizations and restrictions go with it. */
    public void removeCountry(String countryId, long nowMillis) {
        if (versions.remove(countryId) != null) onChange.run();
        agreements.removeCountry(countryId, nowMillis);
        authorizations.removeIssuer(countryId);
        restrictions.removeCountry(countryId);
    }

    public Map<String, List<Version>> allVersions() {
        Map<String, List<Version>> out = new LinkedHashMap<>();
        for (var e : versions.entrySet()) out.put(e.getKey(), new ArrayList<>(e.getValue()));
        return out;
    }
}
