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
 * <p>The country-administration screens (policy, agreements, issued authorizations, restrictions). Travellers use {@link PassengerApi}.
 */
public final class ImmApi {

    public enum Kind { VIEW, PREVIEW, ACK }

    public record Out(Kind kind, CompoundTag body) {}

    /** @param kioskCountry the country a kiosk issues for (empty for the admin context) */
    public record Ctx(BorderLinkData data, Actor actor, long nowMillis, long nowTick, String kioskCountry, Function<UUID, Optional<String>> onlineName,
                      List<UUID> online, String dimension) {
        public Ctx { dimension = dimension == null ? "" : dimension; }
        public Ctx(BorderLinkData data, Actor actor, long nowMillis, long nowTick, String kioskCountry, Function<UUID, Optional<String>> onlineName,
                   List<UUID> online) {
            this(data, actor, nowMillis, nowTick, kioskCountry, onlineName, online, "");
        }
    }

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
        if (crossesDimension(c, op, a)) {
            return List.of(ack(new ImmigrationService.Result(false, "borderlink.dash.err.other_dimension", List.of(), null)));
        }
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
            case "blacklist" -> {
                int days = a.getInt("days");
                UUID passport = a.hasUUID("passport") ? a.getUUID("passport") : d.passports().all().stream().filter(p -> p.serial().equalsIgnoreCase(a.getString("serial").strip())).map(PassportRecord::id).findFirst().orElse(null);
                yield ImmigrationService.blacklist(d, who, country, passport, a.getString("reason"), days <= 0 ? 0 : c.nowMillis() + days * AccessResolver.DAY_MS, c.nowMillis());
            }
            case "unblacklist" -> ImmigrationService.unblacklist(d, who, a.getUUID("id"), c.nowMillis());
            case "decide_service" -> decideService(c, country, a);
            default -> new ImmigrationService.Result(false, "borderlink.imm.err.bad_request", List.of(), null);
        };
        List<Out> out = new ArrayList<>();
        out.add(ack(r));
        if (r.ok() || "borderlink.imm.err.stale_policy".equals(r.key()) || "borderlink.imm.err.stale_terms".equals(r.key())) out.add(view(c, country));
        return out;
    }

    private static ImmigrationService.Result decideService(Ctx c, String country, CompoundTag a) {
        io.github.alexpitcher.borderlink.core.service.ServiceApprovals.State to;
        try {
            to = io.github.alexpitcher.borderlink.core.service.ServiceApprovals.State.valueOf(a.getString("state"));
        } catch (IllegalArgumentException e) {
            return ImmigrationService.Result.fail("bad_request");
        }
        String service = a.getString("service");
        var r = ServiceApprovalService.decide(c.data(), c.actor(), service, country, to, a.getString("reason"), c.nowMillis());
        if (r.ok()) return ImmigrationService.Result.ok("service_" + to.name().toLowerCase(java.util.Locale.ROOT), service);
        return ImmigrationService.Result.fail(switch (r.failure()) {
            case UNAUTHORIZED -> "service_unauthorized";
            case NOT_FOUND -> "service_not_found";
            case BAD_TRANSITION -> "service_bad_transition";
            default -> "bad_request";
        }, service);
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

    private static boolean otherDimension(BorderLinkData d, String dim, String countryId) {
        return !dim.isEmpty() && countryId != null && !countryId.isEmpty()
                && d.definitions().country(countryId).isPresent() && !NetworkScope.inDimension(d, dim, countryId);
    }

    private static boolean crossesDimension(Ctx c, String op, CompoundTag a) {
        String dim = c.dimension();
        if (dim.isEmpty()) return false;
        var d = c.data();
        var who = c.actor();
        String country = a.getString("country");
        switch (op) {
            case "revoke" -> {
                var auth = d.immigration().authorizations().get(a.getUUID("id")).orElse(null);
                return auth != null && who.canAdminister(auth.issuerCountryId()) && otherDimension(d, dim, auth.issuerCountryId());
            }
            case "lift" -> {
                UUID id = a.getUUID("id");
                var res = d.immigration().restrictions().all().stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
                return res != null && who.canAdminister(res.countryId()) && otherDimension(d, dim, res.countryId());
            }
            case "unblacklist" -> {
                UUID id = a.getUUID("id");
                var bl = d.immigration().blacklist().all().stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
                return bl != null && who.canAdminister(bl.authorityCountryId()) && otherDimension(d, dim, bl.authorityCountryId());
            }
            default -> {
                if (!country.isEmpty() && who.canAdminister(country) && otherDimension(d, dim, country)) return true;
                if (op.equals("save_policy") && who.canAdminister(country)) {
                    ImmigrationPolicy p = ImmigrationNbt.readPolicy(a.getCompound("policy"));
                    for (var g : p.groups()) for (String m : g.members()) if (otherDimension(d, dim, m)) return true;
                    for (var r : p.rows()) if (r.subject().kind() == io.github.alexpitcher.borderlink.core.immigration.Subject.Kind.COUNTRY && otherDimension(d, dim, r.subject().id())) return true;
                    for (Offer o : p.offers().values()) for (String n : o.eligible()) if (otherDimension(d, dim, n)) return true;
                    for (String n : p.citizenship().listedOthers()) if (otherDimension(d, dim, n)) return true;
                }
                if ((op.equals("propose") || op.equals("revise") || op.equals("amend")) && who.canAdminister(country)) {
                    var terms = ImmigrationNbt.readTerms(a.getCompound("terms"));
                    for (String party : terms.parties()) if (otherDimension(d, dim, party)) return true;
                }
                return false;
            }
        }
    }

    /** What the admin screens show for one country (the first they may administer when none, or an unauthorised one, is asked for). */
    public static Out view(Ctx c, String requested) {
        var d = c.data();
        String dim = c.dimension();
        CompoundTag t = new CompoundTag();
        t.putLong("now", c.nowMillis());
        t.putBoolean("global", c.actor().authorized());
        TreeSet<String> mine = new TreeSet<>();
        for (Country k : d.definitions().countries().values()) {
            if (!dim.isEmpty() && !NetworkScope.inDimension(d, dim, k.id())) continue;
            if (c.actor().canAdminister(k.id())) mine.add(k.id());
        }
        ListTag all = new ListTag();
        for (Country k : d.definitions().countries().values().stream()
                .filter(k -> dim.isEmpty() || NetworkScope.inDimension(d, dim, k.id()))
                .sorted(Comparator.comparing(Country::displayName)).toList()) {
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
        for (Agreement x : imm.agreements().involving(country)) {
            if (!dim.isEmpty() && x.terms().parties().stream().anyMatch(p -> otherDimension(d, dim, p))) continue;
            ag.add(ImmigrationNbt.write(x));
        }
        t.put("agreements", ag);
        ListTag au = new ListTag();
        imm.authorizations().issuedBy(country).stream().sorted(Comparator.comparingLong(Authorization::issuedAt).reversed().thenComparing(Authorization::id)).limit(MAX_AUTHS)
                .forEach(x -> au.add(ImmigrationNbt.write(x)));
        t.put("authorizations", au);
        ListTag rs = new ListTag();
        imm.restrictions().all().stream().filter(x -> x.countryId().equals(country)).forEach(x -> rs.add(ImmigrationNbt.write(x)));
        t.put("restrictions", rs);
        ListTag bls = new ListTag();
        imm.blacklist().all().stream().filter(x -> x.authorityCountryId().equals(country)).forEach(x -> bls.add(ImmigrationNbt.write(x)));
        t.put("blacklist", bls);
        ListTag audit = new ListTag();
        for (var e : d.territory().audit().latestVisibleTo(200, c.actor().authorized(), c.actor().countries())) {
            if (!e.countries().contains(country) || audit.size() >= MAX_AUDIT) continue;
            CompoundTag x = new CompoundTag();
            x.putLong("at", e.epochMillisUtc()); x.putString("by", e.actorName()); x.putString("what", e.summary());
            audit.add(x);
        }
        t.put("audit", audit);
        ListTag services = new ListTag();
        for (var a : d.approvals().forCountry(country)) {
            CompoundTag v = new CompoundTag();
            v.putString("id", a.serviceId()); v.putString("state", a.state().name()); v.putString("requested_by", a.requestedBy());
            v.putLong("requested_at", a.requestedAt()); v.putString("decided_by", a.decidedBy()); v.putLong("decided_at", a.decidedAt()); v.putString("reason", a.reason());
            v.putString("others", d.approvals().forService(a.serviceId()).stream().filter(o -> !o.countryId().equals(country))
                    .map(o -> d.definitions().country(o.countryId()).map(Country::displayName).orElse(o.countryId()) + ": " + o.state().name().toLowerCase(java.util.Locale.ROOT))
                    .collect(java.util.stream.Collectors.joining(", ")));
            services.add(v);
        }
        t.put("services", services);
        // People that can be named for residence / restrictions: online players and holders of a passport in this network. Names come from the server.
        ListTag people = new ListTag();
        java.util.LinkedHashMap<UUID, String> known = new java.util.LinkedHashMap<>();
        for (UUID u : c.online()) c.onlineName().apply(u).ifPresent(n -> known.put(u, n));
        for (PassportRecord p : d.passports().all()) {
            if (!dim.isEmpty() && !d.passportsAcrossDimensions() && !NetworkScope.inDimension(d, dim, p.countryId())) continue;
            if (known.size() < MAX_PEOPLE) known.putIfAbsent(p.holderId(), p.holderName());
        }
        known.forEach((u, n) -> { CompoundTag p = new CompoundTag(); p.putUUID("id", u); p.putString("name", n); people.add(p); });
        t.put("people", people);
        return new Out(Kind.VIEW, t);
    }

    private static Out preview(Ctx c, CompoundTag a) {
        String country = a.getString("country");
        String nationality = a.getString("nationality");
        if (otherDimension(c.data(), c.dimension(), country)
                || (!c.data().passportsAcrossDimensions() && otherDimension(c.data(), c.dimension(), nationality))) {
            CompoundTag t = new CompoundTag();
            t.putBoolean("valid", false);
            return new Out(Kind.PREVIEW, t);
        }
        ImmigrationPolicy draft = ImmigrationNbt.readPolicy(a.getCompound("policy"));
        var held = Held.valueOf(a.getString("held"));
        var kind = AuthKind.valueOf(a.getString("kind"));
        var r = ImmigrationService.preview(c.data(), c.actor(), country, draft, nationality, held, kind, c.nowMillis());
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
}
