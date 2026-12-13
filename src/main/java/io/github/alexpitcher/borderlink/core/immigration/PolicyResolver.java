package io.github.alexpitcher.borderlink.core.immigration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Pure rule lookup inside one policy. Precedence, in order, and always explained:
 * <ol>
 *   <li>a row for the traveller's exact nationality ({@link Source#COUNTRY_RULE});</li>
 *   <li>otherwise the rows of groups containing the nationality, the group listed first winning
 *       ({@link Source#GROUP_RULE}); the others are reported as an overridden conflict when their rule differs;</li>
 *   <li>otherwise the fallback ({@link Source#FALLBACK}).</li>
 * </ol>
 * The result never depends on iteration order of any set, so the same policy answers identically everywhere and on every restart.
 */
public final class PolicyResolver {

    public enum Source { COUNTRY_RULE, GROUP_RULE, FALLBACK }

    /** A nationality covered by several groups whose rows disagree: {@code groupIds} are in priority order, the first wins. */
    public record Conflict(String nationalityId, List<String> groupIds) {
        public String winner() { return groupIds.get(0); }
    }

    /** @param key the nationality (COUNTRY_RULE) or group id (GROUP_RULE); empty for the fallback */
    public record Match(Rule rule, Source source, String key, List<String> overriddenGroups) {
        public Match { overriddenGroups = List.copyOf(overriddenGroups); }
    }

    private PolicyResolver() {}

    public static Match match(ImmigrationPolicy policy, String nationalityId) {
        Rule direct = policy.ruleFor(Subject.country(nationalityId));
        if (direct != null) return new Match(direct, Source.COUNTRY_RULE, nationalityId, List.of());
        List<String> over = new ArrayList<>();
        Match winner = null;
        for (Group g : policy.groups()) {
            if (!g.contains(nationalityId)) continue;
            Rule r = policy.ruleFor(Subject.group(g.id()));
            if (r == null) continue;
            if (winner == null) winner = new Match(r, Source.GROUP_RULE, g.id(), List.of());
            else if (!r.equals(winner.rule())) over.add(g.id());
        }
        if (winner != null) return new Match(winner.rule(), Source.GROUP_RULE, winner.key(), over);
        return new Match(policy.fallback(), Source.FALLBACK, "", List.of());
    }

    /**
     * Every nationality (among {@code countryIds}) whose answer depends on group order: it has no row of its own and at least two
     * groups with rows that differ. Shown in the editor so the order is a visible decision, not a surprise.
     */
    public static List<Conflict> conflicts(ImmigrationPolicy policy, Collection<String> countryIds) {
        List<Conflict> out = new ArrayList<>();
        for (String c : new java.util.TreeSet<>(countryIds)) {
            if (policy.ruleFor(Subject.country(c)) != null) continue;
            List<String> ids = new ArrayList<>();
            Rule first = null;
            boolean differs = false;
            for (Group g : policy.groups()) {
                if (!g.contains(c)) continue;
                Rule r = policy.ruleFor(Subject.group(g.id()));
                if (r == null) continue;
                if (first == null) first = r; else if (!r.equals(first)) differs = true;
                ids.add(g.id());
            }
            if (differs) out.add(new Conflict(c, ids));
        }
        return out;
    }
}
