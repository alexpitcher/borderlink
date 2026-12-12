package io.github.alexpitcher.borderlink.persist;

import io.github.alexpitcher.borderlink.core.gate.DoorTarget;
import io.github.alexpitcher.borderlink.core.gate.GateMachine;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.CrossingRecord;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.github.alexpitcher.borderlink.core.territory.AuditLog;
import io.github.alexpitcher.borderlink.core.territory.CountryAdmins;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.core.territory.EquipmentRegistry;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.core.territory.Region;
import io.github.alexpitcher.borderlink.core.territory.TerritoryRegistry;
import io.github.alexpitcher.borderlink.core.territory.TerritoryState;
import io.github.alexpitcher.borderlink.core.registry.CrossingLog;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.List;

/**
 * NBT (de)serialisation of BorderLink state, with an explicit schema version.
 *
 * <h2>Schema policy</h2>
 * <ul>
 *   <li>{@code schema} is stored in every root. Reading an <em>older</em> schema runs the migration chain in
 *       {@link #migrate}; reading a <em>newer</em> one throws {@link UnsupportedSchemaException} so the server
 *       refuses to start rather than silently dropping data it does not understand.</li>
 *   <li>Unknown keys are ignored on read (forward-compatible additions do not need a version bump); removed or
 *       re-typed keys do.</li>
 *   <li>Every field is read defensively: a damaged single record is skipped and reported, never fatal.</li>
 * </ul>
 */
public final class DataNbt {

    public static final int SCHEMA = 2;
    public static final int GATE_SCHEMA = 1;

    private DataNbt() {}

    public static final class UnsupportedSchemaException extends RuntimeException {
        public UnsupportedSchemaException(String message) { super(message); }
    }

    /** Result of reading the world data, including anything that had to be skipped. */
    public record Loaded(PassportRegistry passports, CrossingLog crossings, Definitions definitions, TerritoryState territory,
                         List<String> problems, int fromSchema) {}

    // ------------------------------------------------------------------ world data

    public static CompoundTag write(PassportRegistry passports, CrossingLog crossings, Definitions definitions) {
        return write(passports, crossings, definitions, new TerritoryState());
    }

    public static CompoundTag write(PassportRegistry passports, CrossingLog crossings, Definitions definitions, TerritoryState territory) {
        CompoundTag root = new CompoundTag();
        root.putInt("schema", SCHEMA);
        root.put("countries", writeCountries(definitions));
        root.put("checkpoints", writeCheckpoints(definitions));
        ListTag ps = new ListTag();
        for (PassportRecord p : passports.all()) ps.add(write(p));
        root.put("passports", ps);
        ListTag cs = new ListTag();
        for (CrossingRecord c : crossings.all()) cs.add(write(c));
        root.put("crossings", cs);
        root.put("territory", writeTerritory(territory));
        return root;
    }

    public static Loaded read(CompoundTag root) {
        int schema = root.contains("schema", Tag.TAG_INT) ? root.getInt("schema") : 1;
        if (schema > SCHEMA) {
            throw new UnsupportedSchemaException("BorderLink data uses schema " + schema + " but this build only understands up to "
                    + SCHEMA + ". Refusing to load so nothing is lost; update the mod or restore a backup.");
        }
        root = migrate(root, schema);
        List<String> problems = new ArrayList<>();
        List<PassportRecord> ps = new ArrayList<>();
        ListTag pl = root.getList("passports", Tag.TAG_COMPOUND);
        for (int i = 0; i < pl.size(); i++) {
            try {
                ps.add(readPassport(pl.getCompound(i)));
            } catch (RuntimeException e) {
                problems.add("passport #" + i + " skipped: " + e.getMessage());
            }
        }
        List<CrossingRecord> cs = new ArrayList<>();
        ListTag cl = root.getList("crossings", Tag.TAG_COMPOUND);
        for (int i = 0; i < cl.size(); i++) {
            try {
                cs.add(readCrossing(cl.getCompound(i)));
            } catch (RuntimeException e) {
                problems.add("crossing #" + i + " skipped: " + e.getMessage());
            }
        }
        Definitions defs = readDefinitions(root, problems);
        TerritoryState territory = readTerritory(root.getCompound("territory"), problems);
        return new Loaded(PassportRegistry.of(ps), CrossingLog.of(cs), defs, territory, problems, schema);
    }

