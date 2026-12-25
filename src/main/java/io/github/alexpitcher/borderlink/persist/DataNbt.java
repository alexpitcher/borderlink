package io.github.alexpitcher.borderlink.persist;

import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationRegistry;
import io.github.alexpitcher.borderlink.core.border.BorderLedger;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.model.Clearance;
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
import io.github.alexpitcher.borderlink.core.territory.FacilityRegistry;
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
import java.util.UUID;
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

    public static final int SCHEMA = 6;
    public static final int GATE_SCHEMA = 1;

    private DataNbt() {}

    public static final class UnsupportedSchemaException extends RuntimeException {
        public UnsupportedSchemaException(String message) { super(message); }
    }

    /** Result of reading the world data, including anything that had to be skipped. */
    public record Loaded(PassportRegistry passports, CrossingLog crossings, Definitions definitions, TerritoryState territory,
                         BorderLedger ledger, BmsState bms, ImmigrationRegistry immigration, List<String> problems, int fromSchema) {}

    // ------------------------------------------------------------------ world data

    public static CompoundTag write(PassportRegistry passports, CrossingLog crossings, Definitions definitions) {
        return write(passports, crossings, definitions, new TerritoryState());
    }

    public static CompoundTag write(PassportRegistry passports, CrossingLog crossings, Definitions definitions, TerritoryState territory) {
        return write(passports, crossings, definitions, territory, new BorderLedger(), new BmsState());
    }

    public static CompoundTag write(PassportRegistry passports, CrossingLog crossings, Definitions definitions, TerritoryState territory,
                                    BorderLedger ledger, BmsState bms) {
        return write(passports, crossings, definitions, territory, ledger, bms, new ImmigrationRegistry());
    }

    public static CompoundTag write(PassportRegistry passports, CrossingLog crossings, Definitions definitions, TerritoryState territory,
                                    BorderLedger ledger, BmsState bms, ImmigrationRegistry immigration) {
        CompoundTag root = new CompoundTag();
        root.putInt("schema", SCHEMA);
        root.put("countries", writeCountries(definitions));
        root.put("checkpoints", writeCheckpoints(definitions));
        ListTag ps = new ListTag();
        for (PassportRecord p : passports.all()) ps.add(write(p));
        root.put("passports", ps);
        root.put("passenger", writePrefs(passports.prefs()));
        ListTag cs = new ListTag();
        for (CrossingRecord c : crossings.all()) cs.add(write(c));
        root.put("crossings", cs);
        root.put("territory", writeTerritory(territory));
        ListTag ev = new ListTag();
        for (BorderEvent e : ledger.all()) ev.add(writeEvent(e));
        root.put("ledger", ev);
        root.put("bms", writeBms(bms));
        ListTag acknowledged = new ListTag();
        ledger.acknowledgements().forEach(id -> acknowledged.add(NbtUtils.createUUID(id)));
        root.put("acknowledged", acknowledged);
        root.put("immigration", ImmigrationNbt.write(immigration));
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
        BorderLedger ledger = new BorderLedger();
        if (root.contains("ledger", Tag.TAG_LIST)) {
            ListTag el = root.getList("ledger", Tag.TAG_COMPOUND);
            List<BorderEvent> events = new ArrayList<>();
            for (int i = 0; i < el.size(); i++) {
                try { events.add(readEvent(el.getCompound(i))); } catch (RuntimeException e) { problems.add("border event #" + i + " skipped: " + e.getMessage()); }
            }
            ledger = BorderLedger.of(events);
            // From schema 3 the ledger is the single authority. The old crossing log is a compatibility projection that is
            // reconciled TO it (below): a crossing the ledger no longer holds (retention expired it, by design) is never resurrected.
        } else {
            ledger = BorderLedger.of(importLegacy(cs, ps, defs));   // schema < 3: see importLegacy
        }
        BmsState bms = readBms(root.getCompound("bms"), problems);
        for (Tag id : root.getList("acknowledged", Tag.TAG_INT_ARRAY)) {
            try { ledger.acknowledge(NbtUtils.loadUUID(id)); }
            catch (IllegalArgumentException e) { problems.add("invalid incident reference: " + e.getMessage()); }
        }
        ImmigrationRegistry immigration = ImmigrationNbt.read(root.getCompound("immigration"), problems);
        // No reconciliation replay of CLEARED events into authorizations here. The ledger and the immigration registry are saved
        // in the same compound, and BorderRecorder.commitCleared consumes in the same in-memory step as the ledger entry, so
        // they cannot disagree. Replaying every retained CLEARED event on load was wrong: Authorization remembers only its last
        // KEEP_TX transaction ids, so for an unlimited authorization with more entries than that in the ledger the evicted ids
        // looked new and were counted again on every load.
        if (schema >= 3) {
            final BorderLedger led = ledger;
            cs = cs.stream().filter(c -> led.hasTransaction(c.txId())).toList();
        }
        PassportRegistry passportRegistry = PassportRegistry.of(ps);
        readPrefs(root.getCompound("passenger"), passportRegistry.prefs(), problems);
        return new Loaded(passportRegistry, CrossingLog.of(cs), defs, territory, ledger, bms, immigration, problems, schema);
    }

    /** Upgrade chain. Add a case per schema bump; each step must be pure and idempotent. */
    static CompoundTag migrate(CompoundTag root, int from) {
        // 5 -> 6: adds territory "facilities" and "members" (named groups of lanes and their numbers). Both optional on read
        // (absent = no facilities), nothing rewritten; a build that predates it refuses the newer schema instead of dropping them.
        // 2 -> 3: adds "ledger" and "bms". The old crossings are imported into the ledger by read() (it needs the passports and
        // definitions), only when no ledger exists yet; nothing in the old data is rewritten or removed.
        // 1 -> 2: adds "territory" (map, equipment identities, audit) and country colour/languages/flag. Every new field is
        // optional on read (absent = empty territory / default look), so the step needs no rewriting. Kept explicit so the
        // next bump has an obvious place to go and so the version stamp is rewritten on the next save.
        return root;
    }

    // ------------------------------------------------------------------ border events (schema 3)

    /**
     * 2 -> 3: the old crossing log becomes ledger events. Only what was actually recorded is carried over: the time stays
     * <em>unknown</em> (the old record has a game tick, which cannot be turned into a calendar time without guessing), and no
     * refusals or interruptions are invented for the period before this schema. Names and serials are copied from the passport
     * record when it still exists, otherwise left empty. The transaction id doubles as the event id, so repeating the import is a no-op.
     */
    static List<BorderEvent> importLegacy(List<CrossingRecord> crossings, List<PassportRecord> passports, Definitions defs) {
        Map<java.util.UUID, PassportRecord> byId = new HashMap<>();
        for (PassportRecord p : passports) byId.put(p.id(), p);
        List<BorderEvent> out = new ArrayList<>();
        for (CrossingRecord c : crossings) {
            PassportRecord p = byId.get(c.passportId());
            // The old record stores where the traveller went from and to, but NOT who governed the checkpoint or which kind of
            // clearance it was. Today's checkpoint definition cannot establish that (the same journey can change from a
            // departure checkpoint to an arrival checkpoint under the same id), so the provenance is unknown: no authority
            // (global administrators only), no direction claimed, no checkpoint name copied.
            out.add(new BorderEvent(c.txId(), c.txId(), "", Clearance.ENTRY, Outcome.CLEARED, "", c.holderId(), p == null ? "" : p.holderName(),
                    c.passportId(), p == null ? "" : p.serial(), p == null ? "" : p.countryId(), "", c.checkpointId(),
                    "", null, c.fromCountryId(), c.toCountryId(), BorderEvent.UNKNOWN_TIME, true));
        }
        return out;
    }

    static CompoundTag writeEvent(BorderEvent e) {
        CompoundTag t = new CompoundTag();
        t.put("id", NbtUtils.createUUID(e.id()));
        if (e.txId() != null) t.put("tx", NbtUtils.createUUID(e.txId()));
        t.putString("journey", e.journeyId());
        t.putString("clearance", e.clearance().name());
        t.putString("outcome", e.outcome().name());
        t.putString("reason", e.reason());
        t.put("player", NbtUtils.createUUID(e.playerId()));
        t.putString("player_name", e.playerName());
        if (e.passportId() != null) t.put("passport", NbtUtils.createUUID(e.passportId()));
        t.putString("serial", e.passportSerial());
        t.putString("passport_country", e.passportCountryId());
        t.putString("authority", e.authorityCountryId());
        t.putString("checkpoint", e.checkpointId());
        t.putString("checkpoint_name", e.checkpointName());
        if (e.equipmentId() != null) t.put("equipment", NbtUtils.createUUID(e.equipmentId()));
        t.putString("from", e.fromCountryId());
        t.putString("to", e.toCountryId());
        t.putLong("time", e.epochMillisUtc());
        t.putBoolean("legacy", e.legacy());
        if (e.policyRevision() != 0) t.putLong("policy_revision", e.policyRevision());
        if (!e.basis().isEmpty()) t.putString("basis", e.basis());
        if (e.authorizationId() != null) t.put("authorization", NbtUtils.createUUID(e.authorizationId()));
        if (e.stayUntilMillis() != 0) t.putLong("stay_until", e.stayUntilMillis());
        return t;
    }

    static BorderEvent readEvent(CompoundTag t) {
        return new BorderEvent(NbtUtils.loadUUID(require(t, "id")), t.contains("tx") ? NbtUtils.loadUUID(t.get("tx")) : null,
                t.getString("journey"), Clearance.valueOf(requireString(t, "clearance")), Outcome.valueOf(requireString(t, "outcome")),
                t.getString("reason"), NbtUtils.loadUUID(require(t, "player")), t.getString("player_name"),
                t.contains("passport") ? NbtUtils.loadUUID(t.get("passport")) : null, t.getString("serial"), t.getString("passport_country"),
                t.getString("authority"), t.getString("checkpoint"), t.getString("checkpoint_name"),
                t.contains("equipment") ? NbtUtils.loadUUID(t.get("equipment")) : null, t.getString("from"), t.getString("to"),
                t.contains("time") ? t.getLong("time") : BorderEvent.UNKNOWN_TIME, t.getBoolean("legacy"),
                t.getLong("policy_revision"), t.getString("basis"), t.contains("authorization") ? NbtUtils.loadUUID(t.get("authorization")) : null,
                t.getLong("stay_until"));
    }

    static CompoundTag writeBms(BmsState b) {
        CompoundTag t = new CompoundTag();
        ListTag ov = new ListTag();
        for (var en : b.overrides().entrySet()) {
            CompoundTag o = new CompoundTag();
            o.put("equipment", NbtUtils.createUUID(en.getKey()));
            o.putString("state", en.getValue().state().name());
            o.putString("by", en.getValue().byName());
            o.putLong("since", en.getValue().sinceMillisUtc());
            ov.add(o);
        }
        t.put("overrides", ov);
        ListTag hb = new ListTag();
        for (var en : b.handBound().entrySet()) {
            CompoundTag o = new CompoundTag();
            o.put("equipment", NbtUtils.createUUID(en.getKey()));
            o.putString("checkpoint", en.getValue());
            hb.add(o);
        }
        t.put("hand_bound", hb);
        ListTag sc = new ListTag();
        for (var en : b.schedules().entrySet()) {
            CompoundTag o = new CompoundTag();
            o.put("equipment", NbtUtils.createUUID(en.getKey()));
            o.putInt("open", en.getValue().openMinute());
            o.putInt("close", en.getValue().closeMinute());
            sc.add(o);
        }
        t.put("schedules", sc);
        ListTag ns = new ListTag();
        for (var en : b.allNotifications().entrySet()) {
            CompoundTag n = new CompoundTag();
            n.put("admin", NbtUtils.createUUID(en.getKey()));
            ListTag kinds = new ListTag();
            for (BmsState.NotifyKind k : en.getValue()) kinds.add(StringTag.valueOf(k.name()));
            n.put("kinds", kinds);
            ns.add(n);
        }
        t.put("notifications", ns);
        return t;
    }

    static BmsState readBms(CompoundTag t, List<String> problems) {
        BmsState b = new BmsState();
        ListTag ov = t.getList("overrides", Tag.TAG_COMPOUND);
        for (int i = 0; i < ov.size(); i++) {
            try {
                CompoundTag o = ov.getCompound(i);
                b.restoreOverride(NbtUtils.loadUUID(require(o, "equipment")),
                        new BmsState.Override(BmsState.Ops.valueOf(requireString(o, "state")), o.getString("by"), o.getLong("since")));
            } catch (RuntimeException e) { problems.add("gate override #" + i + " skipped: " + e.getMessage()); }
        }
        ListTag hb = t.getList("hand_bound", Tag.TAG_COMPOUND);
        for (int i = 0; i < hb.size(); i++) {
            try {
                CompoundTag o = hb.getCompound(i);
                b.restoreHandBound(NbtUtils.loadUUID(require(o, "equipment")), requireString(o, "checkpoint"));
            } catch (RuntimeException e) { problems.add("hand-bound gate #" + i + " skipped: " + e.getMessage()); }
        }
        ListTag sc = t.getList("schedules", Tag.TAG_COMPOUND);
        for (int i = 0; i < sc.size(); i++) {
            try {
                CompoundTag o = sc.getCompound(i);
                b.restoreSchedule(NbtUtils.loadUUID(require(o, "equipment")), new io.github.alexpitcher.borderlink.core.gate.GateSchedule(o.getInt("open"), o.getInt("close")));
            } catch (RuntimeException e) { problems.add("gate schedule #" + i + " skipped: " + e.getMessage()); }
        }
        ListTag ns = t.getList("notifications", Tag.TAG_COMPOUND);
        for (int i = 0; i < ns.size(); i++) {
            try {
                CompoundTag n = ns.getCompound(i);
                List<BmsState.NotifyKind> kinds = new ArrayList<>();
                ListTag kl = n.getList("kinds", Tag.TAG_STRING);
                for (int k = 0; k < kl.size(); k++) {
                    try { kinds.add(BmsState.NotifyKind.valueOf(kl.getString(k))); } catch (IllegalArgumentException ignored) { /* a kind from a newer build */ }
                }
                b.restoreNotifications(NbtUtils.loadUUID(require(n, "admin")), kinds);
            } catch (RuntimeException e) { problems.add("notification setting #" + i + " skipped: " + e.getMessage()); }
        }
        return b;
    }

    private static CompoundTag writePrefs(io.github.alexpitcher.borderlink.core.registry.PassengerPrefs prefs) {
        CompoundTag t = new CompoundTag();
        ListTag rs = new ListTag();
        for (var e : prefs.allReminders().entrySet()) {
            CompoundTag r = new CompoundTag();
            r.put("holder", NbtUtils.createUUID(e.getKey()));
            r.putBoolean("enabled", e.getValue().enabled());
            r.putInt("lead_days", e.getValue().leadDays());
            rs.add(r);
        }
        t.put("reminders", rs);
        ListTag sent = new ListTag();
        for (String k : new java.util.TreeSet<>(prefs.allSent())) sent.add(net.minecraft.nbt.StringTag.valueOf(k));
        t.put("sent", sent);
        return t;
    }

    private static void readPrefs(CompoundTag t, io.github.alexpitcher.borderlink.core.registry.PassengerPrefs prefs, List<String> problems) {
        ListTag rs = t.getList("reminders", Tag.TAG_COMPOUND);
        for (int i = 0; i < rs.size(); i++) {
            try {
                CompoundTag r = rs.getCompound(i);
                prefs.restore(NbtUtils.loadUUID(require(r, "holder")), new io.github.alexpitcher.borderlink.core.registry.PassengerPrefs.Reminders(r.getBoolean("enabled"), r.getInt("lead_days")));
            } catch (RuntimeException e) {
                problems.add("passenger setting #" + i + " skipped: " + e.getMessage());
            }
        }
        for (Tag k : t.getList("sent", Tag.TAG_STRING)) prefs.restoreSent(k.getAsString());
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
        if (p.successorId() != null) t.put("successor", NbtUtils.createUUID(p.successorId()));
        if (!p.endReason().isEmpty()) t.putString("end_reason", p.endReason());
        return t;
    }

    private static PassportRecord readPassport(CompoundTag t) {
        PassportStatus status = PassportStatus.valueOf(requireString(t, "status"));
        String note = t.getString("note");
        UUID successor = t.contains("successor") ? NbtUtils.loadUUID(t.get("successor")) : null;
        String reason = t.getString("end_reason");
        if (status == PassportStatus.REPLACED && successor == null && note.startsWith("replaced by ")) {
            // schema < 5 recorded the successor only in the note; keep that history usable without guessing anything else
            try { successor = UUID.fromString(note.substring("replaced by ".length()).strip()); reason = PassportRecord.REISSUED; } catch (IllegalArgumentException ignored) { }
        }
        return new PassportRecord(
                NbtUtils.loadUUID(require(t, "id")), t.getString("serial"),
                NbtUtils.loadUUID(require(t, "holder")), t.getString("holder_name"),
                requireString(t, "country"), t.getLong("issued"), t.getLong("expires"),
                status, t.getLong("status_changed"), note, successor, reason);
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
                requireString(t, "from"), t.getString("to"), t.getLong("tick"));   // empty "to": a departure to any country (#258)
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
            var pd = c.passportDesign();
            if (!pd.isDefault()) {
                t.putInt("passport_cover", pd.coverColour());
                if (!pd.headerLine().isEmpty()) t.putString("passport_header", pd.headerLine());
                if (!pd.titleLine().isEmpty()) t.putString("passport_title", pd.titleLine());
                if (!pd.documentWord().isEmpty()) t.putString("passport_word", pd.documentWord());
                t.putString("passport_emblem", pd.emblem().name());
                t.putBoolean("passport_biometric", pd.biometricSymbol());
            }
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
        var pd = io.github.alexpitcher.borderlink.core.model.PassportDesign.DEFAULT;
        if (t.contains("passport_emblem", Tag.TAG_STRING) || t.contains("passport_cover", Tag.TAG_INT)) {
            int pCover = t.contains("passport_cover", Tag.TAG_INT) ? t.getInt("passport_cover") : io.github.alexpitcher.borderlink.core.model.PassportDesign.INHERIT_COLOUR;
            var emb = io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.FLAG;
            try {
                if (t.contains("passport_emblem", Tag.TAG_STRING)) {
                    emb = io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.valueOf(t.getString("passport_emblem"));
                }
            } catch (IllegalArgumentException ignored) {}
            pd = new io.github.alexpitcher.borderlink.core.model.PassportDesign(
                    pCover, t.getString("passport_header"), t.getString("passport_title"),
                    t.getString("passport_word"), emb, t.getBoolean("passport_biometric"));
        }
        return new Country(c.id(), c.displayName(), c.demonym(), c.code(), c.passportValidityDays(), c.selfServiceIssuance(),
                c.entry(), t.getInt("colour"), languages, flag, pd);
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
        ListTag facilities = new ListTag();
        for (var f : ts.facilities().all()) {
            CompoundTag c = new CompoundTag();
            c.put("id", NbtUtils.createUUID(f.id()));
            c.putString("name", f.name());
            c.putString("country", f.country());
            c.putString("dimension", f.dimension());
            c.putBoolean("auto", f.auto());
            facilities.add(c);
        }
        t.put("facilities", facilities);
        ListTag members = new ListTag();
        for (var e : ts.facilities().allMemberships().entrySet()) {
            CompoundTag c = new CompoundTag();
            c.put("equipment", NbtUtils.createUUID(e.getKey()));
            c.put("facility", NbtUtils.createUUID(e.getValue().facility()));
            c.putInt("number", e.getValue().number());
            members.add(c);
        }
        t.put("members", members);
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
        FacilityRegistry facilities = new FacilityRegistry();
        ListTag fl = t.getList("facilities", Tag.TAG_COMPOUND);
        for (int i = 0; i < fl.size(); i++) {
            CompoundTag c = fl.getCompound(i);
            try {
                facilities.restore(new FacilityRegistry.Facility(NbtUtils.loadUUID(require(c, "id")), requireString(c, "name"), requireString(c, "country"),
                        requireString(c, "dimension"), c.getBoolean("auto")));
            } catch (RuntimeException e) {
                problems.add("facility #" + i + " skipped: " + e.getMessage());
            }
        }
        ListTag ml = t.getList("members", Tag.TAG_COMPOUND);
        for (int i = 0; i < ml.size(); i++) {
            CompoundTag c = ml.getCompound(i);
            try {
                int number = c.getInt("number");
                if (number < 1 || number > FacilityRegistry.MAX_NUMBER) throw new IllegalArgumentException("lane number " + number);
                facilities.restoreMember(NbtUtils.loadUUID(require(c, "equipment")), new FacilityRegistry.Membership(NbtUtils.loadUUID(require(c, "facility")), number));
            } catch (RuntimeException e) {
                problems.add("facility member #" + i + " skipped: " + e.getMessage());
            }
        }
        return new TerritoryState(map, equipment, audit, admins, facilities);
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
