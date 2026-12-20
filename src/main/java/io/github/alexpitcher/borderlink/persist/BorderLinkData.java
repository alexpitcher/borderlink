package io.github.alexpitcher.borderlink.persist;

import com.mojang.logging.LogUtils;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.BorderLedger;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationRegistry;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.registry.CrossingLog;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;
import io.github.alexpitcher.borderlink.core.territory.TerritoryState;
import io.github.alexpitcher.borderlink.core.ticket.TicketBook;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

/**
 * World-global persistent state (passports and crossing history), stored in the overworld's data folder as
 * {@code data/borderlink.dat}. Writes are crash-safe (see {@link SafeFileIo}); damaged files are repaired from
 * the backup or quarantined, never silently replaced by an empty registry.
 */
public final class BorderLinkData extends SavedData {

    public static final String NAME = "borderlink";
    private static final String KEY_ACROSS_DIMENSIONS = "passports_across_dimensions";
    private static final String KEY_COUNTRY_ORIGINS = "country_origins";
    private static final Logger LOGGER = LogUtils.getLogger();

    private final PassportRegistry passports;
    private final CrossingLog crossings;
    private final TerritoryState territory;
    private final BorderLedger ledger;
    private final BmsState bms;
    private final ImmigrationRegistry immigration;
    private final TicketBook tickets = new TicketBook();
    private final io.github.alexpitcher.borderlink.core.service.ServiceApprovals approvals = new io.github.alexpitcher.borderlink.core.service.ServiceApprovals();
    private final io.github.alexpitcher.borderlink.core.timetable.CancellationBook cancellations = new io.github.alexpitcher.borderlink.core.timetable.CancellationBook();
    private final java.util.Map<String, String> countryOrigins = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile Definitions definitions;
    private final io.github.alexpitcher.borderlink.core.territory.ChangeTracker changes = new io.github.alexpitcher.borderlink.core.territory.ChangeTracker();
    private volatile java.util.function.Consumer<java.util.List<io.github.alexpitcher.borderlink.core.territory.ChangeTracker.Change>> changeSink = l -> {};
    private Definitions trackedDefinitions;
    private long trackedMapRevision;
    private long trackedEquipmentVersion;
    private long trackedBmsStamp;
    private long trackedApprovalsStamp;
    private volatile boolean adminsChanged;
    private volatile boolean passportsAcrossDimensions;

    public BorderLinkData() {
        this(new PassportRegistry(), new CrossingLog(), Definitions.EMPTY, new TerritoryState(), new BorderLedger(), new BmsState(), new ImmigrationRegistry());
    }

    private BorderLinkData(PassportRegistry passports, CrossingLog crossings, Definitions definitions, TerritoryState territory,
                           BorderLedger ledger, BmsState bms, ImmigrationRegistry immigration) {
        this.ledger = ledger;
        this.immigration = immigration;
        tickets.setChangeListener(this::setDirty);
        cancellations.setChangeListener(this::setDirty);
        approvals.setChangeListener(this::setDirty);
        immigration.setChangeListener(this::setDirty);
        this.bms = bms;
        ledger.setChangeListener(this::setDirty);
        bms.setChangeListener(this::setDirty);
        this.definitions = definitions;
        this.passports = passports;
        this.crossings = crossings;
        this.territory = territory;
        passports.setChangeListener(this::setDirty);
        crossings.setChangeListener(this::setDirty);
        territory.equipment().setChangeListener(this::setDirty);
        territory.audit().setChangeListener(this::setDirty);
        territory.admins().setChangeListener(() -> { adminsChanged = true; setDirty(); });
        resetChangeBaseline();
        territory.facilities().setChangeListener(this::setDirty);
    }

    public PassportRegistry passports() { return passports; }

    public CrossingLog crossings() { return crossings; }

    /** The authoritative register of border events (what the Border Management System reads). */
    public BorderLedger ledger() { return ledger; }

    /** Gate operating overrides and notification choices of the Border Management System. */
    public BmsState bms() { return bms; }

    /** Immigration policies (versioned), agreements, travel authorizations and entry restrictions. */
    public ImmigrationRegistry immigration() { return immigration; }

    /** Purchased railway tickets and the journey log (#176). */
    public TicketBook tickets() { return tickets; }

    /** Cancelled passenger-information entries (Level 2 timetable). Information only: never a physical service. */
    public io.github.alexpitcher.borderlink.core.timetable.CancellationBook cancellations() { return cancellations; }

