package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.immigration.Held;
import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.immigration.AccessResolver;
import io.github.alexpitcher.borderlink.core.immigration.Agreement;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import io.github.alexpitcher.borderlink.core.immigration.Offer;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import io.github.alexpitcher.borderlink.persist.ImmigrationNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

/**
 * The immigration screens' protocol, independent of any player or connection: a request is an operation name plus a small NBT body,
 * the answer is one or more bodies. Everything is validated here and nothing in a request is believed beyond what it names: who is
 * asking, what they may administer and where they stand come from the {@link Ctx} the session layer built from the live player.
 *
 * <p>Two contexts. {@code ADMIN}: the country-administration screens (policy, agreements, issued authorizations, restrictions).
 * {@code KIOSK}: a traveller at a passport kiosk, applying for an authorization of the kiosk's own country.
 */
public final class ImmApi {

    public enum Kind { VIEW, PREVIEW, ACK }

    public record Out(Kind kind, CompoundTag body) {}

    /** @param kioskCountry the country a kiosk issues for (empty for the admin context) */
    public record Ctx(BorderLinkData data, Actor actor, long nowMillis, long nowTick, String kioskCountry, Function<UUID, Optional<String>> onlineName,
                      List<UUID> online) {}

    public static final int MAX_AUTHS = 300, MAX_AUDIT = 30, MAX_PEOPLE = 200;

    private ImmApi() {}

    // ------------------------------------------------------------------ admin

    public static List<Out> admin(Ctx c, String op, CompoundTag a) {
        try {
            return switch (op) {
                case "view" -> List.of(view(c, a.getString("country")));
                case "preview" -> List.of(preview(c, a));
                default -> mutate(c, op, a);
            };
        } catch (RuntimeException e) {
            // A malformed body (a value the domain model refuses) is a refused request, not a crash and not a partial change.
            return List.of(ack(new ImmigrationService.Result(false, "borderlink.imm.err.bad_request", List.of(), null)));
        }
    }

    private static List<Out> mutate(Ctx c, String op, CompoundTag a) {
        var d = c.data();
        var who = c.actor();
        String country = a.getString("country");
        ImmigrationService.Result r = switch (op) {
            case "save_policy" -> ImmigrationService.savePolicy(d, who, country, ImmigrationNbt.readPolicy(a.getCompound("policy")), a.getLong("revision"), c.nowMillis());
            case "propose" -> ImmigrationService.propose(d, who, country, ImmigrationNbt.readTerms(a.getCompound("terms")), c.nowMillis());
            case "accept" -> ImmigrationService.accept(d, who, a.getUUID("id"), country, a.getString("digest"), c.nowMillis());
            case "decline" -> ImmigrationService.decline(d, who, a.getUUID("id"), country, c.nowMillis());
            case "withdraw" -> ImmigrationService.withdraw(d, who, a.getUUID("id"), country, c.nowMillis());
            case "leave" -> ImmigrationService.leave(d, who, a.getUUID("id"), country, c.nowMillis());
            case "revise" -> ImmigrationService.revise(d, who, a.getUUID("id"), country, ImmigrationNbt.readTerms(a.getCompound("terms")), c.nowMillis());
            case "amend" -> ImmigrationService.amend(d, who, a.getUUID("id"), country, ImmigrationNbt.readTerms(a.getCompound("terms")), c.nowMillis());
            case "revoke" -> ImmigrationService.revoke(d, who, a.getUUID("id"), a.getString("reason"), c.nowMillis());
            case "grant_residence" -> ImmigrationService.grantResidence(d, who, country, a.getUUID("holder"), a.getInt("days"), c.nowTick(), c.nowMillis());
            case "restrict" -> {
                UUID holder = a.getUUID("holder");
                int days = a.getInt("days");
                yield ImmigrationService.restrict(d, who, country, holder, nameOf(c, holder), a.getString("reason"), days <= 0 ? 0 : c.nowMillis() + days * AccessResolver.DAY_MS, c.nowMillis());
            }
            case "lift" -> ImmigrationService.lift(d, who, a.getUUID("id"), c.nowMillis());
            default -> new ImmigrationService.Result(false, "borderlink.imm.err.bad_request", List.of(), null);
        };
        List<Out> out = new ArrayList<>();
        out.add(ack(r));
        if (r.ok() || "borderlink.imm.err.stale_policy".equals(r.key()) || "borderlink.imm.err.stale_terms".equals(r.key())) out.add(view(c, country));
        return out;
    }

    /** A holder the server knows: someone online now, or someone who holds a passport. Never a name the client typed. */
    private static String nameOf(Ctx c, UUID id) {
        Optional<String> online = c.onlineName().apply(id);
        if (online.isPresent()) return online.get();
        return c.data().passports().forHolder(id).stream().map(PassportRecord::holderName).findFirst().orElseThrow(() -> new IllegalArgumentException("unknown person"));
    }

