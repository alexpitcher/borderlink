package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.core.immigration.Agreement;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import io.github.alexpitcher.borderlink.core.immigration.Restriction;
import io.github.alexpitcher.borderlink.persist.ImmigrationNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What the server last sent an immigration screen, parsed once. Read-only: the screens decide nothing from it that the server does not re-check. */
public record ImmView(long now, boolean global, List<Country> countries, String country, long revision, ImmigrationPolicy policy, List<Version> history,
                      List<Agreement> agreements, List<Authorization> authorizations, List<Restriction> restrictions, List<AuditLine> audit,
                      Map<UUID, String> people, List<io.github.alexpitcher.borderlink.core.immigration.BlacklistedDocument> blacklist, List<Service> services) {

    public record Country(String id, String name, String demonym, String code, boolean mine) {}

    public record Version(long revision, long at, String by, ImmigrationPolicy policy) {}

    public record AuditLine(long at, String by, String what) {}

    /** An international service that asked this country for approval: {@code others} summarises the other countries' answers. */
    public record Service(String id, String state, String requestedBy, long requestedAt, String decidedBy, long decidedAt, String reason, String others) {}

    public boolean empty() { return country.isEmpty(); }

    public String nameOf(String id) {
        for (Country c : countries) if (c.id().equals(id)) return c.name();
        return id;
    }

    public List<Country> mine() { return countries.stream().filter(Country::mine).toList(); }

    public static ImmView parse(CompoundTag t) {
        List<Country> cs = new ArrayList<>();
        for (Tag x : t.getList("countries", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            cs.add(new Country(c.getString("id"), c.getString("name"), c.getString("demonym"), c.getString("code"), c.getBoolean("mine")));
        }
        String country = t.getString("country");
        if (country.isEmpty() || !t.contains("policy")) {
            return new ImmView(t.getLong("now"), t.getBoolean("global"), cs, "", 0, null, List.of(), List.of(), List.of(), List.of(), List.of(), Map.of(), List.of(), List.of());
        }
        List<Version> hist = new ArrayList<>();
        for (Tag x : t.getList("history", Tag.TAG_COMPOUND)) {
            CompoundTag h = (CompoundTag) x;
            hist.add(new Version(h.getLong("revision"), h.getLong("at"), h.getString("by"), ImmigrationNbt.readPolicy(h.getCompound("policy"))));
        }
        List<Agreement> ag = new ArrayList<>();
        for (Tag x : t.getList("agreements", Tag.TAG_COMPOUND)) ag.add(ImmigrationNbt.readAgreement((CompoundTag) x));
        List<Authorization> au = new ArrayList<>();
        for (Tag x : t.getList("authorizations", Tag.TAG_COMPOUND)) au.add(ImmigrationNbt.readAuthorization((CompoundTag) x));
        List<Restriction> rs = new ArrayList<>();
        for (Tag x : t.getList("restrictions", Tag.TAG_COMPOUND)) rs.add(ImmigrationNbt.readRestriction((CompoundTag) x));
        List<io.github.alexpitcher.borderlink.core.immigration.BlacklistedDocument> bl = new ArrayList<>();
        for (Tag x : t.getList("blacklist", Tag.TAG_COMPOUND)) bl.add(ImmigrationNbt.readBlacklisted((CompoundTag) x));
        List<AuditLine> audit = new ArrayList<>();
        for (Tag x : t.getList("audit", Tag.TAG_COMPOUND)) { CompoundTag a = (CompoundTag) x; audit.add(new AuditLine(a.getLong("at"), a.getString("by"), a.getString("what"))); }
        Map<UUID, String> people = new LinkedHashMap<>();
        ListTag pl = t.getList("people", Tag.TAG_COMPOUND);
        for (Tag x : pl) { CompoundTag p = (CompoundTag) x; people.put(p.getUUID("id"), p.getString("name")); }
        List<Service> services = new ArrayList<>();
        for (Tag x : t.getList("services", Tag.TAG_COMPOUND)) {
            CompoundTag v = (CompoundTag) x;
            services.add(new Service(v.getString("id"), v.getString("state"), v.getString("requested_by"), v.getLong("requested_at"), v.getString("decided_by"), v.getLong("decided_at"), v.getString("reason"), v.getString("others")));
        }
        return new ImmView(t.getLong("now"), t.getBoolean("global"), cs, country, t.getLong("revision"), ImmigrationNbt.readPolicy(t.getCompound("policy")), hist, ag, au, rs, audit, people, bl, services);
    }
}