    /** Each crossed country's approval for international railway services (ADR 0016, #234). */
    public io.github.alexpitcher.borderlink.core.service.ServiceApprovals approvals() { return approvals; }

    public Definitions definitions() { return definitions; }

    /** Where changes to countries, borders and administrators are announced (#231). The server wires this to the Forge bus. */
    public void setChangeSink(java.util.function.Consumer<java.util.List<io.github.alexpitcher.borderlink.core.territory.ChangeTracker.Change>> sink) {
        this.changeSink = sink == null ? l -> {} : sink;
    }

    /** The control points as the change tracker needs them: id to authority and a fingerprint of everything public about the gate. */
    private java.util.Map<String, io.github.alexpitcher.borderlink.core.territory.ChangeTracker.ControlPointState> controlPointStates() {
        var types = io.github.alexpitcher.borderlink.BorderLinkServices.equipmentTypes();
        var points = io.github.alexpitcher.borderlink.api.ControlPoints.of(territory.equipment().all(),
                e -> types.assign(territory.map(), e, id -> definitions.country(id).isPresent()), bms::opsOf);
        java.util.Map<String, io.github.alexpitcher.borderlink.core.territory.ChangeTracker.ControlPointState> out = new java.util.HashMap<>();
        for (var p : points) out.put(p.id(), new io.github.alexpitcher.borderlink.core.territory.ChangeTracker.ControlPointState(p.authorityCountryId(), p.toString()));
        return out;
    }

    private java.util.Map<String, io.github.alexpitcher.borderlink.core.territory.ChangeTracker.ControlPointState> advisoryStates() {
        var types = io.github.alexpitcher.borderlink.BorderLinkServices.equipmentTypes();
        var points = io.github.alexpitcher.borderlink.api.ControlPoints.of(territory.equipment().all(),
                e -> types.assign(territory.map(), e, id -> definitions.country(id).isPresent()), bms::opsOf);
        java.util.Map<String, io.github.alexpitcher.borderlink.core.territory.ChangeTracker.ControlPointState> out = new java.util.HashMap<>();
        for (var a : io.github.alexpitcher.borderlink.api.Advisories.of(points, bms::overrideOf, c -> c)) {
            out.put(a.id(), new io.github.alexpitcher.borderlink.core.territory.ChangeTracker.ControlPointState(a.authorityCountryId(), a.kind().name()));
        }
        return out;
    }

    private java.util.Map<String, String> approvalStates() {
        java.util.Map<String, String> out = new java.util.HashMap<>();
        for (var a : approvals.all()) out.put(a.serviceId() + '\u0000' + a.countryId(), a.state().name());
        return out;
    }

    private void resetChangeBaseline() {
        trackedDefinitions = definitions;
        trackedMapRevision = territory.map().revision();
        trackedEquipmentVersion = territory.equipment().version();
        trackedBmsStamp = bms.stamp();
        trackedApprovalsStamp = approvals.version();
        adminsChanged = false;
        changes.baseline(definitions.countries(), territory.map().regions(), territory.admins(), controlPointStates(), advisoryStates(), approvalStates());
    }

    /** Every mutation of countries, regions and administrators marks the data dirty, so this is the one place they are noticed. Cheap when nothing relevant moved. */
    @Override
    public void setDirty(boolean dirty) {
        super.setDirty(dirty);
        if (!dirty || (definitions == trackedDefinitions && territory.map().revision() == trackedMapRevision && !adminsChanged
                && territory.equipment().version() == trackedEquipmentVersion && bms.stamp() == trackedBmsStamp
                && approvals.version() == trackedApprovalsStamp)) return;
        trackedDefinitions = definitions;
        trackedMapRevision = territory.map().revision();
        trackedEquipmentVersion = territory.equipment().version();
        trackedBmsStamp = bms.stamp();
        trackedApprovalsStamp = approvals.version();
        adminsChanged = false;
        var list = changes.diff(definitions.countries(), territory.map().regions(), territory.admins(), controlPointStates(), advisoryStates(), approvalStates());
        if (!list.isEmpty()) changeSink.accept(list);
    }

    /** The territory map, equipment identities and audit trail. Mutate the map only through {@code TerritoryService}. */
    public TerritoryState territory() { return territory; }

    /** Number of recorded crossings for a holder (diagnostics/tests). */
    public int crossingsOf(java.util.UUID holder) { return crossings.forHolder(holder, Integer.MAX_VALUE).size(); }

