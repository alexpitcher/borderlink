package io.github.alexpitcher.borderlink.persist;

import io.github.alexpitcher.borderlink.core.immigration.Access;
import io.github.alexpitcher.borderlink.core.immigration.Agreement;
import io.github.alexpitcher.borderlink.core.immigration.AgreementRegistry;
import io.github.alexpitcher.borderlink.core.immigration.BlacklistRegistry;
import io.github.alexpitcher.borderlink.core.immigration.BlacklistedDocument;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.immigration.AuthorizationRegistry;
import io.github.alexpitcher.borderlink.core.immigration.Citizenship;
import io.github.alexpitcher.borderlink.core.immigration.Group;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationRegistry;
import io.github.alexpitcher.borderlink.core.immigration.Offer;
import io.github.alexpitcher.borderlink.core.immigration.Preset;
import io.github.alexpitcher.borderlink.core.immigration.Provision;
import io.github.alexpitcher.borderlink.core.immigration.ProvisionType;
import io.github.alexpitcher.borderlink.core.immigration.Restriction;
import io.github.alexpitcher.borderlink.core.immigration.RestrictionRegistry;
import io.github.alexpitcher.borderlink.core.immigration.Row;
import io.github.alexpitcher.borderlink.core.immigration.Rule;
import io.github.alexpitcher.borderlink.core.immigration.Subject;
import io.github.alexpitcher.borderlink.core.immigration.Terms;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * NBT form of the immigration state (part of {@link DataNbt} schema 4). Every record is read defensively: a damaged one is skipped
 * and reported, never fatal, exactly like the rest of the world data.
 */
public final class ImmigrationNbt {

    private ImmigrationNbt() {}

    // ------------------------------------------------------------------ write

    public static CompoundTag write(ImmigrationRegistry r) {
        CompoundTag root = new CompoundTag();
        ListTag policies = new ListTag();
        for (var e : r.allVersions().entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putString("country", e.getKey());
            ListTag vs = new ListTag();
            for (ImmigrationRegistry.Version v : e.getValue()) {
                CompoundTag t = new CompoundTag();
                t.putLong("revision", v.revision());
                t.putLong("at", v.atMillis());
                t.putString("by", v.byName());
                t.put("policy", write(v.policy()));
                vs.add(t);
            }
            c.put("versions", vs);
            policies.add(c);
        }
        root.put("policies", policies);
        ListTag ag = new ListTag();
        for (Agreement a : r.agreements().all()) ag.add(write(a));
        root.put("agreements", ag);
        ListTag au = new ListTag();
        for (Authorization a : r.authorizations().all()) au.add(write(a));
        root.put("authorizations", au);
        ListTag rs = new ListTag();
        for (Restriction x : r.restrictions().all()) rs.add(write(x));
        root.put("restrictions", rs);
        ListTag bl = new ListTag();
        for (BlacklistedDocument x : r.blacklist().all()) bl.add(write(x));
        root.put("blacklist", bl);
        return root;
    }

    public static CompoundTag write(ImmigrationPolicy p) {
        CompoundTag t = new CompoundTag();
        t.putString("preset", p.preset().name());
        t.putBoolean("document_required", p.documentRequired());
        t.putBoolean("own_nationals", p.ownNationalsAdmitted());
        t.putInt("min_validity_days", p.minValidityDays());
        t.putBoolean("residents_exempt", p.residentsExempt());
        ListTag gs = new ListTag();
        for (Group g : p.groups()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", g.id());
            c.putString("name", g.name());
            c.put("members", strings(g.members()));
            gs.add(c);
        }
        t.put("groups", gs);
        ListTag rows = new ListTag();
        for (Row row : p.rows()) {
            CompoundTag c = write(row.rule());
            c.putString("kind", row.subject().kind().name());
            c.putString("id", row.subject().id());
            rows.add(c);
        }
        t.put("rows", rows);
        t.put("fallback", write(p.fallback()));
        ListTag offers = new ListTag();
        for (var e : p.offers().entrySet()) {
            Offer o = e.getValue();
            CompoundTag c = new CompoundTag();
            c.putString("kind", e.getKey().name());
            c.putBoolean("enabled", o.enabled());
            c.putInt("validity_days", o.validityDays());
            c.putInt("stay_days", o.stayDays());
            c.putInt("entries", o.entries());
            c.put("eligible", strings(o.eligible()));
            offers.add(c);
        }
        t.put("offers", offers);
        CompoundTag cz = new CompoundTag();
        cz.putBoolean("residents_only", p.citizenship().residentsOnly());
        cz.putString("other", p.citizenship().otherNationality().name());
        cz.put("listed", strings(p.citizenship().listedOthers()));
        t.put("citizenship", cz);
        return t;
    }

