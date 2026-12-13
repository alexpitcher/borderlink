package io.github.alexpitcher.borderlink.core.immigration;

import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.policy.Decision;
import io.github.alexpitcher.borderlink.core.policy.PolicyEngine;
import io.github.alexpitcher.borderlink.core.policy.Presentation;
import io.github.alexpitcher.borderlink.core.policy.Stage;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A small fictional world: France-like and England-like countries are just ids here; nothing real is encoded. */
final class ImmFixtures {
    static final String FR = "t:fr", UK = "t:uk", DE = "t:de", ES = "t:es", US = "t:us";
    static final long T0 = 1_800_000_000_000L;
    static final long DAY = AccessResolver.DAY_MS;

    final Map<String, Country> countries = new LinkedHashMap<>();
    final Map<String, Checkpoint> checkpoints = new LinkedHashMap<>();
    final PassportRegistry passports = new PassportRegistry();
    final ImmigrationRegistry imm = new ImmigrationRegistry();
    final PolicyEngine engine = new PolicyEngine();
    long nowMillis = T0;
    long nowTick = 1000;

    ImmFixtures() {
        for (String id : new String[]{FR, UK, DE, ES, US}) {
            countries.put(id, new Country(id, id.substring(2).toUpperCase() + "land", id.substring(2).toUpperCase() + "ish", id.substring(2).toUpperCase() + "X", 100, true, EntryPolicy.open()));
        }
        for (String from : countries.keySet()) for (String to : countries.keySet()) {
            if (from.equals(to)) continue;
            checkpoints.put(entryId(from, to), new Checkpoint(entryId(from, to), "Entry " + from + ">" + to, from, to));                       // authority = destination
            checkpoints.put(exitId(from, to), new Checkpoint(exitId(from, to), "Exit " + from + ">" + to, from, to, from, Set.of(), false));   // authority = origin
        }
    }

    static String entryId(String from, String to) { return "t:entry_" + from.substring(2) + "_" + to.substring(2); }

    static String exitId(String from, String to) { return "t:exit_" + from.substring(2) + "_" + to.substring(2); }

    Definitions defs() { return new Definitions(countries, checkpoints); }

    Country country(String id) { return countries.get(id); }

    PassportRecord passport(UUID holder, String nationality) {
        return passports.issue(UUID.randomUUID(), holder, "P" + holder.toString().substring(0, 4), country(nationality), nowTick).orElseThrow();
    }

    ImmigrationPolicy policyOf(String id) { return imm.effective(country(id)); }

    void setPolicy(String id, ImmigrationPolicy p) { imm.save(country(id), p, nowMillis, "tester"); }

    void preset(String id, Preset p) { setPolicy(id, ImmigrationPolicy.preset(p, id)); }

    Decision entry(PassportRecord doc, UUID presenter, String from, String to) { return decide(Stage.CHAMBER, doc == null ? null : doc.id(), presenter, entryId(from, to)); }

    Decision decide(Stage st, UUID passport, UUID presenter, String checkpoint) {
        return engine.evaluate(st, new Presentation(presenter, passport, checkpoint), new PolicyEngine.Context(defs(), passports, imm, nowTick, nowMillis));
    }

    Authorization grant(UUID holder, String nationality, String issuer, AuthKind kind, int validityDays, int stayDays, int entries) {
        Authorization a = new Authorization(UUID.randomUUID(), kind, issuer, holder, "h", nationality, nowMillis, nowMillis, nowMillis + validityDays * DAY,
                stayDays, entries, 0, java.util.List.of(), 0, "", "", imm.revision(issuer));
        imm.authorizations().add(a);
        return a;
    }
}
