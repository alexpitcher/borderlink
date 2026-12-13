package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.core.registry.Documents;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The self-service document lifecycle: apply, renew, replace a lost passport. The one server-side place a kiosk (or anything else
 * acting for a passenger) goes through; it reuses {@link CitizenshipService} for who may become a national and the registry's atomic
 * {@code issue} / {@code supersede} for the record changes.
 *
 * <p>Every call decides from the authoritative registries <em>at the moment of the call</em>: the holder is the live player, the
 * country is the kiosk's country as it is now, and the passport is named by id and re-read, never believed from an item or a
 * previous screen. A repeated or racing request therefore finds the passport already superseded and issues nothing. No call needs
 * an administrator: an eligible application is processed at once.
 *
 * <p>The caller saves ({@link BorderLinkData#flush}) and then hands over the item; the record is the document, the item only a reference.
 */
public final class PassportService {

    /** @param key {@code ok.*} / {@code err.*} under {@code borderlink.pass.}; @param passport the new record when ok; @param previous the record it superseded, if any */
    public record Result(boolean ok, String key, List<String> args, PassportRecord passport, PassportRecord previous) {
        static Result ok(String key, PassportRecord passport, PassportRecord previous, String... args) {
            return new Result(true, "borderlink.pass.ok." + key, List.of(args), passport, previous);
        }
        static Result fail(String key, String... args) { return new Result(false, "borderlink.pass.err." + key, List.of(args), null, null); }
        static Result cit(CitizenshipService.Eligibility e) { return new Result(false, e.key(), e.args(), null, null); }
    }

    /** One thing the passenger could do here, and if not, exactly why not. */
    public record Option(String action, UUID passport, boolean available, String key, List<String> args) {}

    private PassportService() {}

    /** Why the country cannot be dealt with here at all (null = it can). */
    private static Result guard(BorderLinkData data, Country country, UUID holder) {
        if (country == null) return Result.fail("unknown_country");
        if (!country.selfServiceIssuance()) return Result.fail("disabled", country.displayName());
        if (Documents.revocationBlocks(data.passports(), holder, country.id())) return Result.fail("revoked", country.displayName());
        return null;
    }

    /** A first passport of this country. */
    public static Result apply(BorderLinkData data, String countryId, UUID holder, String holderName, long nowTick, long nowMillis, UUID newId) {
        Country country = data.definitions().country(countryId).orElse(null);
        Result no = guard(data, country, holder);
        if (no != null) return no;
        if (data.passports().activeFor(holder, countryId).isPresent()) return Result.fail("already_holds", country.displayName());
        CitizenshipService.Eligibility e = CitizenshipService.check(data, countryId, holder, nowTick, nowMillis);
        if (!e.eligible()) return Result.cit(e);
        return data.passports().issue(newId, holder, holderName, country, nowTick)
                .map(r -> Result.ok("issued", r, null, country.displayName(), r.serial()))
                .orElseGet(() -> Result.fail("already_holds", country.displayName()));
    }

    /** Renew the named passport (expired, or within the renewal window). The old record becomes REPLACED ("renewed"). */
    public static Result renew(BorderLinkData data, String countryId, UUID holder, String holderName, UUID passportId, long nowTick, UUID newId) {
        return supersede(data, countryId, holder, holderName, passportId, PassportRecord.RENEWED, nowTick, newId);
    }

    /** Replace the named passport because it was lost. The old record becomes REPLACED ("lost") and can never be used again. */
    public static Result replaceLost(BorderLinkData data, String countryId, UUID holder, String holderName, UUID passportId, long nowTick, UUID newId) {
        return supersede(data, countryId, holder, holderName, passportId, PassportRecord.LOST, nowTick, newId);
    }

    private static Result supersede(BorderLinkData data, String countryId, UUID holder, String holderName, UUID passportId, String reason, long nowTick, UUID newId) {
        Country country = data.definitions().country(countryId).orElse(null);
        Result no = guard(data, country, holder);
        if (no != null) return no;
        // A passport that does not exist and one that belongs to someone else are the same answer: nobody learns who holds what.
        PassportRecord old = passportId == null ? null : data.passports().get(passportId).orElse(null);
        if (old == null || !old.holderId().equals(holder)) return Result.fail("no_passport");
        if (!old.countryId().equals(countryId)) return Result.fail("wrong_country", country.displayName());
        if (old.status() == PassportStatus.REVOKED) return Result.fail("revoked", country.displayName());
        if (old.status() == PassportStatus.REPLACED) return Result.fail("already_replaced", old.serial());
        if (reason.equals(PassportRecord.RENEWED) && !Documents.renewable(old, nowTick)) {
            return Result.fail("not_renewable_yet", old.serial(), Long.toString(Documents.daysLeft(old, nowTick)), Integer.toString(Documents.RENEWAL_WINDOW_DAYS));
        }
        return data.passports().supersede(old.id(), newId, holder, holderName, country, reason, nowTick)
                .map(r -> Result.ok(reason.equals(PassportRecord.RENEWED) ? "renewed" : "replaced", r, old, country.displayName(), r.serial()))
                .orElseGet(() -> Result.fail("already_replaced", old.serial()));
    }

    /**
     * What this passenger can do at a kiosk of {@code countryId} right now, each with its reason when it cannot be done. Evaluates the
     * same rules the actions apply, so a button is enabled exactly when the action would succeed.
     */
    public static List<Option> options(BorderLinkData data, String countryId, UUID holder, long nowTick, long nowMillis) {
        List<Option> out = new ArrayList<>();
        Country country = data.definitions().country(countryId).orElse(null);
        Result blocked = guard(data, country, holder);
        boolean holds = country != null && data.passports().activeFor(holder, countryId).isPresent();
        if (!holds) {
            if (blocked != null) out.add(new Option("apply", null, false, blocked.key(), blocked.args()));
            else {
                var e = CitizenshipService.check(data, countryId, holder, nowTick, nowMillis);
                out.add(new Option("apply", null, e.eligible(), e.eligible() ? "" : e.key(), e.args()));
            }
        } else {
            out.add(new Option("apply", null, false, "borderlink.pass.err.already_holds", List.of(country.displayName())));
        }
        for (PassportRecord p : data.passports().forHolder(holder)) {
            if (!p.countryId().equals(countryId) || p.status() != PassportStatus.ACTIVE) continue;
            if (blocked != null) {
                out.add(new Option("renew", p.id(), false, blocked.key(), blocked.args()));
                out.add(new Option("replace", p.id(), false, blocked.key(), blocked.args()));
                continue;
            }
            boolean can = Documents.renewable(p, nowTick);
            out.add(new Option("renew", p.id(), can, can ? "" : "borderlink.pass.err.not_renewable_yet",
                    can ? List.of() : List.of(p.serial(), Long.toString(Documents.daysLeft(p, nowTick)), Integer.toString(Documents.RENEWAL_WINDOW_DAYS))));
            out.add(new Option("replace", p.id(), true, "", List.of()));
        }
        return out;
    }
}
