package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.TimeUnits;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.TravelSummary;
import io.github.alexpitcher.borderlink.core.immigration.AccessResolver;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import io.github.alexpitcher.borderlink.core.immigration.Offer;
import io.github.alexpitcher.borderlink.core.immigration.PolicySummary;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import io.github.alexpitcher.borderlink.core.policy.PolicyEngine;
import io.github.alexpitcher.borderlink.core.registry.Documents;
import io.github.alexpitcher.borderlink.core.registry.PassengerPrefs;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import io.github.alexpitcher.borderlink.persist.ImmigrationNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Everything a passenger can ask of the server about their own documents and travel, as one surface (the passport booklet and
 * the self-service kiosk). Pure over {@link BorderLinkData}; the sessions ({@code PassengerSessions}) wrap it with the checks that
 * need the live world (is the player still at the kiosk, is the block still there, which country does it belong to now).
 *
 * <p>Rules that hold for every operation:
 * <ul>
 *   <li><b>The viewer is the authenticated player</b> ({@link Ctx#viewer}), never anything in a request. Records of anyone else
 *       cannot be asked for, whatever ids are sent.</li>
 *   <li><b>A passport id is a reference, not a credential.</b> It is looked up in the registry and must be the viewer's own; a
 *       passport that does not exist, one that belongs to someone else (a copied or a found item) and a malformed id all get the
 *       identical refusal, so nothing about other people is confirmed.</li>
 *   <li>Passport validity is the game clock (in-game days); authorizations and travel records are real UTC. They are sent as
 *       separate fields and never converted into one another. An unknown time stays unknown ({@code -1}).</li>
 *   <li>Nothing here creates a border event: stamps and receipts are views of events that already exist.</li>
 * </ul>
 */
public final class PassengerApi {

    /** @param kioskCountry the country of the kiosk <em>as it is now</em> (empty for the booklet); position is the kiosk's, for lane guidance */
    /** @param dayTime the world's time of day in ticks (what gate opening schedules follow); the plain constructor takes it from {@code nowTick} */
    public record Ctx(BorderLinkData data, UUID viewer, String viewerName, long nowMillis, long nowTick, String kioskCountry,
                      String dimension, double x, double z, boolean hasPosition, long dayTime) {
        public Ctx(BorderLinkData data, UUID viewer, String viewerName, long nowMillis, long nowTick, String kioskCountry, String dimension, double x, double z, boolean hasPosition) {
            this(data, viewer, viewerName, nowMillis, nowTick, kioskCountry, dimension, x, z, hasPosition, nowTick);
        }
    }

    public enum Kind { VIEW, ACK }

    /** @param granted for a successful issue/renew/replace: the record the session must hand an item for; @param replaced the record it superseded */
    public record Out(Kind kind, CompoundTag body, PassportRecord granted, PassportRecord replaced, CompoundTag receipt) {
        public Out(Kind kind, CompoundTag body, PassportRecord granted, PassportRecord replaced) { this(kind, body, granted, replaced, null); }
        Out(Kind kind, CompoundTag body) { this(kind, body, null, null, null); }
    }

    public static final int TRAVEL_PAGE = 6, MAX_AUTHS = 30, MAX_DESTINATIONS = 64;

    private PassengerApi() {}

    // ------------------------------------------------------------------ dispatch

    /** Booklet operations. The passport named is the one the player opened; it is re-checked on every request. */
    public static List<Out> book(Ctx c, String op, CompoundTag a) {
        try {
            UUID id = a.hasUUID("passport") ? a.getUUID("passport") : null;
            if (ownPassport(c, id).isEmpty()) return List.of(denied());
            return switch (op) {
                case "book" -> List.of(bookView(c, id));
                case "travel" -> List.of(travel(c, a.getInt("offset"), a.getInt("filter")));
                case "receipt" -> List.of(receipt(c, a.hasUUID("event") ? a.getUUID("event") : null));
                case "print_receipt" -> List.of(printReceipt(c, a.hasUUID("event") ? a.getUUID("event") : null));
                case "prefs" -> List.of(setPrefs(c, a), bookView(c, id));
                default -> List.of(ack(false, "borderlink.pass.err.bad_request", List.of()));
            };
        } catch (RuntimeException e) {
            return List.of(ack(false, "borderlink.pass.err.bad_request", List.of()));
        }
    }

    /** Kiosk operations, for the kiosk's country in {@link Ctx#kioskCountry}. */
    public static List<Out> kiosk(Ctx c, String op, CompoundTag a) {
        try {
            return switch (op) {
                case "k_home" -> List.of(home(c));
                case "k_apply" -> mutate(c, PassportService.apply(c.data(), c.kioskCountry(), c.viewer(), c.viewerName(), c.nowTick(), c.nowMillis(), UUID.randomUUID()));
                case "k_renew" -> mutate(c, PassportService.renew(c.data(), c.kioskCountry(), c.viewer(), c.viewerName(), a.hasUUID("passport") ? a.getUUID("passport") : null, c.nowTick(), UUID.randomUUID()));
                case "k_replace" -> mutate(c, PassportService.replaceLost(c.data(), c.kioskCountry(), c.viewer(), c.viewerName(), a.hasUUID("passport") ? a.getUUID("passport") : null, c.nowTick(), UUID.randomUUID()));
                case "k_visa" -> visa(c, a);
                case "k_eligibility" -> List.of(eligibility(c, a.getString("destination"), a.hasUUID("passport") ? a.getUUID("passport") : null));
                case "k_requirements" -> List.of(requirements(c, a.getString("country")));
                case "k_prefs" -> List.of(setPrefs(c, a), home(c));
                default -> List.of(ack(false, "borderlink.pass.err.bad_request", List.of()));
            };
        } catch (RuntimeException e) {
            return List.of(ack(false, "borderlink.pass.err.bad_request", List.of()));
        }
    }

    static boolean isMutation(String op) { return op.equals("k_apply") || op.equals("k_renew") || op.equals("k_replace") || op.equals("k_visa"); }

    // ------------------------------------------------------------------ own passport (holder-only)

    /** The passport if it exists AND is the viewer's. Anything else is empty, whatever the reason. */
    static Optional<PassportRecord> ownPassport(Ctx c, UUID id) {
        if (id == null) return Optional.empty();
        return c.data().passports().get(id).filter(p -> p.holderId().equals(c.viewer()));
    }

    static Out denied() { return ack(false, "borderlink.pass.err.not_yours", List.of()); }

    static Out ack(boolean ok, String key, List<String> args) {
        CompoundTag t = new CompoundTag();
        t.putString("type", "ack");
        t.putBoolean("ok", ok);
        t.putString("key", key);
        ListTag l = new ListTag();
        for (String s : args) l.add(StringTag.valueOf(s));
        t.put("args", l);
        return new Out(Kind.ACK, t);
    }

    // ------------------------------------------------------------------ the booklet

    static Out bookView(Ctx c, UUID id) {
        var d = c.data();
        PassportRecord p = ownPassport(c, id).orElseThrow();
        CompoundTag t = new CompoundTag();
        t.putString("type", "book");
        t.putLong("now", c.nowMillis());
        t.put("passport", passportTag(c, p));
        ListTag others = new ListTag();
        for (PassportRecord o : d.passports().forHolder(c.viewer())) {
            if (o.id().equals(p.id()) || o.status() == PassportStatus.REPLACED) continue;   // superseded ones are history, reachable through the successor link
            CompoundTag e = new CompoundTag();
            e.putUUID("id", o.id()); e.putString("serial", o.serial());
            e.putString("country_name", name(d, o.countryId()));
            e.putString("status", Documents.statusOf(o, c.nowTick()).name().toLowerCase(java.util.Locale.ROOT));
            others.add(e);
        }
        t.put("others", others);
        ListTag auths = new ListTag();
        d.immigration().authorizations().forHolder(c.viewer()).stream().filter(x -> x.nationalityId().equals(p.countryId()))
                .sorted(Comparator.comparingLong(Authorization::issuedAt).reversed()).limit(MAX_AUTHS).forEach(x -> auths.add(authTag(c, x)));
        t.put("auths", auths);
        TravelSummary s = d.ledger().summaryOf(c.viewer());
        t.put("stats", statsTag(c, s));
        t.put("travel", travelTag(c, 0, 0));
        t.put("prefs", prefsTag(c));
        return new Out(Kind.VIEW, t);
    }

    static CompoundTag passportTag(Ctx c, PassportRecord p) {
        var d = c.data();
        CompoundTag t = new CompoundTag();
        t.putUUID("id", p.id());
        t.putString("serial", p.serial());
        t.putString("holder", p.holderName());
        t.put("country", countryTag(d.definitions().country(p.countryId()).orElse(null), p.countryId()));
        t.putString("status", Documents.statusOf(p, c.nowTick()).name().toLowerCase(java.util.Locale.ROOT));
        // Game clock: ticks and in-game days. Deliberately not a calendar date.
        t.putLong("issued_tick", p.issuedAtTick());
        t.putLong("expires_tick", p.expiresAtTick());
        t.putLong("now_tick", c.nowTick());
        t.putLong("days_left", Documents.daysLeft(p, c.nowTick()));
        t.putBoolean("renewable", Documents.renewable(p, c.nowTick()));
        t.putString("end_reason", p.endReason());
        if (p.successorId() != null) d.passports().get(p.successorId()).ifPresent(s -> t.putString("successor", s.serial()));
        for (PassportRecord o : d.passports().forHolder(p.holderId())) {
            if (p.id().equals(o.successorId())) { t.putString("predecessor", o.serial()); break; }
        }
        return t;
    }

    static CompoundTag countryTag(Country k, String id) {
        CompoundTag t = new CompoundTag();
        t.putString("id", id);
        if (k == null) { t.putString("name", id); t.putString("demonym", id); t.putString("code", ""); t.putInt("colour", 0x5A6270); t.putInt("cover_colour", 0x5A6270); return t; }
        t.putString("name", k.displayName());
        t.putString("demonym", k.demonym());
        t.putString("code", k.code());
        t.putInt("colour", k.colour());
        t.putInt("cover_colour", k.effectivePassportCover());
        if (!k.passportDesign().titleLine().isEmpty()) {
            t.putString("issuer_title", k.passportDesign().titleLine());
        }
        t.putString("pattern", k.flag().pattern().name());
        t.put("flag", new IntArrayTag(k.flag().colours().stream().mapToInt(Integer::intValue).toArray()));
        ListTag langs = new ListTag();
        for (String l : k.languages()) langs.add(StringTag.valueOf(l));
        t.put("langs", langs);
        return t;
    }

    static CompoundTag authTag(Ctx c, Authorization a) {
        CompoundTag t = ImmigrationNbt.write(a);
        t.remove("consumed");   // the replay ledger is the server's, not something the screen needs
        t.putString("state", a.statusAt(c.nowMillis()).name().toLowerCase(java.util.Locale.ROOT));
        t.putString("issuer_name", name(c.data(), a.issuerCountryId()));
        t.putString("nationality_name", name(c.data(), a.nationalityId()));
        t.putInt("remaining", a.remaining());
        return t;
    }

    static String name(BorderLinkData d, String countryId) { return d.definitions().country(countryId).map(Country::displayName).orElse(countryId); }

    // ------------------------------------------------------------------ travel records (holder-only, from the ledger)

    /** filter: 0 = all, 1 = entries, 2 = departures */
    static Out travel(Ctx c, int offset, int filter) {
        CompoundTag t = new CompoundTag();
        t.putString("type", "travel");
        t.put("travel", travelTag(c, offset, filter));
        return new Out(Kind.VIEW, t);
    }

    static CompoundTag travelTag(Ctx c, int offset, int filter) {
        if (filter == 3) return staysTag(c, offset);
        Clearance only = filter == 1 ? Clearance.ENTRY : filter == 2 ? Clearance.DEPARTURE : null;
        var page = c.data().ledger().stampsOf(c.viewer(), only, offset, TRAVEL_PAGE);
        CompoundTag t = new CompoundTag();
        t.putInt("offset", page.offset());
        t.putInt("total", page.total());
        t.putInt("filter", filter);
        ListTag rows = new ListTag();
        for (BorderEvent e : page.rows()) rows.add(stampTag(c, e));
        t.put("rows", rows);
        return t;
    }

    /** The same record as stays: an entry and its exit side by side, or alone and labelled (#137). Holder-only, like the stamps. */
    static CompoundTag staysTag(Ctx c, int offset) {
        var page = c.data().ledger().staysOf(c.viewer(), offset, TRAVEL_PAGE);
        CompoundTag t = new CompoundTag();
        t.putInt("offset", page.offset());
        t.putInt("total", page.total());
        t.putInt("filter", 3);
        ListTag rows = new ListTag();
        for (var stay : page.rows()) {
            CompoundTag r = new CompoundTag();
            r.putString("basis", stay.basis().name());
            if (stay.entry() != null) r.put("entry", stampTag(c, stay.entry()));
            if (stay.exit() != null) r.put("exit", stampTag(c, stay.exit()));
            rows.add(r);
        }
        t.put("rows", rows);
        return t;
    }

    static CompoundTag stampTag(Ctx c, BorderEvent e) {
        var d = c.data();
        CompoundTag t = new CompoundTag();
        t.putUUID("id", e.id());
        t.putString("clearance", e.clearance().name());
        t.putString("authority", e.authorityCountryId());
        t.putString("authority_name", name(d, e.authorityCountryId()));
        Country auth = d.definitions().country(e.authorityCountryId()).orElse(null);
        t.putInt("authority_colour", auth == null ? 0x5A6270 : auth.colour());
        t.putString("authority_code", auth == null ? "" : auth.code());
        t.putString("checkpoint", e.checkpointName());
        t.putString("from", e.fromCountryId());
        t.putString("from_name", e.fromCountryId().isEmpty() ? "" : name(d, e.fromCountryId()));
        t.putString("to", e.toCountryId());
        t.putString("to_name", e.toCountryId().isEmpty() ? "" : name(d, e.toCountryId()));
        t.putLong("at", e.epochMillisUtc());              // -1 = unknown: never guessed
        t.putString("serial", e.passportSerial());
        t.putBoolean("no_document", e.passportId() == null);
        t.putBoolean("legacy", e.legacy());
        return t;
    }

    static Out receipt(Ctx c, UUID eventId) {
        Optional<BorderEvent> e = eventId == null ? Optional.empty() : c.data().ledger().receiptOf(c.viewer(), eventId);
        if (e.isEmpty()) return ack(false, "borderlink.pass.err.no_receipt", List.of());
        CompoundTag t = new CompoundTag();
        t.putString("type", "receipt");
        CompoundTag s = stampTag(c, e.get());
        s.putString("basis", e.get().basis());
        s.putLong("stay_until", e.get().stayUntilMillis());
        s.putLong("policy_revision", e.get().policyRevision());
        t.put("stamp", s);
        return new Out(Kind.VIEW, t);
    }

    /**
     * The holder asks for a paper souvenir of one of their own crossings (#137). Only an event in the viewer's own ledger can be printed
     * (the same lookup as {@link #receipt}); the result carries the fields to snapshot and the session hands the item over. It creates no
     * border event and the item is read back by nothing.
     */
    static Out printReceipt(Ctx c, UUID eventId) {
        Optional<BorderEvent> e = eventId == null ? Optional.empty() : c.data().ledger().receiptOf(c.viewer(), eventId);
        if (e.isEmpty()) return ack(false, "borderlink.pass.err.no_receipt", List.of());
        CompoundTag s = stampTag(c, e.get());
        s.putLong("stay_until", e.get().stayUntilMillis());
        return new Out(Kind.ACK, ack(true, "borderlink.pass.ok.receipt_printed", List.of()).body(), null, null, s);
    }

    static CompoundTag statsTag(Ctx c, TravelSummary s) {
        CompoundTag t = new CompoundTag();
        t.putInt("entries", s.entries());
        t.putInt("departures", s.departures());
        t.putInt("unclassified", s.unclassified());
        t.putInt("undated", s.undated());
        t.putLong("first", s.firstMillis());
        t.putLong("last", s.lastMillis());
        ListTag v = new ListTag();
        for (var x : s.visited()) {
            CompoundTag e = new CompoundTag();
            e.putString("country", x.countryId()); e.putString("name", name(c.data(), x.countryId()));
            e.putInt("entries", x.entries()); e.putLong("last", x.lastMillis());
            v.add(e);
        }
        t.put("visited", v);
        return t;
    }

    // ------------------------------------------------------------------ reminders (private to the holder)

    static CompoundTag prefsTag(Ctx c) {
        var r = c.data().passports().prefs().remindersOf(c.viewer());
        CompoundTag t = new CompoundTag();
        t.putBoolean("enabled", r.enabled());
        t.putInt("lead_days", r.leadDays());
        return t;
    }

    private static Out setPrefs(Ctx c, CompoundTag a) {
        var cur = c.data().passports().prefs().remindersOf(c.viewer());
        boolean enabled = a.contains("enabled") ? a.getBoolean("enabled") : cur.enabled();
        int lead = a.contains("lead_days") ? a.getInt("lead_days") : cur.leadDays();
        c.data().passports().prefs().setReminders(c.viewer(), new PassengerPrefs.Reminders(enabled, lead));
        return ack(true, "borderlink.pass.ok.prefs_saved", List.of());
    }

    // ------------------------------------------------------------------ the kiosk

    private static Out home(Ctx c) {
        var d = c.data();
        Country k = d.definitions().country(c.kioskCountry()).orElse(null);
        CompoundTag t = new CompoundTag();
        t.putString("type", "kiosk");
        t.putLong("now", c.nowMillis());
        t.put("country", countryTag(k, c.kioskCountry()));
        if (k == null) { t.putBoolean("unbound", true); return new Out(Kind.VIEW, t); }
        t.putBoolean("self_service", k.selfServiceIssuance());
        ListTag nats = new ListTag();
        for (Documents.Held h : Documents.nationalities(d.passports(), c.viewer(), c.nowTick())) nats.add(passportTag(c, h.passport()));
        t.put("passports", nats);
        ListTag options = new ListTag();
        for (PassportService.Option o : PassportService.options(d, k.id(), c.viewer(), c.nowTick(), c.nowMillis())) {
            CompoundTag e = new CompoundTag();
            e.putString("action", o.action());
            if (o.passport() != null) e.putUUID("passport", o.passport());
            e.putBoolean("available", o.available());
            e.putString("key", o.key());
            ListTag args = new ListTag();
            for (String s : o.args()) args.add(StringTag.valueOf(s));
            e.put("args", args);
            options.add(e);
        }
        t.put("options", options);
        // Authorizations: everything the viewer holds (whoever issued it), newest first.
        ListTag auths = new ListTag();
        d.immigration().authorizations().forHolder(c.viewer()).stream().sorted(Comparator.comparingLong(Authorization::issuedAt).reversed())
                .limit(MAX_AUTHS).forEach(x -> auths.add(authTag(c, x)));
        t.put("auths", auths);
        // What this kiosk's country issues, per usable passport, with the reason when an application would be refused.
        ImmigrationPolicy policy = d.immigration().effective(k);
        ListTag offers = new ListTag();
        for (PassportRecord p : d.passports().forHolder(c.viewer())) {
            if (p.status() != PassportStatus.ACTIVE || p.isExpiredAt(c.nowTick()) || p.countryId().equals(k.id())) continue;
            for (AuthKind kind : AuthKind.values()) {
                Offer o = policy.offers().get(kind);
                if (o == null || !o.enabled() || kind == AuthKind.RESIDENCE) continue;
                CompoundTag e = new CompoundTag();
                e.putUUID("passport", p.id());
                e.putString("kind", kind.name());
                e.putInt("validity", o.validityDays()); e.putInt("stay", o.stayDays()); e.putInt("entries", o.entries());
                var no = ImmigrationService.applyCheck(d, c.viewer(), p.id(), k.id(), kind, c.nowTick(), c.nowMillis());
                e.putString("blocked", no == null ? "" : no.key());
                offers.add(e);
            }
        }
        t.put("offers", offers);
        t.put("prefs", prefsTag(c));
        t.put("destinations", destinations(d, c.dimension()));
        return new Out(Kind.VIEW, t);
    }

    private static ListTag destinations(BorderLinkData d, String dimension) {
        ListTag l = new ListTag();
        d.definitions().countries().values().stream()
                .filter(k -> dimension == null || dimension.isEmpty() || NetworkScope.inDimension(d, dimension, k.id()))
                .sorted(Comparator.comparing(Country::displayName, String.CASE_INSENSITIVE_ORDER))
                .limit(MAX_DESTINATIONS).forEach(k -> {
            CompoundTag e = countryTag(k, k.id());
            l.add(e);
        });
        return l;
    }

    private static List<Out> mutate(Ctx c, PassportService.Result r) {
        List<Out> out = new ArrayList<>();
        out.add(new Out(Kind.ACK, ack(r.ok(), r.key(), r.args()).body(), r.passport(), r.previous()));
        out.add(home(c));
        return out;
    }

    private static List<Out> visa(Ctx c, CompoundTag a) {
        var kind = AuthKind.valueOf(a.getString("kind"));
        var r = ImmigrationService.apply(c.data(), c.viewer(), c.viewerName(), a.hasUUID("passport") ? a.getUUID("passport") : null, c.kioskCountry(), kind, c.nowTick(), c.nowMillis());
        return List.of(ack(r.ok(), r.key(), r.args()), home(c));
    }

    // ------------------------------------------------------------------ pre-travel eligibility and requirements

    /** One thing to do about a refusal. {@code key} is under {@code borderlink.pass.next.}. */
    record Next(String key, List<String> args) {}

    private static CompoundTag nextTag(Next n) {
        CompoundTag t = new CompoundTag();
        t.putString("key", "borderlink.pass.next." + n.key());
        ListTag l = new ListTag();
        for (String s : n.args()) l.add(StringTag.valueOf(s));
        t.put("args", l);
        return t;
    }

    /**
     * Would each of the viewer's passports be admitted to {@code destination} right now, why, and what to do next. Evaluated by the
     * gate's own entry rules ({@link PolicyEngine#preview}), so it cannot disagree with the gate; it is information, not a promise.
     */
    static Out eligibility(Ctx c, String destinationId, UUID chosen) {
        var d = c.data();
        Country dest = d.definitions().country(destinationId).orElse(null);
        if (dest == null || (c.dimension() != null && !c.dimension().isEmpty() && !NetworkScope.inDimension(d, c.dimension(), dest.id()))) {
            return ack(false, "borderlink.pass.err.unknown_country", List.of());
        }
        PolicyEngine.Context ctx = new PolicyEngine.Context(d.definitions(), d.passports(), d.immigration(), c.nowTick(), c.nowMillis(),
                NetworkScope.recognisedAtDestination(d, dest.id(), c.dimension()));
        PolicyEngine engine = new PolicyEngine();
        CompoundTag t = new CompoundTag();
        t.putString("type", "eligibility");
        t.putLong("now", c.nowMillis());
        t.put("destination", countryTag(dest, dest.id()));
        ListTag results = new ListTag();
        UUID best = null;
        // The documents that count: each nationality's latest passport (valid or expired). Revoked ones are reported, not evaluated.
        List<PassportRecord> docs = new ArrayList<>();
        for (Documents.Held h : Documents.nationalities(d.passports(), c.viewer(), c.nowTick())) docs.add(h.passport());
        Set<String> revokedCountries = new LinkedHashSet<>();
        for (PassportRecord p : d.passports().forHolder(c.viewer())) if (Documents.revocationBlocks(d.passports(), c.viewer(), p.countryId())) revokedCountries.add(p.countryId());
        for (PassportRecord p : docs) {
            PolicyEngine.Preview pv = engine.preview(p, dest.id(), ctx);
            CompoundTag r = new CompoundTag();
            r.put("passport", passportTag(c, p));
            r.putBoolean("admitted", pv.admitted());
            r.putString("basis", pv.info().basis());
            r.putLong("stay_until", pv.access() == null ? 0 : pv.access().stayUntil());
            if (!pv.admitted()) {
                r.putString("denial", pv.denial().translationKey());
                ListTag args = new ListTag();
                for (String s : pv.denialArgs()) args.add(StringTag.valueOf(s));
                r.put("denial_args", args);
            }
            ListTag steps = new ListTag();
            if (pv.access() != null) for (var s : pv.access().steps()) {
                CompoundTag e = new CompoundTag();
                e.putString("key", s.key());
                ListTag args = new ListTag();
                for (String x : s.args()) args.add(StringTag.valueOf(x));
                e.put("args", args);
                steps.add(e);
            }
            r.put("steps", steps);
            ListTag next = new ListTag();
            for (Next n : nextActions(d, c, p, dest, pv)) next.add(nextTag(n));
            r.put("next", next);
            results.add(r);
            if (pv.admitted() && (best == null || p.id().equals(chosen))) best = p.id();
        }
        t.put("results", results);
        if (best != null) t.putUUID("best", best);
        ListTag revoked = new ListTag();
        for (String id : revokedCountries) revoked.add(StringTag.valueOf(name(d, id)));
        t.put("revoked", revoked);
        t.putBoolean("no_documents", docs.isEmpty());
        if (docs.isEmpty()) {
            ListTag next = new ListTag();
            next.add(nextTag(new Next("get_passport", List.of())));
            t.put("next", next);
        }
        // Lanes: only when the kiosk's position is known AND one of the traveller's documents would be accepted for this journey. For a
        // traveller who would be refused (or who holds no document) no lane is suggested at all: pointing them at a gate would be a
        // recommendation the gate is about to reverse. "Listed open" is the operator's configured state (BMS), not a live check: the
        // lane's chunk may be unloaded or the gate faulted or obstructed, which only the gate itself knows when the passport is scanned.
        if (c.hasPosition()) {
            final UUID pick = best;
            PassportRecord lanePassport = pick == null ? null : docs.stream().filter(p -> p.id().equals(pick)).findFirst().orElse(null);
            if (lanePassport == null) {
                t.putBoolean("lanes_withheld", true);
            } else {
                ListTag lanes = new ListTag();
                for (LaneGuide.Lane l : LaneGuide.near(d, c.dimension(), c.x(), c.z(), dest.id(), lanePassport.countryId(), LaneGuide.DEFAULT_RADIUS, LaneGuide.MAX_RESULTS, c.dayTime())) {
                    CompoundTag e = new CompoundTag();
                    e.putString("checkpoint", l.checkpoint());
                    e.putString("clearance", l.clearance().name());
                    e.putString("authority_name", name(d, l.authority()));
                    e.putString("category", l.category().name());
                    e.putBoolean("open", l.open());   // configured (BMS NORMAL), not verified live
                    e.putString("state", l.state().name());
                    e.putInt("distance", l.distance());
                    e.putInt("x", l.x()); e.putInt("y", l.y()); e.putInt("z", l.z());
                    lanes.add(e);
                }
                t.put("lanes", lanes);
            }
        }
        return new Out(Kind.VIEW, t);
    }

    /** Practical next steps for a refusal: always something the passenger can do, or an honest "nothing self-service can change this". */
    private static List<Next> nextActions(BorderLinkData d, Ctx c, PassportRecord p, Country dest, PolicyEngine.Preview pv) {
        List<Next> out = new ArrayList<>();
        String issuer = name(d, p.countryId());
        if (pv.admitted()) { out.add(new Next("go", List.of(dest.displayName()))); return out; }
        switch (pv.denial()) {
            case DOCUMENT_EXPIRED, DOCUMENT_EXPIRES_TOO_SOON -> out.add(new Next("renew", List.of(p.serial(), issuer)));
            case DOCUMENT_REVOKED -> out.add(new Next("contact_authority", List.of(issuer)));
            case DOCUMENT_BLACKLISTED -> out.add(new Next("contact_authority", List.of(dest.displayName())));
            case DOCUMENT_REPLACED -> out.add(new Next("use_replacement", List.of(p.serial())));
            case ETA_REQUIRED, VISA_REQUIRED -> {
                ImmigrationPolicy policy = d.immigration().effective(dest);
                var needed = pv.access() == null ? null : pv.access().access();
                List<String> kinds = new ArrayList<>();
                if (needed != null) for (AuthKind k : AccessResolver.accepted(needed)) {
                    Offer o = policy.offers().get(k);
                    if (o != null && o.enabled() && (o.eligible().isEmpty() || o.eligible().contains(p.countryId()))) kinds.add(k.key());
                }
                if (kinds.isEmpty()) out.add(new Next("not_offered", List.of(dest.displayName())));
                else out.add(new Next("apply_authorization", List.of(String.join(" / ", kinds), dest.displayName())));
            }
            case AUTHORIZATION_EXPIRED, AUTHORIZATION_REVOKED, AUTHORIZATION_EXHAUSTED -> out.add(new Next("apply_new_authorization", List.of(dest.displayName())));
            case AUTHORIZATION_NOT_YET_VALID -> out.add(new Next("wait_authorization", List.of(dest.displayName())));
            case ENTRY_NOT_PERMITTED, ENTRY_RESTRICTED -> out.add(new Next("contact_authority", List.of(dest.displayName())));
            default -> out.add(new Next("contact_authority", List.of(dest.displayName())));
        }
        return out;
    }

    /** What the destination currently requires, in words (its effective policy), and what that means for each of the viewer's nationalities. */
    static Out requirements(Ctx c, String countryId) {
        var d = c.data();
        Country k = d.definitions().country(countryId).orElse(null);
        if (k == null || (c.dimension() != null && !c.dimension().isEmpty() && !NetworkScope.inDimension(d, c.dimension(), k.id()))) {
            return ack(false, "borderlink.pass.err.unknown_country", List.of());
        }
        CompoundTag t = new CompoundTag();
        t.putString("type", "requirements");
        t.put("country", countryTag(k, k.id()));
        ListTag lines = new ListTag();
        for (PolicySummary.Line l : PolicySummary.of(d.immigration().effective(k), id -> name(d, id))) {
            CompoundTag e = new CompoundTag();
            e.putString("key", l.key());
            ListTag args = new ListTag();
            for (String s : l.args()) args.add(StringTag.valueOf(s));
            e.put("args", args);
            lines.add(e);
        }
        t.put("lines", lines);
        return new Out(Kind.VIEW, t);
    }
}