    private static CompoundTag write(Rule r) {
        CompoundTag c = new CompoundTag();
        c.putString("access", r.access().name());
        c.putInt("stay_days", r.stayDays());
        c.putInt("transit_hours", r.transitHours());
        return c;
    }

    public static CompoundTag write(Terms t) {
        CompoundTag c = new CompoundTag();
        c.putString("name", t.name());
        c.put("parties", strings(t.parties()));
        ListTag ps = new ListTag();
        for (Provision p : t.provisions()) {
            CompoundTag x = new CompoundTag();
            x.putString("type", p.type().name());
            x.putString("granter", p.granter());
            x.putString("beneficiary", p.beneficiary());
            x.putInt("stay_days", p.stayDays());
            x.putInt("transit_hours", p.transitHours());
            ListTag kinds = new ListTag();
            for (AuthKind k : p.kinds()) kinds.add(StringTag.valueOf(k.name()));
            x.put("kinds", kinds);
            ps.add(x);
        }
        c.put("provisions", ps);
        c.putLong("from", t.effectiveFrom());
        c.putLong("to", t.expiresAt());
        return c;
    }

    public static CompoundTag write(Agreement a) {
        CompoundTag c = new CompoundTag();
        c.putUUID("id", a.id());
        c.put("terms", write(a.terms()));
        c.putInt("revision", a.revision());
        c.put("accepted", strings(a.accepted()));
        c.putString("state", a.state().name());
        c.putLong("created", a.createdAt());
        c.putString("proposer_country", a.proposerCountry());
        c.putString("proposer", a.proposerName());
        c.putLong("ended_at", a.endedAt());
        c.putString("ended_by", a.endedBy());
        c.putString("end_reason", a.endReason());
        if (a.amendment() != null) {
            CompoundTag m = new CompoundTag();
            m.put("terms", write(a.amendment().terms()));
            m.put("accepted", strings(a.amendment().accepted()));
            m.putString("proposer_country", a.amendment().proposerCountry());
            m.putString("proposer", a.amendment().proposerName());
            m.putLong("at", a.amendment().at());
            c.put("amendment", m);
        }
        return c;
    }

    public static CompoundTag write(Authorization a) {
        CompoundTag c = new CompoundTag();
        c.putUUID("id", a.id());
        c.putString("kind", a.kind().name());
        c.putString("issuer", a.issuerCountryId());
        c.putUUID("holder", a.holderId());
        c.putString("holder_name", a.holderName());
        c.putString("nationality", a.nationalityId());
        c.putLong("issued", a.issuedAt());
        c.putLong("from", a.validFrom());
        c.putLong("until", a.validUntil());
        c.putInt("stay_days", a.stayDays());
        c.putInt("entries", a.entries());
        c.putInt("used", a.used());
        ListTag tx = new ListTag();
        for (UUID u : a.consumedTx()) { CompoundTag t = new CompoundTag(); t.putUUID("tx", u); tx.add(t); }
        c.put("consumed", tx);
        c.putLong("revoked_at", a.revokedAt());
        c.putString("revoked_by", a.revokedBy());
        c.putString("revoked_reason", a.revokedReason());
        c.putLong("policy_revision", a.policyRevision());
        return c;
    }

    public static CompoundTag write(Restriction r) {
        CompoundTag c = new CompoundTag();
        c.putUUID("id", r.id());
        c.putString("country", r.countryId());
        c.putUUID("holder", r.holderId());
        c.putString("holder_name", r.holderName());
        c.putString("reason", r.reason());
        c.putLong("created", r.createdAt());
        c.putLong("until", r.untilMillis());
        c.putString("created_by", r.createdBy());
        c.putLong("lifted_at", r.liftedAt());
        c.putString("lifted_by", r.liftedBy());
        return c;
    }

    // ------------------------------------------------------------------ read

