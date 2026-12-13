package io.github.alexpitcher.borderlink.core.immigration;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * A policy in plain words, as a list of message lines the client translates. The same function feeds the editor's live summary,
 * the "what will change" view before saving and the policy history, so there is exactly one answer to "what does this policy say".
 *
 * <p>Arguments are display text, except a token starting with {@code @} which names a translatable word
 * ({@code @access.visa_free}, {@code @kind.eta}, {@code @preset.regional_union}); the client turns it into
 * {@code borderlink.imm.<rest>}.
 */
public final class PolicySummary {

    public record Line(String key, List<String> args) {
        public Line { args = List.copyOf(args); }
        static Line of(String key, String... args) { return new Line("borderlink.imm.sum." + key, List.of(args)); }
    }

    private PolicySummary() {}

    /** @param countryName display name of a country id (falls back to the id) */
    public static List<Line> of(ImmigrationPolicy p, Function<String, String> countryName) {
        List<Line> out = new ArrayList<>();
        out.add(Line.of("preset", "@preset." + p.preset().name().toLowerCase(java.util.Locale.ROOT)));
        out.add(Line.of(p.documentRequired() ? "docs_required" : "docs_not_required"));
        out.add(Line.of(p.ownNationalsAdmitted() ? "own_admitted" : "own_not_admitted"));
        if (p.residentsExempt()) out.add(Line.of("residents_exempt"));
        if (p.minValidityDays() > 0) out.add(Line.of("min_validity", Integer.toString(p.minValidityDays())));
        for (Group g : p.groups()) {
            String members = g.members().stream().map(countryName).sorted().collect(Collectors.joining(", "));
            out.add(Line.of(g.members().isEmpty() ? "group_empty" : "group", g.name(), members));
        }
        for (Row r : p.rows()) {
            String who = r.subject().kind() == Subject.Kind.GROUP
                    ? (p.group(r.subject().id()) == null ? r.subject().id() : p.group(r.subject().id()).name())
                    : countryName.apply(r.subject().id());
            out.add(rule(r.subject().kind() == Subject.Kind.GROUP ? "row_group" : "row_country", r.rule(), who));
        }
        out.add(rule("fallback", p.fallback()));
        for (var e : p.offers().entrySet()) {
            Offer o = e.getValue();
            if (!o.enabled()) continue;
            String stay = o.stayDays() == 0 ? "" : Integer.toString(o.stayDays());
            String entries = Integer.toString(o.entries());
            if (o.eligible().isEmpty()) out.add(Line.of("offer", "@kind." + e.getKey().key(), Integer.toString(o.validityDays()), stay, entries));
            else out.add(Line.of("offer_listed", "@kind." + e.getKey().key(), Integer.toString(o.validityDays()), stay, entries,
                    o.eligible().stream().map(countryName).sorted().collect(Collectors.joining(", "))));
        }
        Citizenship c = p.citizenship();
        if (c.residentsOnly()) out.add(Line.of("citizenship_residents"));
        switch (c.otherNationality()) {
            case ANY -> { }
            case NONE -> out.add(Line.of("citizenship_no_other"));
            case LISTED -> out.add(Line.of("citizenship_listed", c.listedOthers().stream().map(countryName).sorted().collect(Collectors.joining(", "))));
        }
        return out;
    }

    private static Line rule(String key, Rule r, String... lead) {
        List<String> a = new ArrayList<>(List.of(lead));
        a.add("@access." + r.access().key());
        a.add(r.stayDays() == 0 ? "" : Integer.toString(r.stayDays()));
        a.add(r.transitHours() == 0 ? "" : Integer.toString(r.transitHours()));
        return new Line("borderlink.imm.sum." + key, a);
    }
}
