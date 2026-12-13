package io.github.alexpitcher.borderlink.core.immigration;

import io.github.alexpitcher.borderlink.core.model.EntryPolicy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * One country's complete immigration policy. Immutable; every change produces a new value that the registry stores as the next
 * revision. All of it is fictional, player-defined data: nothing here encodes any real country's law.
 *
 * <p>How a traveller's nationality is resolved (see {@link PolicyResolver}): the row for that exact country, else the first
 * group (in the order of {@code groups}) that contains it and has a row, else {@code fallback}.
 *
 * @param preset            the template this started from, or {@link Preset#CUSTOM}
 * @param documentRequired  false = no document is needed to pass this country's checkpoints (open borders); a valid one is only logged
 * @param ownNationalsAdmitted holders of this country's own passport may enter (they never need a visa or authorization)
 * @param minValidityDays   a foreign (and own) passport must have at least this many in-game days left on entry
 * @param groups            the named country groups, in priority order
 * @param rows              at most one row per country or group
 * @param fallback          applies to every nationality no row covers
 * @param offers            how each {@link AuthKind} is issued (absent = not offered)
 * @param residentsExempt   holders of a residence permit issued by this country are admitted without any other requirement
 */
public record ImmigrationPolicy(Preset preset, boolean documentRequired, boolean ownNationalsAdmitted, int minValidityDays,
                                List<Group> groups, List<Row> rows, Rule fallback, Map<AuthKind, Offer> offers,
                                boolean residentsExempt, Citizenship citizenship) {

    public static final int MAX_GROUPS = 12;
    public static final int MAX_ROWS = 64;

    public ImmigrationPolicy {
        Objects.requireNonNull(preset, "preset");
        Objects.requireNonNull(fallback, "fallback");
        Objects.requireNonNull(citizenship, "citizenship");
        if (minValidityDays < 0 || minValidityDays > 3650) throw new IllegalArgumentException("minValidityDays must be 0..3650");
        groups = List.copyOf(groups);
        rows = List.copyOf(rows);
        if (groups.size() > MAX_GROUPS) throw new IllegalArgumentException("at most " + MAX_GROUPS + " groups");
        if (rows.size() > MAX_ROWS) throw new IllegalArgumentException("at most " + MAX_ROWS + " rows");
        Set<String> groupIds = new HashSet<>();
        for (Group g : groups) if (!groupIds.add(g.id())) throw new IllegalArgumentException("duplicate group " + g.id());
        Set<Subject> seen = new HashSet<>();
        for (Row r : rows) {
            if (!seen.add(r.subject())) throw new IllegalArgumentException("two rows for " + r.subject());
            if (r.subject().kind() == Subject.Kind.GROUP && !groupIds.contains(r.subject().id())) {
                throw new IllegalArgumentException("a row refers to the unknown group " + r.subject().id());
            }
        }
        EnumMap<AuthKind, Offer> copy = new EnumMap<>(AuthKind.class);
        copy.putAll(offers);
        offers = Collections.unmodifiableMap(copy);
    }

    // ------------------------------------------------------------------ presets

    /**
     * The policy a preset stands for. {@code ownCountryId} seeds the Regional Union group so it is never empty.
     * These are neutral templates, not anyone's real regime; the figures are only starting values the administrator can change.
     */
    public static ImmigrationPolicy preset(Preset p, String ownCountryId) {
        return switch (p) {
            case OPEN_BORDERS -> new ImmigrationPolicy(Preset.OPEN_BORDERS, false, true, 0, List.of(), List.of(),
                    Rule.of(Access.FREE_MOVEMENT), defaultOffers(false), true, Citizenship.open());
            case PASSPORT_CONTROL, CUSTOM -> new ImmigrationPolicy(Preset.PASSPORT_CONTROL, true, true, 0, List.of(), List.of(),
                    Rule.of(Access.VISA_FREE), defaultOffers(false), true, Citizenship.open());
            case REGIONAL_UNION -> new ImmigrationPolicy(Preset.REGIONAL_UNION, true, true, 0,
                    List.of(new Group("union", "Union", Set.of(ownCountryId))),
                    List.of(new Row(Subject.group("union"), Rule.of(Access.FREE_MOVEMENT))),
                    Rule.of(Access.VISA_FREE, 90), defaultOffers(false), true, Citizenship.open());
            case CONTROLLED_IMMIGRATION -> new ImmigrationPolicy(Preset.CONTROLLED_IMMIGRATION, true, true, 0, List.of(), List.of(),
                    Rule.of(Access.VISA_REQUIRED), defaultOffers(true), true, Citizenship.open());
        };
    }

    /** Offers every kind with sensible starting values; the tourist/transit visas and the ETA are on only where the preset needs them. */
    static Map<AuthKind, Offer> defaultOffers(boolean visasOn) {
        EnumMap<AuthKind, Offer> m = new EnumMap<>(AuthKind.class);
        m.put(AuthKind.TOURIST_VISA, new Offer(visasOn, 90, 30, 1, Set.of()));
        m.put(AuthKind.TRANSIT_VISA, new Offer(visasOn, 14, 1, 1, Set.of()));
        m.put(AuthKind.WORK_VISA, new Offer(false, 365, 365, 0, Set.of()));
        m.put(AuthKind.ETA, new Offer(true, 365, 90, 0, Set.of()));
        m.put(AuthKind.RESIDENCE, new Offer(false, 1825, 0, 0, Set.of()));
        return m;
    }

    /**
     * What a country that never saved a policy stands for: its legacy entry rules, translated without changing what they did.
     * Legacy OPEN still required a valid passport, so it is Passport Control (not Open Borders).
     */
    public static ImmigrationPolicy fromLegacy(EntryPolicy e) {
        List<Row> rows = new ArrayList<>();
        Rule fallback;
        Preset preset = Preset.CUSTOM;
        switch (e.mode()) {
            case OPEN -> { fallback = Rule.of(Access.VISA_FREE); preset = e.allowOwnNationals() && e.minValidityDays() == 0 ? Preset.PASSPORT_CONTROL : Preset.CUSTOM; }
            case NATIONALS_ONLY -> fallback = Rule.of(Access.PROHIBITED);
            default -> {
                fallback = Rule.of(Access.PROHIBITED);
                for (String id : new java.util.TreeSet<>(e.visaFreeFrom())) rows.add(new Row(Subject.country(id), Rule.of(Access.VISA_FREE)));
            }
        }
        return new ImmigrationPolicy(preset, true, e.allowOwnNationals(), e.minValidityDays(), List.of(), rows, fallback, defaultOffers(false), true, Citizenship.open());
    }

    // ------------------------------------------------------------------ lookup / edit helpers

    public Group group(String id) {
        for (Group g : groups) if (g.id().equals(id)) return g;
        return null;
    }

    public Rule ruleFor(Subject s) {
        for (Row r : rows) if (r.subject().equals(s)) return r.rule();
        return null;
    }

    public Offer offer(AuthKind k) { return offers.get(k); }

    public ImmigrationPolicy customised() {
        return preset == Preset.CUSTOM ? this : new ImmigrationPolicy(Preset.CUSTOM, documentRequired, ownNationalsAdmitted, minValidityDays, groups, rows, fallback, offers, residentsExempt, citizenship);
    }

    /** The preset this policy is exactly equal to (so editing back to a preset's rules shows its name again), otherwise CUSTOM. */
    public ImmigrationPolicy relabelled(String ownCountryId) {
        for (Preset p : Preset.values()) {
            if (p == Preset.CUSTOM) continue;
            ImmigrationPolicy base = preset(p, ownCountryId);
            if (sameRulesAs(base)) return new ImmigrationPolicy(p, documentRequired, ownNationalsAdmitted, minValidityDays, groups, rows, fallback, offers, residentsExempt, citizenship);
        }
        return customised();
    }

    public ImmigrationPolicy withRows(List<Row> next) {
        return new ImmigrationPolicy(preset, documentRequired, ownNationalsAdmitted, minValidityDays, groups, next, fallback, offers, residentsExempt, citizenship);
    }

    public ImmigrationPolicy withGroups(List<Group> next) {
        return new ImmigrationPolicy(preset, documentRequired, ownNationalsAdmitted, minValidityDays, next, rows, fallback, offers, residentsExempt, citizenship);
    }

    public ImmigrationPolicy withFallback(Rule next) {
        return new ImmigrationPolicy(preset, documentRequired, ownNationalsAdmitted, minValidityDays, groups, rows, next, offers, residentsExempt, citizenship);
    }

    public ImmigrationPolicy withOffer(AuthKind k, Offer o) {
        EnumMap<AuthKind, Offer> m = new EnumMap<>(AuthKind.class);
        m.putAll(offers);
        m.put(k, o);
        return new ImmigrationPolicy(preset, documentRequired, ownNationalsAdmitted, minValidityDays, groups, rows, fallback, m, residentsExempt, citizenship);
    }

    public ImmigrationPolicy withFlags(boolean documentRequired, boolean ownNationalsAdmitted, int minValidityDays, boolean residentsExempt) {
        return new ImmigrationPolicy(preset, documentRequired, ownNationalsAdmitted, minValidityDays, groups, rows, fallback, offers, residentsExempt, citizenship);
    }

    public ImmigrationPolicy withCitizenship(Citizenship c) {
        return new ImmigrationPolicy(preset, documentRequired, ownNationalsAdmitted, minValidityDays, groups, rows, fallback, offers, residentsExempt, c);
    }

    /** Equal in everything but the preset label, so "saved without changes" is detectable. */
    public boolean sameRulesAs(ImmigrationPolicy o) { return customised().equals(o.customised()); }
}