    public static ImmigrationRegistry read(CompoundTag root, List<String> problems) {
        Map<String, List<ImmigrationRegistry.Version>> versions = new LinkedHashMap<>();
        ListTag policies = root.getList("policies", Tag.TAG_COMPOUND);
        for (int i = 0; i < policies.size(); i++) {
            CompoundTag c = policies.getCompound(i);
            String country = c.getString("country");
            List<ImmigrationRegistry.Version> list = new ArrayList<>();
            ListTag vs = c.getList("versions", Tag.TAG_COMPOUND);
            for (int j = 0; j < vs.size(); j++) {
                try {
                    CompoundTag t = vs.getCompound(j);
                    list.add(new ImmigrationRegistry.Version(t.getLong("revision"), readPolicy(t.getCompound("policy")), t.getLong("at"), t.getString("by")));
                } catch (RuntimeException e) {
                    problems.add("immigration policy " + country + " revision #" + j + " skipped: " + e.getMessage());
                }
            }
            if (!list.isEmpty()) versions.put(country, list);
        }
        List<Agreement> agreements = new ArrayList<>();
        ListTag ag = root.getList("agreements", Tag.TAG_COMPOUND);
        for (int i = 0; i < ag.size(); i++) {
            try { agreements.add(readAgreement(ag.getCompound(i))); } catch (RuntimeException e) { problems.add("agreement #" + i + " skipped: " + e.getMessage()); }
        }
        List<Authorization> auths = new ArrayList<>();
        ListTag au = root.getList("authorizations", Tag.TAG_COMPOUND);
        for (int i = 0; i < au.size(); i++) {
            try { auths.add(readAuthorization(au.getCompound(i))); } catch (RuntimeException e) { problems.add("authorization #" + i + " skipped: " + e.getMessage()); }
        }
        List<Restriction> rs = new ArrayList<>();
        ListTag rl = root.getList("restrictions", Tag.TAG_COMPOUND);
        for (int i = 0; i < rl.size(); i++) {
            try { rs.add(readRestriction(rl.getCompound(i))); } catch (RuntimeException e) { problems.add("restriction #" + i + " skipped: " + e.getMessage()); }
        }
        List<BlacklistedDocument> bls = new ArrayList<>();
        ListTag bll = root.getList("blacklist", Tag.TAG_COMPOUND);   // absent in older saves: an empty blacklist
        for (int i = 0; i < bll.size(); i++) {
            try { bls.add(readBlacklisted(bll.getCompound(i))); } catch (RuntimeException e) { problems.add("blacklisted document #" + i + " skipped: " + e.getMessage()); }
        }
        return ImmigrationRegistry.restored(versions, AgreementRegistry.of(agreements), AuthorizationRegistry.of(auths), RestrictionRegistry.of(rs), BlacklistRegistry.of(bls));
    }

    public static ImmigrationPolicy readPolicy(CompoundTag t) {
        List<Group> groups = new ArrayList<>();
        for (Tag g : t.getList("groups", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) g;
            groups.add(new Group(c.getString("id"), c.getString("name"), readStrings(c.getList("members", Tag.TAG_STRING))));
        }
        List<Row> rows = new ArrayList<>();
        for (Tag g : t.getList("rows", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) g;
            rows.add(new Row(new Subject(Subject.Kind.valueOf(c.getString("kind")), c.getString("id")), readRule(c)));
        }
        EnumMap<AuthKind, Offer> offers = new EnumMap<>(AuthKind.class);
        for (Tag g : t.getList("offers", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) g;
            offers.put(AuthKind.valueOf(c.getString("kind")), new Offer(c.getBoolean("enabled"), c.getInt("validity_days"), c.getInt("stay_days"),
                    c.getInt("entries"), readStrings(c.getList("eligible", Tag.TAG_STRING))));
        }
        CompoundTag cz = t.getCompound("citizenship");
        Citizenship citizenship = new Citizenship(cz.getBoolean("residents_only"), Citizenship.Other.valueOf(cz.getString("other")), readStrings(cz.getList("listed", Tag.TAG_STRING)));
        return new ImmigrationPolicy(Preset.valueOf(t.getString("preset")), t.getBoolean("document_required"), t.getBoolean("own_nationals"),
                t.getInt("min_validity_days"), groups, rows, readRule(t.getCompound("fallback")), offers, t.getBoolean("residents_exempt"), citizenship);
    }

