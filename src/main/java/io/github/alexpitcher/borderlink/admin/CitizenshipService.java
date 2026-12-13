package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.immigration.Citizenship;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.List;
import java.util.UUID;

/**
 * Who may become a citizen, and the one place a passport is issued under a country's citizenship rules. This is the server-side
 * interface the passport booklet / renewal screens (issue #8) call; they must not re-implement eligibility.
 *
 * <p>Eligibility comes only from the authoritative registries (passport records, residence permits) and the country's
 * saved {@link Citizenship} rules. Nothing a client sends, and nothing in an item's NBT, is believed.
 */
public final class CitizenshipService {

    /** @param key {@code ok} or {@code borderlink.imm.cit.*}: why not; @param args message arguments */
    public record Eligibility(boolean eligible, String key, List<String> args) {
        static Eligibility yes() { return new Eligibility(true, "", List.of()); }
        static Eligibility no(String key, String... args) { return new Eligibility(false, "borderlink.imm.cit." + key, List.of(args)); }
    }

    private CitizenshipService() {}

    /**
     * May this person be issued a (first) passport of this country? Holding an active passport of the same country is not
     * checked here: that is {@link Issuance}'s concern (a replacement is not a new citizenship).
     */
    public static Eligibility check(BorderLinkData data, String countryId, UUID holder, long nowTick, long nowMillis) {
        Country country = data.definitions().country(countryId).orElse(null);
        if (country == null) return Eligibility.no("unknown_country");
        Citizenship rules = data.immigration().effective(country).citizenship();
        if (rules.residentsOnly()) {
            boolean resident = data.immigration().authorizations().forHolder(holder).stream()
                    .anyMatch(a -> a.kind() == AuthKind.RESIDENCE && a.issuerCountryId().equals(countryId) && a.usableAt(nowMillis));
            if (!resident) return Eligibility.no("residents_only", country.displayName());
        }
        // Nationality is not document validity: an EXPIRED passport is still a nationality (it can be renewed), so it counts here.
        for (var held : io.github.alexpitcher.borderlink.core.registry.Documents.nationalities(data.passports(), holder, nowTick)) {
            if (held.countryId().equals(countryId)) continue;
            if (!rules.mayAlsoHold(held.countryId())) {
                String other = data.definitions().country(held.countryId()).map(Country::demonym).orElse(held.countryId());
                return Eligibility.no("other_nationality", country.displayName(), other);
            }
            // and the other way round: the country the person already belongs to may not allow a second nationality
            Country heldCountry = data.definitions().country(held.countryId()).orElse(null);
            if (heldCountry != null && !data.immigration().effective(heldCountry).citizenship().mayAlsoHold(countryId)) {
                return Eligibility.no("held_forbids", heldCountry.displayName(), country.demonym());
            }
        }
        return Eligibility.yes();
    }

    /** @param result what the registry did (null when the citizenship rules refused first); @param eligibility the rule check */
    public record Issued(Issuance.Result result, Eligibility eligibility) {}

    /** Self-service issuance or replacement under the rules above. A replacement of the person's own passport is never refused for nationality reasons. */
    public static Issued issue(BorderLinkData data, Country country, UUID holder, String holderName, long nowTick, long nowMillis, boolean replaceLost, UUID newId) {
        boolean holdsOwn = data.passports().activeFor(holder, country.id()).isPresent();
        Eligibility e = holdsOwn ? Eligibility.yes() : check(data, country.id(), holder, nowTick, nowMillis);
        if (!e.eligible()) return new Issued(null, e);
        return new Issued(Issuance.selfService(data.passports(), country, holder, holderName, nowTick, newId, replaceLost), e);
    }
}
