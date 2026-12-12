package io.github.alexpitcher.borderlink.persist;

import io.github.alexpitcher.borderlink.core.gate.DoorTarget;
import io.github.alexpitcher.borderlink.core.gate.GateMachine;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.CrossingRecord;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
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

    public static final int SCHEMA = 1;
    public static final int GATE_SCHEMA = 1;

    private DataNbt() {}

    public static final class UnsupportedSchemaException extends RuntimeException {
        public UnsupportedSchemaException(String message) { super(message); }
    }

    /** Result of reading the world data, including anything that had to be skipped. */
    public record Loaded(PassportRegistry passports, CrossingLog crossings, Definitions definitions, List<String> problems, int fromSchema) {}

    // ------------------------------------------------------------------ world data

    public static CompoundTag write(PassportRegistry passports, CrossingLog crossings, Definitions definitions) {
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
        return new Loaded(PassportRegistry.of(ps), CrossingLog.of(cs), defs, problems, schema);
    }

    /** Upgrade chain. Add a case per schema bump; each step must be pure and idempotent. */
    static CompoundTag migrate(CompoundTag root, int from) {
        // No migrations yet: schema 1 is the first release. Future: case 1 -> rewrite fields, then fall through.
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
                        requireString(t, "to"), readStrings(t, "eligible"), t.getBoolean("accessible"));
                checkpoints.put(c.id(), c);
            } catch (RuntimeException e) {
                problems.add("checkpoint #" + i + " skipped: " + e.getMessage());
            }
        }
        return new Definitions(countries, checkpoints);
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