    private static Out ack(ImmigrationService.Result r) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("ok", r.ok());
        t.putString("key", r.key());
        ListTag args = new ListTag();
        for (String s : r.args()) args.add(StringTag.valueOf(s));
        t.put("args", args);
        if (r.id() != null) t.putUUID("id", r.id());
        return new Out(Kind.ACK, t);
    }

    /** What the admin screens show for one country (the first they may administer when none, or an unauthorised one, is asked for). */
    public static Out view(Ctx c, String requested) {
        var d = c.data();
        CompoundTag t = new CompoundTag();
        t.putLong("now", c.nowMillis());
        t.putBoolean("global", c.actor().authorized());
        TreeSet<String> mine = new TreeSet<>();
        for (Country k : d.definitions().countries().values()) if (c.actor().canAdminister(k.id())) mine.add(k.id());
        ListTag all = new ListTag();
        for (Country k : d.definitions().countries().values().stream().sorted(Comparator.comparing(Country::displayName)).toList()) {
            CompoundTag e = new CompoundTag();
            e.putString("id", k.id()); e.putString("name", k.displayName()); e.putString("demonym", k.demonym()); e.putString("code", k.code());
            e.putBoolean("mine", mine.contains(k.id()));
            all.add(e);
        }
        t.put("countries", all);
        String country = mine.contains(requested) ? requested : mine.isEmpty() ? "" : mine.first();
        t.putString("country", country);
        if (country.isEmpty()) return new Out(Kind.VIEW, t);
        Country k = d.definitions().country(country).orElseThrow();
        var imm = d.immigration();
        t.put("policy", ImmigrationNbt.write(imm.effective(k)));
        t.putLong("revision", imm.revision(country));
        ListTag hist = new ListTag();
        for (var v : imm.history(country)) {
            CompoundTag h = new CompoundTag();
            h.putLong("revision", v.revision()); h.putLong("at", v.atMillis()); h.putString("by", v.byName());
            h.put("policy", ImmigrationNbt.write(v.policy()));
            hist.add(h);
        }
        t.put("history", hist);
        ListTag ag = new ListTag();
        for (Agreement x : imm.agreements().involving(country)) ag.add(ImmigrationNbt.write(x));
        t.put("agreements", ag);
        ListTag au = new ListTag();
        imm.authorizations().issuedBy(country).stream().sorted(Comparator.comparingLong(Authorization::issuedAt).reversed().thenComparing(Authorization::id)).limit(MAX_AUTHS)
                .forEach(x -> au.add(ImmigrationNbt.write(x)));
        t.put("authorizations", au);
        ListTag rs = new ListTag();
        imm.restrictions().all().stream().filter(x -> x.countryId().equals(country)).forEach(x -> rs.add(ImmigrationNbt.write(x)));
        t.put("restrictions", rs);
        ListTag audit = new ListTag();
        for (var e : d.territory().audit().latestVisibleTo(200, c.actor().authorized(), c.actor().countries())) {
            if (!e.countries().contains(country) || audit.size() >= MAX_AUDIT) continue;
            CompoundTag x = new CompoundTag();
            x.putLong("at", e.epochMillisUtc()); x.putString("by", e.actorName()); x.putString("what", e.summary());
            audit.add(x);
        }
        t.put("audit", audit);
        // People that can be named for residence / restrictions: online players and holders of a passport. Names come from the server.
        ListTag people = new ListTag();
        java.util.LinkedHashMap<UUID, String> known = new java.util.LinkedHashMap<>();
        for (UUID u : c.online()) c.onlineName().apply(u).ifPresent(n -> known.put(u, n));
        for (PassportRecord p : d.passports().all()) if (known.size() < MAX_PEOPLE) known.putIfAbsent(p.holderId(), p.holderName());
        known.forEach((u, n) -> { CompoundTag p = new CompoundTag(); p.putUUID("id", u); p.putString("name", n); people.add(p); });
        t.put("people", people);
        return new Out(Kind.VIEW, t);
    }

    private static Out preview(Ctx c, CompoundTag a) {
        String country = a.getString("country");
        ImmigrationPolicy draft = ImmigrationNbt.readPolicy(a.getCompound("policy"));
        var held = Held.valueOf(a.getString("held"));
        var kind = AuthKind.valueOf(a.getString("kind"));
        var r = ImmigrationService.preview(c.data(), c.actor(), country, draft, a.getString("nationality"), held, kind, c.nowMillis());
        CompoundTag t = new CompoundTag();
        if (r.isEmpty()) { t.putBoolean("valid", false); return new Out(Kind.PREVIEW, t); }
        var x = r.get();
        t.putBoolean("valid", true);
        t.putBoolean("admitted", x.admitted());
        t.putString("access", x.access().key());
        t.putString("basis", x.basis());
        t.putString("denial", x.denial() == null ? "" : x.denial().translationKey());
        t.putLong("stay_until", x.stayUntil());
        ListTag steps = new ListTag();
        for (var s : x.steps()) {
            CompoundTag e = new CompoundTag();
            e.putString("key", s.key());
            ListTag args = new ListTag();
            for (String arg : s.args()) args.add(StringTag.valueOf(arg));
            e.put("args", args);
            steps.add(e);
        }
        t.put("steps", steps);
        return new Out(Kind.PREVIEW, t);
    }

    // ------------------------------------------------------------------ kiosk

    public static List<Out> kiosk(Ctx c, String op, CompoundTag a) {
        try {
            if (op.equals("k_apply")) {
                var kind = AuthKind.valueOf(a.getString("kind"));
                var r = ImmigrationService.apply(c.data(), c.actor().id(), c.actor().name(), a.getUUID("passport"), c.kioskCountry(), kind, c.nowTick(), c.nowMillis());
                return List.of(ack(r), kioskView(c, a.hasUUID("passport") ? a.getUUID("passport") : null));
            }
            return List.of(kioskView(c, a.hasUUID("passport") ? a.getUUID("passport") : null));
        } catch (RuntimeException e) {
            return List.of(ack(new ImmigrationService.Result(false, "borderlink.imm.err.bad_request", List.of(), null)));
        }
    }

    /** The kiosk's country, the traveller's usable passports, and for the chosen one what it needs here and what can be applied for. */
    static Out kioskView(Ctx c, UUID chosen) {
        var d = c.data();
        UUID me = c.actor().id();
        CompoundTag t = new CompoundTag();
        t.putLong("now", c.nowMillis());
        Country k = d.definitions().country(c.kioskCountry()).orElse(null);
        if (k == null) { t.putString("country", ""); return new Out(Kind.VIEW, t); }
        t.putString("country", k.id());
        t.putString("country_name", k.displayName());
        ListTag pps = new ListTag();
        List<PassportRecord> usable = new ArrayList<>();
        for (PassportRecord p : d.passports().forHolder(me)) {
            if (p.status() != PassportStatus.ACTIVE || p.isExpiredAt(c.nowTick())) continue;
            usable.add(p);
            CompoundTag e = new CompoundTag();
            e.putUUID("id", p.id()); e.putString("serial", p.serial()); e.putString("country", p.countryId());
            e.putString("country_name", d.definitions().country(p.countryId()).map(Country::displayName).orElse(p.countryId()));
            pps.add(e);
        }
        t.put("passports", pps);
        PassportRecord pick = usable.stream().filter(p -> p.id().equals(chosen)).findFirst().orElse(usable.isEmpty() ? null : usable.get(0));
        if (pick != null) {
            t.putUUID("passport", pick.id());
            ImmigrationPolicy policy = d.immigration().effective(k);
            boolean own = pick.countryId().equals(k.id());
            t.putBoolean("own", own);
            var needed = AccessResolver.resolve(new AccessResolver.Input(k.id(), policy, d.immigration().revision(k.id()), pick.countryId(), me, List.of(),
                    d.immigration().agreements().activeAt(c.nowMillis()), d.immigration().restrictions().activeFor(k.id(), me, c.nowMillis()), c.nowMillis()));
            t.putString("access", needed.access().key());
            t.putBoolean("restricted", needed.denial() == io.github.alexpitcher.borderlink.core.policy.DenialReason.ENTRY_RESTRICTED);
            ListTag offers = new ListTag();
            for (AuthKind kind : AuthKind.values()) {
                Offer o = policy.offers().get(kind);
                if (o == null || !o.enabled() || kind == AuthKind.RESIDENCE) continue;
                CompoundTag e = new CompoundTag();
                e.putString("kind", kind.name());
                e.putInt("validity", o.validityDays()); e.putInt("stay", o.stayDays()); e.putInt("entries", o.entries());
                var no = ImmigrationService.applyCheck(d, me, pick.id(), k.id(), kind, c.nowTick(), c.nowMillis());
                e.putString("blocked", no == null ? "" : no.key());
                offers.add(e);
            }
            t.put("offers", offers);
        }
        ListTag held = new ListTag();
        d.immigration().authorizations().forHolder(me).stream().filter(x -> x.issuerCountryId().equals(k.id()))
                .sorted(Comparator.comparingLong(Authorization::issuedAt).reversed()).limit(20).forEach(x -> held.add(ImmigrationNbt.write(x)));
        t.put("held", held);
        return new Out(Kind.VIEW, t);
    }
}