    private static Rule readRule(CompoundTag c) {
        return new Rule(Access.valueOf(c.getString("access")), c.getInt("stay_days"), c.getInt("transit_hours"));
    }

    public static Terms readTerms(CompoundTag c) {
        List<Provision> ps = new ArrayList<>();
        for (Tag g : c.getList("provisions", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) g;
            Set<AuthKind> kinds = new LinkedHashSet<>();
            for (Tag k : x.getList("kinds", Tag.TAG_STRING)) kinds.add(AuthKind.valueOf(k.getAsString()));
            ps.add(new Provision(ProvisionType.valueOf(x.getString("type")), x.getString("granter"), x.getString("beneficiary"),
                    x.getInt("stay_days"), x.getInt("transit_hours"), kinds));
        }
        return new Terms(c.getString("name"), readStrings(c.getList("parties", Tag.TAG_STRING)), ps, c.getLong("from"), c.getLong("to"));
    }

    public static Agreement readAgreement(CompoundTag c) {
        Agreement.Amendment am = null;
        if (c.contains("amendment", Tag.TAG_COMPOUND)) {
            CompoundTag m = c.getCompound("amendment");
            am = new Agreement.Amendment(readTerms(m.getCompound("terms")), readStrings(m.getList("accepted", Tag.TAG_STRING)),
                    m.getString("proposer_country"), m.getString("proposer"), m.getLong("at"));
        }
        return new Agreement(c.getUUID("id"), readTerms(c.getCompound("terms")), c.getInt("revision"), readStrings(c.getList("accepted", Tag.TAG_STRING)),
                Agreement.State.valueOf(c.getString("state")), c.getLong("created"), c.getString("proposer_country"), c.getString("proposer"),
                c.getLong("ended_at"), c.getString("ended_by"), c.getString("end_reason"), am);
    }

    public static Authorization readAuthorization(CompoundTag c) {
        List<UUID> tx = new ArrayList<>();
        for (Tag t : c.getList("consumed", Tag.TAG_COMPOUND)) tx.add(((CompoundTag) t).getUUID("tx"));
        return new Authorization(c.getUUID("id"), AuthKind.valueOf(c.getString("kind")), c.getString("issuer"), c.getUUID("holder"),
                c.getString("holder_name"), c.getString("nationality"), c.getLong("issued"), c.getLong("from"), c.getLong("until"),
                c.getInt("stay_days"), c.getInt("entries"), c.getInt("used"), tx, c.getLong("revoked_at"), c.getString("revoked_by"),
                c.getString("revoked_reason"), c.getLong("policy_revision"));
    }

    public static CompoundTag write(BlacklistedDocument b) {
        CompoundTag c = new CompoundTag();
        c.putUUID("id", b.id());
        c.putString("authority", b.authorityCountryId());
        c.putUUID("passport", b.passportId());
        c.putString("serial", b.passportSerial());
        c.putString("holder_name", b.holderName());
        c.putString("reason", b.reason());
        c.putLong("created", b.createdAt());
        c.putLong("until", b.untilMillis());
        c.putString("created_by", b.createdBy());
        c.putLong("lifted_at", b.liftedAt());
        c.putString("lifted_by", b.liftedBy());
        return c;
    }

    public static BlacklistedDocument readBlacklisted(CompoundTag c) {
        return new BlacklistedDocument(c.getUUID("id"), c.getString("authority"), c.getUUID("passport"), c.getString("serial"), c.getString("holder_name"),
                c.getString("reason"), c.getLong("created"), c.getLong("until"), c.getString("created_by"), c.getLong("lifted_at"), c.getString("lifted_by"));
    }

    public static Restriction readRestriction(CompoundTag c) {
        return new Restriction(c.getUUID("id"), c.getString("country"), c.getUUID("holder"), c.getString("holder_name"), c.getString("reason"),
                c.getLong("created"), c.getLong("until"), c.getString("created_by"), c.getLong("lifted_at"), c.getString("lifted_by"));
    }

    private static ListTag strings(Iterable<String> values) {
        ListTag l = new ListTag();
        for (String s : values) l.add(StringTag.valueOf(s));
        return l;
    }

    private static Set<String> readStrings(ListTag l) {
        Set<String> out = new LinkedHashSet<>();
        for (Tag t : l) out.add(t.getAsString());
        return out;
    }
}