    /** Upgrade chain. Add a case per schema bump; each step must be pure and idempotent. */
    static CompoundTag migrate(CompoundTag root, int from) {
        // 1 -> 2: adds "territory" (map, equipment identities, audit) and country colour/languages/flag. Every new field is
        // optional on read (absent = empty territory / default look), so the step needs no rewriting. Kept explicit so the
        // next bump has an obvious place to go and so the version stamp is rewritten on the next save.
        return root;
    }

    private static CompoundTag write(PassportRecord p) {
        CompoundTag t = new CompoundTag();
        t.put("id", NbtUtils.createUUID(p.id()));
        t.putString("serial", p.serial());
        t.put("holder", NbtUtils.createUUID(p.holderId()));
        t.putString("holder_name", p.holderName());
        t.putString("country", p.countryId());
        t.putLong("issued", p.issuedAtTick());
        t.putLong("expires", p.expiresAtTick());
        t.putString("status", p.status().name());
        t.putLong("status_changed", p.statusChangedAtTick());
        t.putString("note", p.statusNote());
        return t;
    }

    private static PassportRecord readPassport(CompoundTag t) {
        return new PassportRecord(
                NbtUtils.loadUUID(require(t, "id")), t.getString("serial"),
                NbtUtils.loadUUID(require(t, "holder")), t.getString("holder_name"),
                requireString(t, "country"), t.getLong("issued"), t.getLong("expires"),
                PassportStatus.valueOf(requireString(t, "status")), t.getLong("status_changed"), t.getString("note"));
    }

    private static CompoundTag write(CrossingRecord c) {
        CompoundTag t = new CompoundTag();
        t.put("tx", NbtUtils.createUUID(c.txId()));
        t.put("passport", NbtUtils.createUUID(c.passportId()));
        t.put("holder", NbtUtils.createUUID(c.holderId()));
        t.putString("checkpoint", c.checkpointId());
        t.putString("from", c.fromCountryId());
        t.putString("to", c.toCountryId());
        t.putLong("tick", c.gameTick());
        return t;
    }

    private static CrossingRecord readCrossing(CompoundTag t) {
        return new CrossingRecord(NbtUtils.loadUUID(require(t, "tx")), NbtUtils.loadUUID(require(t, "passport")),
                NbtUtils.loadUUID(require(t, "holder")), requireString(t, "checkpoint"),
                requireString(t, "from"), requireString(t, "to"), t.getLong("tick"));
    }


    // ------------------------------------------------------------------ definitions

    private static ListTag strings(Set<String> values) {
        ListTag l = new ListTag();
        for (String v : new java.util.TreeSet<>(values)) l.add(StringTag.valueOf(v));
        return l;
    }