    /** Replace all definitions (edited in-game by an authorised player or imported by an operator). */
    public void setDefinitions(Definitions d) {
        this.definitions = d;
        setDirty();
    }

    /** Whether a passport issued by a country of one dimension is accepted at checkpoints of the others (#147). Off by default: each dimension is its own network. */
    public boolean passportsAcrossDimensions() { return passportsAcrossDimensions; }

    public void setPassportsAcrossDimensions(boolean on) {
        if (this.passportsAcrossDimensions == on) return;
        this.passportsAcrossDimensions = on;
        setDirty();
    }

    /** The dimension where a country was created, used before any territory is drawn so it does not appear in other dimensions (#147). */
    public String countryOrigin(String countryId) {
        return countryId == null ? "" : countryOrigins.getOrDefault(countryId, "");
    }

    public void setCountryOrigin(String countryId, String dimension) {
        if (countryId == null || countryId.isEmpty()) return;
        String clean = dimension == null ? "" : dimension;
        String prev = clean.isEmpty() ? countryOrigins.remove(countryId) : countryOrigins.put(countryId, clean);
        if (!java.util.Objects.equals(prev == null ? "" : prev, clean)) setDirty();
    }

    public void clearCountryOrigin(String countryId) {
        if (countryId != null && countryOrigins.remove(countryId) != null) setDirty();
    }

    // ------------------------------------------------------------------ SavedData