    private static Set<String> readStrings(CompoundTag t, String key) {
        Set<String> out = new LinkedHashSet<>();
        ListTag l = t.getList(key, Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
        return out;
    }

    public static ListTag writeCountries(Definitions d) {
        ListTag list = new ListTag();
        for (Country c : d.countries().values()) {
            CompoundTag t = new CompoundTag();
            t.putString("id", c.id());
            t.putString("display_name", c.displayName());
            t.putString("demonym", c.demonym());
            t.putString("code", c.code());
            t.putInt("validity_days", c.passportValidityDays());
            t.putBoolean("self_service", c.selfServiceIssuance());
            t.putString("mode", c.entry().mode().name());
            t.put("visa_free_from", strings(c.entry().visaFreeFrom()));
            t.putBoolean("allow_own_nationals", c.entry().allowOwnNationals());
            t.putInt("min_validity_days", c.entry().minValidityDays());
            t.putInt("colour", c.colour());
            ListTag langs = new ListTag();
            for (String l : c.languages()) langs.add(StringTag.valueOf(l));   // an ordered list: display order matters
            t.put("languages", langs);
            t.putString("flag_pattern", c.flag().pattern().name());
            t.putIntArray("flag_colours", c.flag().colours().stream().mapToInt(Integer::intValue).toArray());
            list.add(t);
        }
        return list;
    }

    public static ListTag writeCheckpoints(Definitions d) {
        ListTag list = new ListTag();
        for (Checkpoint c : d.checkpoints().values()) {
            CompoundTag t = new CompoundTag();
            t.putString("id", c.id());
            t.putString("display_name", c.displayName());
            t.putString("from", c.fromCountryId());
            t.putString("to", c.toCountryId());
            t.putString("authority", c.authorityCountryId());
            t.put("eligible", strings(c.eligibleNationalities()));
            t.putBoolean("accessible", c.accessible());
            list.add(t);
        }
        return list;
    }

    /** Defensive: a damaged entry is skipped and reported; checkpoints that reference a missing country are kept (they just refuse). */
    public static Definitions readDefinitions(CompoundTag root, List<String> problems) {
        Map<String, Country> countries = new HashMap<>();
        ListTag cl = root.getList("countries", Tag.TAG_COMPOUND);
        for (int i = 0; i < cl.size(); i++) {
            CompoundTag t = cl.getCompound(i);
            try {
                Country c = new Country(requireString(t, "id"), requireString(t, "display_name"), requireString(t, "demonym"),
                        requireString(t, "code"), t.getInt("validity_days"), t.getBoolean("self_service"),
                        new EntryPolicy(EntryPolicy.Mode.valueOf(requireString(t, "mode")), readStrings(t, "visa_free_from"),
                                t.getBoolean("allow_own_nationals"), t.getInt("min_validity_days")));
                c = withLook(c, t);
                countries.put(c.id(), c);
            } catch (RuntimeException e) {
                problems.add("country #" + i + " skipped: " + e.getMessage());
            }
        }
        Map<String, Checkpoint> checkpoints = new HashMap<>();
        ListTag pl = root.getList("checkpoints", Tag.TAG_COMPOUND);
        for (int i = 0; i < pl.size(); i++) {
            CompoundTag t = pl.getCompound(i);
            try {
                Checkpoint c = new Checkpoint(requireString(t, "id"), requireString(t, "display_name"), requireString(t, "from"),
                        requireString(t, "to"), t.getString("authority"), readStrings(t, "eligible"), t.getBoolean("accessible"));
                checkpoints.put(c.id(), c);
            } catch (RuntimeException e) {
                problems.add("checkpoint #" + i + " skipped: " + e.getMessage());
            }
        }
        return new Definitions(countries, checkpoints);
    }

    /** Colour, languages and flag were added in schema 2; older countries keep the defaults. */
    private static Country withLook(Country c, CompoundTag t) {
        if (!t.contains("colour", Tag.TAG_INT)) return c;
        List<String> languages = new ArrayList<>();
        ListTag ll = t.getList("languages", Tag.TAG_STRING);
        for (int i = 0; i < ll.size(); i++) languages.add(ll.getString(i));
        if (languages.isEmpty()) languages.add("en");
        Flag flag = Flag.solid(t.getInt("colour"));
        if (t.contains("flag_colours", Tag.TAG_INT_ARRAY) && t.getIntArray("flag_colours").length > 0) {
            List<Integer> cols = new ArrayList<>();
            for (int v : t.getIntArray("flag_colours")) cols.add(v);
            flag = new Flag(Flag.Pattern.valueOf(t.getString("flag_pattern")), cols);
        }
        return new Country(c.id(), c.displayName(), c.demonym(), c.code(), c.passportValidityDays(), c.selfServiceIssuance(),
                c.entry(), t.getInt("colour"), languages, flag);
    }

    // ------------------------------------------------------------------ territory (schema 2)

    static CompoundTag writeTerritory(TerritoryState ts) {
        CompoundTag t = new CompoundTag();
        t.putLong("revision", ts.map().revision());
        t.putInt("next_seq", ts.map().nextSeq());
        ListTag regions = new ListTag();
        for (Region r : ts.map().regions()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", r.id());
            c.putString("country", r.countryId());
            c.putString("dimension", r.dimension());
            c.putInt("min_x", r.rect().minX());
            c.putInt("min_z", r.rect().minZ());
            c.putInt("max_x", r.rect().maxX());
            c.putInt("max_z", r.rect().maxZ());
            regions.add(c);
        }
        t.put("regions", regions);
        ListTag equipment = new ListTag();
        for (Equipment e : ts.equipment().all()) {
            CompoundTag c = new CompoundTag();
            c.put("id", NbtUtils.createUUID(e.id()));
            c.putString("type", e.type());   // namespaced id; unknown types (removed addon) are kept as-is
            c.putString("dimension", e.dimension());
            c.putInt("x", e.x());
            c.putInt("y", e.y());
            c.putInt("z", e.z());
            c.putInt("entry_x", e.entryX());
            c.putInt("entry_z", e.entryZ());
            c.putInt("exit_x", e.exitX());
            c.putInt("exit_z", e.exitZ());
            GateSetting gs = e.setting();
            if (gs.isSet()) {
                c.putString("direction", gs.direction().name());
                c.putString("foreign", gs.foreign());
                if (!gs.authority().isEmpty()) c.putString("authority", gs.authority());
            }
            if (gs.lane() != LaneMode.ALL) c.putString("lane", gs.lane().name());
            equipment.add(c);
        }
        t.put("equipment", equipment);
        ListTag audit = new ListTag();
        for (AuditLog.Entry a : ts.audit().all()) {
            CompoundTag c = new CompoundTag();
            c.putLong("at", a.epochMillisUtc());
            c.put("actor", NbtUtils.createUUID(a.actor()));
            c.putString("actor_name", a.actorName());
            c.putString("summary", a.summary());
            if (!a.countries().isEmpty()) {
                ListTag cs = new ListTag();
                for (String id : a.countries().stream().sorted().toList()) cs.add(net.minecraft.nbt.StringTag.valueOf(id));
                c.put("countries", cs);
            }
            audit.add(c);
        }
        t.put("audit", audit);
        ListTag admins = new ListTag();
        for (String country : ts.admins().countries()) {
            for (CountryAdmins.Admin a : ts.admins().of(country)) {
                CompoundTag c = new CompoundTag();
                c.putString("country", country);
                c.put("player", NbtUtils.createUUID(a.id()));
                c.putString("name", a.name());
                admins.add(c);
            }
        }
        t.put("admins", admins);
        return t;
    }

    /** Defensive like everything else here: a damaged record is skipped and reported, never fatal. */
    static TerritoryState readTerritory(CompoundTag t, List<String> problems) {
        List<Region> regions = new ArrayList<>();
        ListTag rl = t.getList("regions", Tag.TAG_COMPOUND);
        for (int i = 0; i < rl.size(); i++) {
            CompoundTag c = rl.getCompound(i);
            try {
                regions.add(new Region(requireString(c, "id"), requireString(c, "country"), requireString(c, "dimension"),
                        new Rect(c.getInt("min_x"), c.getInt("min_z"), c.getInt("max_x"), c.getInt("max_z"))));
            } catch (RuntimeException e) {
                problems.add("region #" + i + " skipped: " + e.getMessage());
            }
        }
        TerritoryRegistry map = new TerritoryRegistry(t.getLong("revision"), t.getInt("next_seq"), regions);
        EquipmentRegistry equipment = new EquipmentRegistry();
        ListTag el = t.getList("equipment", Tag.TAG_COMPOUND);
        for (int i = 0; i < el.size(); i++) {
            CompoundTag c = el.getCompound(i);
            try {
                GateSetting setting = new GateSetting(c.contains("direction") ? Direction.valueOf(c.getString("direction")) : null,
                        c.getString("foreign"), c.getString("authority"), c.contains("lane") ? LaneMode.valueOf(c.getString("lane")) : LaneMode.ALL);
                equipment.restore(new Equipment(NbtUtils.loadUUID(require(c, "id")), requireString(c, "type"),
                        requireString(c, "dimension"), c.getInt("x"), c.getInt("y"), c.getInt("z"), setting,
                        c.contains("entry_x") ? c.getInt("entry_x") : c.getInt("x"), c.contains("entry_z") ? c.getInt("entry_z") : c.getInt("z"),
                        c.contains("exit_x") ? c.getInt("exit_x") : c.getInt("x"), c.contains("exit_z") ? c.getInt("exit_z") : c.getInt("z")));
            } catch (RuntimeException e) {
                problems.add("equipment #" + i + " skipped: " + e.getMessage());
            }
        }
        AuditLog audit = new AuditLog();
        ListTag al = t.getList("audit", Tag.TAG_COMPOUND);
        for (int i = 0; i < al.size(); i++) {
            CompoundTag c = al.getCompound(i);
            try {
                java.util.Set<String> scope = new java.util.HashSet<>();
                for (Tag s : c.getList("countries", Tag.TAG_STRING)) scope.add(s.getAsString());       // absent in older files: server-wide
                audit.restore(new AuditLog.Entry(c.getLong("at"), NbtUtils.loadUUID(require(c, "actor")), c.getString("actor_name"), c.getString("summary"), scope));
            } catch (RuntimeException e) {
                problems.add("audit entry #" + i + " skipped: " + e.getMessage());
            }
        }
        CountryAdmins admins = new CountryAdmins();
        ListTag adl = t.getList("admins", Tag.TAG_COMPOUND);
        for (int i = 0; i < adl.size(); i++) {
            CompoundTag c = adl.getCompound(i);
            try {
                admins.restoreAdd(requireString(c, "country"), NbtUtils.loadUUID(require(c, "player")), c.getString("name"));
            } catch (RuntimeException e) {
                problems.add("administrator #" + i + " skipped: " + e.getMessage());
            }
        }
        return new TerritoryState(map, equipment, audit, admins);
    }

    private static Tag require(CompoundTag t, String key) {
        Tag v = t.get(key);
        if (v == null) throw new IllegalArgumentException("missing '" + key + "'");
        return v;
    }

    private static String requireString(CompoundTag t, String key) {
        if (!t.contains(key, Tag.TAG_STRING) || t.getString(key).isEmpty()) throw new IllegalArgumentException("missing '" + key + "'");
        return t.getString(key);
    }

    // ------------------------------------------------------------------ gate block-entity state

    public static CompoundTag write(GateMachine.Snapshot s) {
        CompoundTag t = new CompoundTag();
        t.putInt("schema", GATE_SCHEMA);
        t.putString("phase", s.phase().name());
        t.putLong("since", s.phaseSince());
        t.putLong("deadline", s.deadline());
        if (s.txId() != null) t.put("tx", NbtUtils.createUUID(s.txId()));
        if (s.playerId() != null) t.put("player", NbtUtils.createUUID(s.playerId()));
        if (s.passportId() != null) t.put("passport", NbtUtils.createUUID(s.passportId()));
        t.putBoolean("tx_active", s.txActive());
        t.putBoolean("approved", s.approved());
        t.putBoolean("crossed", s.crossingRecorded());
        t.putString("status", s.statusKey());
        ListTag args = new ListTag();
        for (String a : s.statusArgs()) args.add(StringTag.valueOf(a));
        t.put("status_args", args);
        t.putString("entry_target", s.entryTarget().name());
        t.putString("exit_target", s.exitTarget().name());
        t.putLong("hold_until", s.holdUntil());
        return t;
    }

    /**
     * Read a persisted gate. Anything unreadable yields an IDLE snapshot: the safe default, because
     * {@link GateMachine#recover} and the adapter's door reconciliation then rescue any occupant.
     */
    public static GateMachine.Snapshot readGate(CompoundTag t, long nowTick) {
        try {
            if (t.getInt("schema") > GATE_SCHEMA) throw new IllegalArgumentException("newer gate schema");
            List<String> args = new ArrayList<>();
            ListTag al = t.getList("status_args", Tag.TAG_STRING);
            for (int i = 0; i < al.size(); i++) args.add(al.getString(i));
            return new GateMachine.Snapshot(
                    GatePhase.valueOf(t.getString("phase")), t.getLong("since"), t.getLong("deadline"),
                    t.contains("tx") ? NbtUtils.loadUUID(t.get("tx")) : null,
                    t.contains("player") ? NbtUtils.loadUUID(t.get("player")) : null,
                    t.contains("passport") ? NbtUtils.loadUUID(t.get("passport")) : null,
                    t.getBoolean("tx_active"), t.getBoolean("approved"), t.getBoolean("crossed"),
                    t.getString("status"), args,
                    DoorTarget.valueOf(t.getString("entry_target")), DoorTarget.valueOf(t.getString("exit_target")),
                    t.getLong("hold_until"));
        } catch (RuntimeException e) {
            return idle(nowTick);
        }
    }

    public static GateMachine.Snapshot idle(long nowTick) {
        return new GateMachine.Snapshot(GatePhase.IDLE, nowTick, 0, null, null, null, false, false, false,
                io.github.alexpitcher.borderlink.core.gate.Status.READY, List.of(), DoorTarget.CLOSED, DoorTarget.CLOSED, 0);
    }
}