    public static BorderLinkData load(CompoundTag tag) {
        DataNbt.Loaded l = DataNbt.read(tag);
        for (String p : l.problems()) LOGGER.error("[BorderLink] data problem (record skipped): {}", p);
        LOGGER.info("[BorderLink] loaded {} passports and {} crossing records (schema {})",
                l.passports().size(), l.crossings().size(), l.fromSchema());
        BorderLinkData d = new BorderLinkData(l.passports(), l.crossings(), l.definitions(), l.territory(), l.ledger(), l.bms(), l.immigration());
        d.passportsAcrossDimensions = tag.getBoolean(KEY_ACROSS_DIMENSIONS);
        if (tag.contains(TicketNbt.KEY, 10)) {
            for (String p : TicketNbt.read(tag.getCompound(TicketNbt.KEY), d.tickets)) LOGGER.error("[BorderLink] ticket data problem (record skipped): {}", p);
        }
        if (tag.contains(ApprovalNbt.KEY, 10)) {
            for (String p : ApprovalNbt.read(tag.getCompound(ApprovalNbt.KEY), d.approvals)) LOGGER.error("[BorderLink] service approval data problem (record skipped): {}", p);
        }
        if (tag.contains(CancellationNbt.KEY, 10)) {
            for (String p : CancellationNbt.read(tag.getCompound(CancellationNbt.KEY), d.cancellations)) LOGGER.error("[BorderLink] cancellation data problem (record skipped): {}", p);
        }
        if (tag.contains(KEY_COUNTRY_ORIGINS, 10)) {
            CompoundTag origins = tag.getCompound(KEY_COUNTRY_ORIGINS);
            for (String k : origins.getAllKeys()) {
                String dim = origins.getString(k);
                if (!dim.isEmpty() && d.definitions.country(k).isPresent()) d.countryOrigins.put(k, dim);
            }
        }
        if (!l.problems().isEmpty() || l.fromSchema() != DataNbt.SCHEMA) d.setDirty();
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag data = DataNbt.write(passports, crossings, definitions, territory, ledger, bms, immigration);
        for (String key : data.getAllKeys()) tag.put(key, data.get(key));
        tag.putBoolean(KEY_ACROSS_DIMENSIONS, passportsAcrossDimensions);
        if (!tickets.tickets().isEmpty() || !tickets.logOldestFirst().isEmpty()) tag.put(TicketNbt.KEY, TicketNbt.write(tickets));
        if (approvals.size() > 0) tag.put(ApprovalNbt.KEY, ApprovalNbt.write(approvals));
        if (cancellations.size() > 0) tag.put(CancellationNbt.KEY, CancellationNbt.write(cancellations));
        if (!countryOrigins.isEmpty()) {
            CompoundTag origins = new CompoundTag();
            countryOrigins.entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).forEach(e -> {
                if (definitions.country(e.getKey()).isPresent() && !e.getValue().isEmpty()) origins.putString(e.getKey(), e.getValue());
            });
            if (!origins.isEmpty()) tag.put(KEY_COUNTRY_ORIGINS, origins);
        }
        return tag;
    }

    /** Replaces vanilla's in-place write with an atomic one. Format is identical to vanilla (readable by it). */
    @Override
    public void save(File file) {
        if (!isDirty()) return;
        try {
            CompoundTag root = new CompoundTag();
            root.put("data", save(new CompoundTag()));
            NbtUtils.addCurrentDataVersion(root);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.writeCompressed(root, bytes);
            SafeFileIo.writeAtomic(file.toPath(), bytes.toByteArray(), BorderLinkData::isReadable);
            setDirty(false);
        } catch (IOException e) {
            // Stay dirty so the next save retries; never lose the in-memory state.
            LOGGER.error("[BorderLink] could not save {}: {}", file, e.toString());
        }
    }

    // ------------------------------------------------------------------ access / repair

    /**
     * Write dirty BorderLink data to disk now. {@link #save(File)} is atomic (the file is never half-written) but is
     * only called by vanilla at world saves; a crash in between would lose records that already happened. Events that
     * must be durable (completed crossings, passport issue/revoke) call this.
     */
    public static void flush(MinecraftServer server) {
        server.overworld().getDataStorage().save();
    }

    /** Posts one {@link io.github.alexpitcher.borderlink.api.event.BorderLinkChangedEvent} per change; a failing listener is logged, never allowed to break the edit. */
    private static void announce(MinecraftServer server, java.util.List<io.github.alexpitcher.borderlink.core.territory.ChangeTracker.Change> list) {
        for (var c : list) {
            try {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new io.github.alexpitcher.borderlink.api.event.BorderLinkChangedEvent(
                        server, io.github.alexpitcher.borderlink.api.event.BorderLinkChangedEvent.Kind.valueOf(c.kind().name()), c.countryId(), c.regionId(), c.controlPointId(), c.serviceId()));
            } catch (RuntimeException ex) {
                LOGGER.error("[BorderLink] a listener of BorderLinkChangedEvent failed for {} {}", c.kind(), c.countryId(), ex);
            }
        }
    }

    public static BorderLinkData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        BorderLinkData data = overworld.getDataStorage().computeIfAbsent(BorderLinkData::load, BorderLinkData::new, NAME);
        data.setChangeSink(list -> announce(server, list));
        return data;
    }

    /**
     * Must run before the first {@link #get}. Vanilla turns an unreadable file into "no data" and later overwrites
     * it; here a damaged main file is replaced by its backup, or quarantined if there is none. A file written by a
     * newer schema aborts startup so it cannot be clobbered.
     */
    public static void preflight(MinecraftServer server) {
        Path dataFile = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME + ".dat");
        if (!java.nio.file.Files.exists(dataFile) && !java.nio.file.Files.exists(SafeFileIo.backupOf(dataFile))) return;
        var read = SafeFileIo.readValid(dataFile, BorderLinkData::isReadable);
        if (read.isEmpty()) {
            LOGGER.error("[BorderLink] {} and its backup are unreadable; starting empty. Damaged files are kept alongside.", dataFile);
            try {
                if (java.nio.file.Files.exists(dataFile)) SafeFileIo.quarantine(dataFile, System.currentTimeMillis());
            } catch (IOException e) {
                LOGGER.error("[BorderLink] could not quarantine {}", dataFile, e);
            }
            return;
        }
        try {
            CompoundTag root = NbtIo.readCompressed(new ByteArrayInputStream(read.get().data()));
            int schema = root.getCompound("data").contains("schema") ? root.getCompound("data").getInt("schema") : 1;
            if (schema > DataNbt.SCHEMA) {
                throw new DataNbt.UnsupportedSchemaException("data/" + NAME + ".dat has schema " + schema + " (this build: "
                        + DataNbt.SCHEMA + "). Refusing to start so the data is not overwritten.");
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        if (read.get().fromBackup()) {
            LOGGER.error("[BorderLink] {} was damaged; restored from {}.", dataFile, SafeFileIo.backupOf(dataFile));
            try {
                SafeFileIo.quarantine(dataFile, System.currentTimeMillis());
            } catch (IOException ignored) { /* file may not exist */ }
            try {
                java.nio.file.Files.copy(SafeFileIo.backupOf(dataFile), dataFile);
            } catch (IOException e) {
                throw new IllegalStateException("could not restore BorderLink backup", e);
            }
        }
    }

    /** True if the bytes are a gzip NBT file with a compound root. */
    static boolean isReadable(byte[] bytes) {
        try {
            CompoundTag root = NbtIo.readCompressed(new ByteArrayInputStream(bytes));
            return root.contains("data", 10);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
