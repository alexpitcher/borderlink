package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.booth.BoothTimings;
import io.github.alexpitcher.borderlink.core.booth.Choreography;
import io.github.alexpitcher.borderlink.entity.ImmigrationOfficer;
import io.github.alexpitcher.borderlink.core.gate.DoorTarget;
import io.github.alexpitcher.borderlink.core.gate.Effect;
import io.github.alexpitcher.borderlink.core.gate.GateFlow;
import io.github.alexpitcher.borderlink.core.gate.GateMachine;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.gate.LaneResolution;
import io.github.alexpitcher.borderlink.core.gate.Observation;
import io.github.alexpitcher.borderlink.core.gate.ScanRequest;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.gate.TxOutcome;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.admin.BorderRecorder;
import io.github.alexpitcher.borderlink.core.gate.ScanResult;
import io.github.alexpitcher.borderlink.core.gate.Status;
import io.github.alexpitcher.borderlink.core.geometry.Box;
import io.github.alexpitcher.borderlink.core.geometry.Zone;
import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.BorderLinkSounds;
import io.github.alexpitcher.borderlink.core.border.WelcomePolicy;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.admin.EquipmentHints;
import io.github.alexpitcher.borderlink.admin.EquipmentCopy;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.admin.GateBindingPlanner;
import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.Look;
import io.github.alexpitcher.borderlink.core.model.CrossingRecord;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.policy.Decision;
import io.github.alexpitcher.borderlink.core.policy.PolicyEngine;
import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import io.github.alexpitcher.borderlink.core.policy.Presentation;
import io.github.alexpitcher.borderlink.core.policy.Stage;
import io.github.alexpitcher.borderlink.client.PassportDownAnimation;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import io.github.alexpitcher.borderlink.persist.DataNbt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import io.github.alexpitcher.borderlink.admin.AutoCheckpoints;
import io.github.alexpitcher.borderlink.admin.SecurityAlarms;
import io.github.alexpitcher.borderlink.core.security.AlarmBoard;
import io.github.alexpitcher.borderlink.core.security.SecurityAlarm;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Controller for one lane. Adapter between the world and the pure {@link GateMachine}: it observes (entities,
 * chunks), feeds the machine once per tick, and carries out its effects. The machine is the only place that
 * decides; this class never opens a door on its own initiative.
 */
public final class BlockEntityGateReader extends BlockEntity {

    private String checkpointId = "";
    /** True when {@link #checkpointId} was chosen by the territory system; false for a hand-bound (command/datapack) gate. */
    private boolean autoBound;
    /** Stable identity in the equipment registry (null until first registered). */
    private UUID equipmentId;
    private boolean registered;
    /** The territory stamp this binding was last resolved against (-1: never). */
    private long stampSeen = -1;
    /** An administrator who just placed this reader and should be told how it was registered. Transient. */
    private UUID placer;
    private GateMachine machine;
    private GateMachine.Snapshot loadedSnapshot;
    private boolean recovered;
    private boolean emergencyLatched;
    /** Policy context captured when the current transaction was accepted. Transient: a restart interrupts the transaction. */
    private TxContext txContext;
    /** The latest decision made here (transient; read by the recording of the effect that decision caused, in the same tick). */
    private Decision lastDecision;
    /** What the CHAMBER approval of the running transaction established (policy revision, basis, authorization, stay). Transient: a restart interrupts the transaction. */
    private io.github.alexpitcher.borderlink.core.policy.DecisionInfo txApproval;
    /** Last controller state written to disk, to mark the chunk dirty exactly when it changes. */
    private GateMachine.Snapshot lastPersisted;

    private record TxContext(Checkpoint checkpoint, Country from, Country to) {}

    /**
     * Whether this lane has a booth desk behind its reader, and what state it is in (ADR 0013). Resolved from the world every tick, never
     * stored, so breaking, moving or copying the desk is always re-evaluated.
     */
    /**
     * {@code LEGACY}: a booth desk where the first staffed-booth layout put it (PR #72: one cell behind a chamber-layout reader). That booth
     * must be rebuilt; until then its lane stays out of service as unstaffed instead of silently becoming an automated e-gate.
     */
    private enum Staffing { NONE, STAFFED, UNSTAFFED, MISALIGNED, LEGACY }

    private Staffing staffing = Staffing.NONE;
    private BlockEntityBoothDesk desk;
    /** The passenger being served and the cosmetic passport the officer shows (transient: a restart interrupts the inspection). */
    private int boothPassengerId = -1;
    private ItemStack boothProxy = ItemStack.EMPTY;
    /** Game time of a quick refusal being shown (-1: none), and the verdict stamp sound already played for the current inspection. */
    private long quickStart = -1;
    private long impactPlayedFor = Long.MIN_VALUE;
    /** The visual window an action-bar hint was last shown for (#65): one hint per incident, not per tick. Transient. */
    private long alarmHintFor;
    /** The officer has shown an approval that the lane has not yet acted on (it is revalidated at the release). Transient. */
    private boolean shownApproved;

    /** Who/where the running attempt is about; persisted so an attempt cut short by a restart is still recorded correctly. */
    private BorderRecorder.Meta txMeta;
    /** True from the recovery after a load until its effects have been applied: an interruption then means a restart. */
    private boolean justRecovered;

    // Transient diagnostics + client display (synced).
    private String laneProblem = "";
    private LaneAssembler.Lane lane;
    /** The layout this reader resolved to last time; breaks a tie when its surroundings could be read as two different lanes. Persisted. */
    private GateFlow layoutPin;
    /** True for a reader loaded from data written before layouts were remembered: an installed gate keeps its original (entry-scan) reading. */
    private boolean legacyLayout;
    /** The door cells this controller has claimed (null until the first resolution after loading). Transient. */
    private java.util.Set<BlockPos> claimed;
    private String syncKey = Status.READY, syncPhase = GatePhase.IDLE.name(), syncTitle = "";
    /** How the governing country presents itself on this gate's display (null: not governed, so the generic display). Synced. */
    private Look syncLook;
    private Look homeLook;
    private long homeLookStamp = -1;
    private Object homeLookDefs;
    private List<String> syncArgs = List.of();

    public BlockEntityGateReader(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.GATE_READER.get(), pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) ReaderIndex.add(this);
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        if (level != null && !level.isClientSide) ReaderIndex.add(this);
    }

    @Override
    public void setRemoved() {
        ReaderIndex.remove(this);
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        ReaderIndex.remove(this);
        super.onChunkUnloaded();
    }

    // ------------------------------------------------------------------ public indications (overhead display)

    /** The lane number an administrator gave this gate ("" = none). Persisted with the reader; hidden on its overhead sign when a loaded duplicate is nearby (see {@link #overheadInfo()}). */
    private String laneLabel = "";

    public String laneLabel() { return laneLabel; }

    /** Set (or clear with null/empty) the lane label. Returns false for a label that is not 1..3 letters/digits. */
    public boolean setLaneLabel(String raw) {
        String next = raw == null || raw.isBlank() ? "" : io.github.alexpitcher.borderlink.core.gate.OverheadInfo.cleanLabel(raw);
        if (next == null) return false;
        laneLabel = next;
        setChanged();
        return true;
    }

    /**
     * The public wayfinding data for this lane's overhead sign: the configured passport category and the lane label. The label is
     * withheld when another LOADED reader of the same checkpoint within 96 blocks (and 12 vertically) carries the same one, e.g. a
     * copied reader. This is a best-effort local check only: it does not prove global or durable uniqueness (readers that are
     * unloaded or farther away are not seen, and a copied block keeps its label). Durable label ownership and a configuration UI
     * belong to the gate-configuration work (issue #10).
     */
    public io.github.alexpitcher.borderlink.core.gate.OverheadInfo overheadInfo() {
        if (!(level instanceof ServerLevel sl) || lane == null) return io.github.alexpitcher.borderlink.core.gate.OverheadInfo.NONE;
        var data = BorderLinkData.get(sl.getServer());
        var defs = data.definitions();
        String label = effectiveLabel(data);
        if (!laneLabel.isEmpty()) {   // an administrator's own label is checked against the lanes it could be confused with; automatic numbers are unique by construction
            UUID mine = facilityOf(data);
            for (BlockEntityGateReader other : ReaderIndex.near(level, worldPosition, 96)) {
                if (other == this || other.isRemoved() || !label.equals(other.effectiveLabel(data))) continue;
                UUID theirs = other.facilityOf(data);
                if (mine != null && theirs != null ? mine.equals(theirs) : checkpointId.equals(other.checkpointId)) { label = ""; break; }
            }
        }
        var cp = defs.checkpoint(checkpointId).orElse(null);
        boolean documentRequired = cp != null && defs.country(cp.authorityCountryId())
                .map(country -> data.immigration().effective(country).documentRequired()).orElse(false);
        return io.github.alexpitcher.borderlink.core.gate.OverheadInfo.of(cp,
                id -> defs.country(id).map(Look::of).orElse(null), label, documentRequired);
    }

    /** The lane number this lane shows: the administrator's own label if set, else its number in its facility ("" when it has neither). */
    public String effectiveLabel(BorderLinkData data) {
        if (!laneLabel.isEmpty()) return laneLabel;
        return equipmentId == null ? "" : data.territory().facilities().membershipOf(equipmentId).map(m -> Integer.toString(m.number())).orElse("");
    }

    /** The facility this lane belongs to, or null. */
    public UUID facilityOf(BorderLinkData data) {
        return equipmentId == null ? null : data.territory().facilities().membershipOf(equipmentId).map(io.github.alexpitcher.borderlink.core.territory.FacilityRegistry.Membership::facility).orElse(null);
    }

    /** What the public overhead indicator shows for this lane right now, from the controller's real, synchronised phase and status. */
    public io.github.alexpitcher.borderlink.core.gate.OverheadState overheadState() {
        return io.github.alexpitcher.borderlink.core.gate.OverheadState.ofSynced(syncPhase, syncKey);
    }

    /**
     * What a staffed booth's sign band shows for this lane: the overhead state, except that it follows the officer's decision the moment the
     * stamp comes down (open for an approval, closed for a refusal, as the gate's lights do), stays open while an admitted passenger walks
     * through the entry, and shows the refusal while the lane holds it on its display.
     */
    /** The title a staffed booth's administrator gave its sign, or "" for the default. */
    public String boothTitle() { return desk != null ? desk.title() : ""; }

    /** The staffed booth's settings for the dashboard (with this reader's lane label), or null when this lane has no booth desk. */
    public io.github.alexpitcher.borderlink.core.booth.BoothSettings boothSettings() {
        return desk != null ? desk.settings(laneLabel) : null;
    }

    /** The desk of this lane's booth, when it has one that serves it. */
    public BlockEntityBoothDesk boothDesk() { return desk; }

    public io.github.alexpitcher.borderlink.core.gate.OverheadState boothSignState() {
        var m = machine();
        if (m.verifying()) {
            var v = m.pendingVerdict();
            return v.isEmpty() ? io.github.alexpitcher.borderlink.core.gate.OverheadState.IN_USE
                    : v.get() ? io.github.alexpitcher.borderlink.core.gate.OverheadState.AVAILABLE : io.github.alexpitcher.borderlink.core.gate.OverheadState.CLOSED;
        }
        if (m.phase() == GatePhase.ADMITTING) return io.github.alexpitcher.borderlink.core.gate.OverheadState.AVAILABLE;
        if (m.phase() == GatePhase.IDLE && m.statusKey().startsWith("borderlink.denial.")) return io.github.alexpitcher.borderlink.core.gate.OverheadState.CLOSED;
        return overheadState();
    }

    /**
     * This lane as an overhead-link candidate: its door lines and chamber when the lane is valid, otherwise the door columns that
     * can be found beside the reader (so a faulty lane still reads as a fault under its display instead of as "no lane").
     */
    public io.github.alexpitcher.borderlink.core.gate.OverheadLink.Candidate overheadCandidate() {
        Direction f = getBlockState().getValue(BlockGateReader.FACING);
        java.util.List<io.github.alexpitcher.borderlink.core.gate.OverheadLink.Column> cols = new ArrayList<>();
        java.util.Set<BlockPos> cells = new java.util.LinkedHashSet<>();
        if (lane != null) cells.addAll(lane.allBlocks());
        else if (level != null) {
            java.util.List<BlockPos> doors = LaneAssembler.findDoors(level, worldPosition, f, getBlockState().getValue(BlockGateReader.DOORS_LEFT), getBlockState().getValue(BlockGateReader.WIDTH));
            // everything between the first and last door of each column belongs to the lane's footprint
            java.util.Map<BlockPos, int[]> span = new java.util.LinkedHashMap<>();
            for (BlockPos d : doors) {
                BlockPos root = d.relative(f.getOpposite(), 0);
                int lateral = f.getAxis() == Direction.Axis.X ? d.getZ() : d.getX();
                int along = f.getAxis() == Direction.Axis.X ? d.getX() : d.getZ();
                BlockPos key = new BlockPos(lateral, 0, 0);
                int[] mm = span.computeIfAbsent(key, k -> new int[]{Integer.MAX_VALUE, Integer.MIN_VALUE});
                mm[0] = Math.min(mm[0], along);
                mm[1] = Math.max(mm[1], along);
            }
            for (var e : span.entrySet()) for (int a = e.getValue()[0]; a <= e.getValue()[1]; a++) {
                int lateral = e.getKey().getX();
                cells.add(f.getAxis() == Direction.Axis.X ? new BlockPos(a, worldPosition.getY(), lateral) : new BlockPos(lateral, worldPosition.getY(), a));
            }
        }
        for (BlockPos p : cells) cols.add(new io.github.alexpitcher.borderlink.core.gate.OverheadLink.Column(p.getX(), p.getZ()));
        String id = worldPosition.getX() + "," + worldPosition.getY() + "," + worldPosition.getZ();
        return new io.github.alexpitcher.borderlink.core.gate.OverheadLink.Candidate(id, worldPosition.getY(), f.getStepX(), f.getStepZ(), cols);
    }

    // ------------------------------------------------------------------ binding / diagnostics

    public String checkpointId() { return checkpointId; }

    /** Bind by hand (command). A hand-bound gate is never changed by the territory system. */
    public void bind(String checkpointId) {
        bind(checkpointId, false);
    }

    private void bind(String checkpointId, boolean auto) {
        String next = Objects.requireNonNullElse(checkpointId, "");
        boolean changed = !next.equals(this.checkpointId);
        this.checkpointId = next;
        this.autoBound = auto && !next.isEmpty();
        if (changed && machine != null && machine.hasActiveTransaction() && level instanceof ServerLevel sl) {
            abortTransaction(sl, "binding changed");
        }
        setChanged();
        sync();
    }

    /** The registry identity, or null before the first tick. */
    public UUID equipmentId() { return equipmentId; }

    public boolean autoBound() { return autoBound; }

    /** Remember an administrator to tell how this gate got registered (first time its lane is valid). */
    public void setPlacer(UUID player) { this.placer = player; }

    /** Safely abandon the running transaction: nothing is recorded and everyone is walked out through the entry. */
    private void abortTransaction(ServerLevel sl, String why) {
        Init.LOGGER.info("[BorderLink] gate reader at {}: transaction aborted ({})", worldPosition.toShortString(), why);
        machine().adminReset(sl.getGameTime());
        txContext = null;
        applyEffects(sl);
    }

    public GatePhase phase() { return machine().phase(); }

    public String problem() { return laneProblem; }

    /** What a builder needs to know about why this gate does or does not work (server side; reads the registry and definitions). */
    public java.util.List<io.github.alexpitcher.borderlink.core.gate.GateDiagnosis.Finding> diagnose(ServerLevel sl) {
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        Equipment eq = equipmentId == null ? null : data.territory().equipment().get(equipmentId).orElse(null);
        Assignment a = eq == null ? null : BorderLinkServices.equipmentTypes().assign(data.territory().map(), eq, id -> data.definitions().country(id).isPresent());
        java.util.function.Function<String, String> name = id -> id == null || id.isEmpty() ? "" : io.github.alexpitcher.borderlink.core.territory.GateSetting.ANY_COUNTRY.equals(id) ? "any country" : data.definitions().country(id).map(io.github.alexpitcher.borderlink.core.model.Country::displayName).orElse(id);
        String origin = "", destination = "", authority = "", location = "";
        if (a instanceof Assignment.Crossing c) { origin = name.apply(c.origin()); destination = name.apply(c.destination()); authority = name.apply(c.authority()); location = name.apply(c.location()); }
        else if (a instanceof Assignment.Unassigned u) location = name.apply(u.location());
        var membership = equipmentId == null ? java.util.Optional.<io.github.alexpitcher.borderlink.core.territory.FacilityRegistry.Membership>empty() : data.territory().facilities().membershipOf(equipmentId);
        String facility = membership.flatMap(m -> data.territory().facilities().get(m.facility())).map(io.github.alexpitcher.borderlink.core.territory.FacilityRegistry.Facility::name).orElse("");
        boolean known = checkpointId.isEmpty() || data.definitions().checkpoint(checkpointId).isPresent();
        return io.github.alexpitcher.borderlink.core.gate.GateDiagnosis.diagnose(new io.github.alexpitcher.borderlink.core.gate.GateDiagnosis.Facts(
                eq != null, a, checkpointId, autoBound, known, lane != null, laneProblem, machine().phase(), facility, membership.map(m -> m.number()).orElse(0),
                origin, destination, authority, location));
    }

    public GateMachine machineForTests() { return machine(); }

    public LaneAssembler.Lane lane() { return lane; }

    /** Close the open side cells of this lane with glass partitions (into empty air only). Returns how many were placed. */
    public int sealSides() {
        refreshLane();
        return lane != null && level != null ? LaneSides.seal(level, lane, worldPosition) : 0;
    }

    /** Operator reset (command): drop the transaction and walk occupants out through the entry side. */
    public void adminReset() {
        if (level instanceof ServerLevel sl) {
            machine().adminReset(sl.getGameTime());
            applyEffects(sl);
            sync();
        }
    }

    // ------------------------------------------------------------------ machine

    private GateMachine machine() {
        if (machine == null) {
            if (loadedSnapshot != null) machine = GateMachine.restore(loadedSnapshot, BorderLinkConfig.timings(), this::decide);
            else machine = new GateMachine(BorderLinkConfig.timings(), this::decide);
        }
        return machine;
    }

    /** Server-authoritative decision from live registry, definitions and clock. */
    private Decision decide(UUID player, UUID passport, Stage stage) {
        if (!(level instanceof ServerLevel sl)) return Decision.deny(DenialReason.CHECKPOINT_UNAVAILABLE);
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        String cp = txContext != null ? txContext.checkpoint().id() : checkpointId;
        Decision d = POLICY.evaluate(stage, new Presentation(player, passport, cp), policyContext(sl, data));
        lastDecision = d;
        if (d.approved() && stage == Stage.CHAMBER) txApproval = d.info();   // pinned: what was approved is what is recorded and consumed
        return d;
    }

    private static PolicyEngine.Context policyContext(ServerLevel sl, BorderLinkData data) {
        return new PolicyEngine.Context(data.definitions(), data.passports(), data.immigration(), sl.getGameTime(), System.currentTimeMillis(),
                io.github.alexpitcher.borderlink.admin.NetworkScope.recognisedIssuers(data, io.github.alexpitcher.borderlink.admin.EquipmentSync.dimensionOf(sl)));
    }

    /**
     * The passport the player presents: the one in their hand (main hand, else off hand), and nothing else. Passports elsewhere in
     * the inventory are never searched, so a revoked or expired passport in the hand is judged as itself and cannot be rescued by a
     * valid one in a pocket. No passport in hand presents none: a gate that requires a document refuses, a gate that needs none
     * (open borders) still admits, as before. Evaluation only: nothing is consumed.
     */
    private UUID choosePassport(Player player) {
        for (ItemStack s : List.of(player.getMainHandItem(), player.getOffhandItem())) {
            var id = ItemPassport.passportId(s);
            if (id.isPresent()) return id.get();
        }
        return null;
    }

    private static ItemStack heldPassport(Player player) {
        for (ItemStack s : List.of(player.getMainHandItem(), player.getOffhandItem())) if (ItemPassport.passportId(s).isPresent()) return s;
        return ItemStack.EMPTY;
    }

    private static final io.github.alexpitcher.borderlink.core.policy.PolicyEngine POLICY = new io.github.alexpitcher.borderlink.core.policy.PolicyEngine();

    /** Block event: a passport is put down on the scan pad (cosmetic; carries no data, so it reveals nothing about the passport or its holder). */
    public static final int EVENT_PASSPORT_DOWN = 1;
    /** Client only: game time the put-down animation started, or a very old value when none runs. */
    private long passportDownAt = Long.MIN_VALUE / 2;

    @Override
    public boolean triggerEvent(int id, int param) {
        if (id == EVENT_PASSPORT_DOWN) {
            if (level != null && level.isClientSide) {
                passportDownAt = level.getGameTime();
                level.playLocalSound(worldPosition.getX() + 0.5, worldPosition.getY() + 0.9, worldPosition.getZ() + 0.5,
                        SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.5F, 1.1F, false);
            }
            return true;
        }
        return super.triggerEvent(id, param);
    }

    /** Client: ticks since the passport was put down (fractional with the render partial tick), or -1 when no animation runs. */
    public float passportDownAge(float partialTick) {
        if (level == null) return -1F;
        float age = level.getGameTime() - passportDownAt + partialTick;
        return age >= 0 && age <= PassportDownAnimation.TOTAL ? age : -1F;
    }

    /** A player taps the reader (right-click). Server only. On a staffed lane the officer is the one to present the passport to. */
    public void tap(ServerPlayer player) { tap(player, false); }

    /** A passenger presents the passport in their hand to the officer of this lane's booth desk. Server only. */
    public void tapStaffed(ServerPlayer player) { tap(player, true); }

    private void tap(ServerPlayer player, boolean viaOfficer) {
        if (!(level instanceof ServerLevel sl)) return;
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        refreshLane();
        if (lane == null) {
            player.displayClientMessage(Component.translatable(DenialReason.CHECKPOINT_UNAVAILABLE.translationKey()), true);
            if (Authorization.isAdmin(player)) sendDiagnosis(sl, player);   // the builder gets the actual reason and what to do, not just "unavailable"
            return;
        }
        resolveStaffing(sl);   // fresh at the moment of the tap
        if (checkpointId.isEmpty() && Authorization.isAdmin(player) && equipmentId != null) {
            // An unassigned gate refuses everyone; tell the administrator why and what to do about it.
            data.territory().equipment().get(equipmentId).ifPresent(e -> player.displayClientMessage(EquipmentHints.forGate(
                    io.github.alexpitcher.borderlink.BorderLinkServices.equipmentTypes().assign(data.territory().map(), e,
                            id -> data.definitions().country(id).isPresent()), data.definitions()), false));
        }
        if (viaOfficer && staffing == Staffing.NONE) {
            player.displayClientMessage(Component.translatable("borderlink.hint.booth_no_lane"), true);
            return;
        }
        if (staffing == Staffing.LEGACY) {   // neither the officer nor the reader serves anyone until the booth is rebuilt
            player.displayClientMessage(Component.translatable("borderlink.hint.booth_legacy"), true);
            return;
        }
        if (viaOfficer && staffing == Staffing.MISALIGNED) {
            player.displayClientMessage(Component.translatable("borderlink.hint.booth_misaligned"), true);
            return;
        }
        if (!viaOfficer && staffing != Staffing.NONE) {
            player.displayClientMessage(Component.translatable("borderlink.hint.see_officer"), true);
            return;
        }
        UUID passport = choosePassport(player);
        boolean inChamber = lane.layout().zoneOf(player.getX(), player.getY(), player.getZ()) == Zone.CHAMBER;
        if (lane.flow() == GateFlow.CHAMBER_SCAN && passport == null && carriesPassport(player) && machine().phase() == GatePhase.AWAITING_PASSPORT && inChamber) {
            // Waiting for a passport and the player has one in a pocket: say so, and keep waiting instead of refusing them.
            player.displayClientMessage(Component.translatable("borderlink.hint.hold_passport"), true);
            return;
        }
        long now = sl.getGameTime();
        registerIdentity(sl); // the gate's identity must exist before any context is captured from it
        ensureRecovered(now); // a tap can arrive before this block entity's first tick
        applyEffects(sl);     // recovery may have ended an earlier attempt: record it with ITS context before this tap replaces it
        enforceOps(sl, machine(), now, data);   // a closure applies to this very tap, not only from the next tick
        boolean wasActive = machine().hasActiveTransaction();
        if (!wasActive) txMeta = BorderRecorder.metaFor(data, equipmentId, checkpointId, passport, player.getGameProfile().getName()).orElse(null);
        ScanResult r = machine().scan(now, new ScanRequest(player.getUUID(), passport, UUID.randomUUID(), occupants(sl).size(), inChamber));
        if (passport != null && r.kind() != ScanResult.Kind.NOT_IN_CHAMBER && r.kind() != ScanResult.Kind.NOT_READY) {
            if (staffing == Staffing.STAFFED) {
                // The officer takes a cosmetic copy of the passport (never the real item or its id) and the animation follows the lane.
                if (r.kind() == ScanResult.Kind.ACCEPTED || r.kind() == ScanResult.Kind.REFUSED) {
                    boothPassengerId = player.getId();
                    boothProxy = ItemPassport.cosmeticCopy(heldPassport(player));
                    quickStart = r.kind() == ScanResult.Kind.REFUSED ? now : -1;
                }
            } else {
                sl.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_PASSPORT_DOWN, 0);   // everyone nearby sees the passport go down on the pad
            }
        }
        switch (r.kind()) {
            case NOT_IN_CHAMBER -> player.displayClientMessage(Component.translatable("borderlink.hint.scan_inside"), true);
            case NOT_READY -> player.displayClientMessage(Component.translatable("borderlink.hint.wait_for_gate"), true);
            case BUSY -> player.displayClientMessage(Component.translatable(Status.BUSY), true);
            case OUT_OF_SERVICE -> player.displayClientMessage(Component.translatable(Status.OUT_OF_SERVICE), true);
            default -> { /* ACCEPTED/REFUSED/IN_PROGRESS are reported through effects */ }
        }
        if (!wasActive && machine().hasActiveTransaction()) { txContext = captureContext(data); txApproval = null; } // accepted: pin the policy context
        data.passports().touchHolderName(player.getUUID(), player.getGameProfile().getName());
        applyEffects(sl);
        sync();
        if (passport == null && carriesPassport(player)) player.displayClientMessage(Component.translatable("borderlink.hint.hold_passport"), true);
        if (Authorization.isAdmin(player) && lane != null) {
            int open = LaneSides.open(sl, lane, worldPosition).size();
            if (open > 0) player.displayClientMessage(Component.translatable("borderlink.hint.open_sides", open), false);
            if (!checkpointId.isEmpty() && io.github.alexpitcher.borderlink.core.gate.GateDiagnosis.hasProblem(diagnose(sl))) sendDiagnosis(sl, player);   // bound, yet something is off
        }
    }

    /** The diagnosis of this gate, in chat, for a builder. */
    public void sendDiagnosis(ServerLevel sl, ServerPlayer to) {
        for (Component line : io.github.alexpitcher.borderlink.admin.GateDiagnosisText.lines(worldPosition.getX() + ", " + worldPosition.getY() + ", " + worldPosition.getZ(), diagnose(sl))) to.sendSystemMessage(line);
    }

    private static boolean carriesPassport(Player player) {
        for (ItemStack s : player.getInventory().items) if (ItemPassport.passportId(s).isPresent()) return true;
        return false;
    }

    // ------------------------------------------------------------------ tick

    /** The booth's screen, deck and passport animation are drawn in the wall cell before the reader, so the box must include it. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(1.6, 0.6, 1.6);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BlockEntityGateReader be) {
        if (level instanceof ServerLevel sl) be.tick(sl);
    }

    /** Who owns a door, as seen from this controller; {@code holder} is where the owning controller stands when it is another one. */
    private record DoorOwner(LaneResolution.Owner state, BlockPos holder) {}

    /** The doors a controller could be operating: every door of its facing in its door columns (valid lane or not). */
    private java.util.List<BlockPos> candidateDoors() {
        BlockState st = getBlockState();
        return LaneAssembler.findDoors(level, worldPosition, st.getValue(BlockGateReader.FACING), st.getValue(BlockGateReader.DOORS_LEFT), st.getValue(BlockGateReader.WIDTH));
    }

    /** Candidates plus doors this controller claimed earlier (they stay its own after a reconfiguration moved its geometry away from them). */
    private java.util.Set<BlockPos> everyDoorOfMine() {
        java.util.Set<BlockPos> all = new java.util.LinkedHashSet<>(candidateDoors());
        if (claimed != null) all.addAll(claimed);
        return all;
    }

    /** True when {@code door} is one this controller's geometry reaches (whatever the state of its lane). */
    boolean reaches(BlockPos door) {
        return candidateDoors().contains(door);
    }

    private DoorOwner ownerOf(ServerLevel sl, BlockPos door) {
        if (!(sl.getBlockEntity(door) instanceof BlockEntityGateDoor d) || d.owner() == null) return new DoorOwner(LaneResolution.Owner.NONE, null);
        UUID owner = d.owner();
        if (owner.equals(equipmentId)) return new DoorOwner(LaneResolution.Owner.ME, worldPosition);
        BlockEntityGateReader live = ReaderIndex.find(sl, owner);
        if (live != null) return live.reaches(door) ? new DoorOwner(LaneResolution.Owner.OTHER_LIVE, live.getBlockPos()) : new DoorOwner(LaneResolution.Owner.STALE, null);
        // Not a loaded controller. If the registry puts it somewhere that cannot reach this door, the record is stale (a pasted copy, a replaced controller).
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        Equipment at = data.territory().equipment().get(owner).orElse(null);
        if (at == null || !at.dimension().equals(EquipmentSync.dimensionOf(sl))
                || Math.abs(at.x() - door.getX()) > LaneLayoutLimits.REACH || Math.abs(at.z() - door.getZ()) > LaneLayoutLimits.REACH || at.y() != door.getY()) {
            return new DoorOwner(LaneResolution.Owner.STALE, null);
        }
        BlockPos spot = new BlockPos(at.x(), at.y(), at.z());
        // A loaded chunk with no loaded controller of that identity means it is gone; an unloaded one cannot be inspected yet.
        return sl.isLoaded(spot) ? new DoorOwner(LaneResolution.Owner.STALE, null) : new DoorOwner(LaneResolution.Owner.UNKNOWN, spot);
    }

    private static final class LaneLayoutLimits {
        /** A controller can only operate doors within its lane footprint: chamber depth plus both door lines, and a little lateral room. */
        static final int REACH = io.github.alexpitcher.borderlink.core.geometry.LaneLayout.MAX_CHAMBER + 3;
    }

    private java.util.List<DoorOwner> owners(ServerLevel sl, LaneAssembler.Assembly a) {
        java.util.List<DoorOwner> out = new ArrayList<>();
        if (!a.valid()) return out;
        for (BlockPos d : a.lane().entryDoors()) out.add(ownerOf(sl, d));
        for (BlockPos d : a.lane().exitDoors()) out.add(ownerOf(sl, d));
        return out;
    }

    private static boolean free(java.util.List<DoorOwner> owners) {
        for (DoorOwner o : owners) if (o.state() == LaneResolution.Owner.OTHER_LIVE || o.state() == LaneResolution.Owner.UNKNOWN) return false;
        return true;
    }

    private static String blockedProblem(java.util.List<DoorOwner> owners) {
        for (DoorOwner o : owners) if (o.state() == LaneResolution.Owner.UNKNOWN) return "chunk not loaded";
        for (DoorOwner o : owners) if (o.state() == LaneResolution.Owner.OTHER_LIVE)
            return "a door of this lane already belongs to the lane controlled by the reader at " + o.holder().toShortString()
                    + " (each door has one lane: separate the two lanes, or remove one reader)";
        return "its doors are in use by another lane";
    }

    /** Evaluate the lane now (identity, ownership, layout) instead of at the next tick: used right after a prefab was built. */
    void settleNow() { refreshLane(); }

    private void refreshLane() {
        if (!(level instanceof ServerLevel sl)) return;
        registerIdentity(sl);
        BlockState st = getBlockState();
        LaneAssembler.Readings rd = LaneAssembler.readings(level, worldPosition, st.getValue(BlockGateReader.FACING),
                st.getValue(BlockGateReader.DOORS_LEFT), st.getValue(BlockGateReader.WIDTH));
        java.util.List<DoorOwner> entryOwners = owners(sl, rd.entryScan()), chamberOwners = owners(sl, rd.chamberScan());
        var choice = LaneResolution.chooseLayout(rd.entryScan().valid(), rd.chamberScan().valid(), free(entryOwners), free(chamberOwners), layoutPin, legacyLayout);
        LaneAssembler.Assembly chosen = null;
        String problem;
        switch (choice.kind()) {
            case LAYOUT -> { chosen = choice.layout() == GateFlow.ENTRY_SCAN ? rd.entryScan() : rd.chamberScan(); problem = ""; }
            case AMBIGUOUS -> problem = "this reader could serve the lane ahead of it or the lane behind it: it stands beside a door line with a complete lane on both sides"
                    + " (leave more than " + io.github.alexpitcher.borderlink.core.geometry.LaneLayout.MAX_CHAMBER + " cells between lanes built in line, or finish the other lane's reader so its doors have an owner)";
            case BLOCKED -> problem = blockedProblem(free(entryOwners) ? chamberOwners : (rd.entryScan().valid() ? entryOwners : chamberOwners));
            default -> problem = rd.bestFailure().problem() == null ? "" : rd.bestFailure().problem();
        }
        lane = chosen == null ? null : chosen.lane();
        laneProblem = problem;
        if (lane != null) {
            machine().setFlow(lane.flow());   // the layout decides the sequence; it is remembered only to settle an ambiguity
            claim(sl, lane);
            if (layoutPin != lane.flow()) { layoutPin = lane.flow(); setChanged(); }
        }
    }

    /** Take ownership of this lane's doors, and let go of doors this controller owned that are no longer part of it. Idempotent. */
    private void claim(ServerLevel sl, LaneAssembler.Lane l) {
        java.util.Set<BlockPos> now = new java.util.LinkedHashSet<>();
        for (BlockPos d : l.entryDoors()) now.add(d);
        for (BlockPos d : l.exitDoors()) now.add(d);
        for (BlockPos d : now) if (sl.getBlockEntity(d) instanceof BlockEntityGateDoor door) door.setOwner(equipmentId);
        if (!now.equals(claimed)) {
            // reconfigured (or first resolution since loading): doors this controller owned and no longer uses go back to nobody
            for (BlockPos d : everyDoorOfMine()) {
                if (!now.contains(d) && sl.getBlockEntity(d) instanceof BlockEntityGateDoor door && equipmentId != null && equipmentId.equals(door.owner())) door.setOwner(null);
            }
            claimed = now;
        }
    }

    /** May this controller drive {@code door}? Only its own, or one nobody could dispute (no other controller's geometry reaches it). */
    private boolean mayOperate(ServerLevel sl, BlockPos door) {
        return switch (ownerOf(sl, door).state()) {
            case ME -> true;
            case NONE, STALE -> uncontested(door);
            case OTHER_LIVE, UNKNOWN -> false;
        };
    }

    private boolean uncontested(BlockPos door) {
        for (BlockEntityGateReader r : ReaderIndex.near(level, door, 10)) if (r != this && r.reaches(door)) return false;
        return true;
    }

    /**
     * The controller is being removed: open the doors it was operating so nobody is left behind them, and release ownership.
     * It never touches a door another lane owns, however close.
     */
    void onControllerRemoved(ServerLevel sl) {
        for (BlockPos p : everyDoorOfMine()) {
            if (!mayOperate(sl, p)) continue;
            BlockGateDoor.setTarget(sl, p, true, 1);
            if (sl.getBlockEntity(p) instanceof BlockEntityGateDoor d && equipmentId != null && equipmentId.equals(d.owner())) d.setOwner(null);
        }
    }

    private void tick(ServerLevel sl) {
        long now = sl.getGameTime();
        GateMachine m = machine();
        ensureRecovered(now);
        refreshLane();
        registerIdentity(sl);
        reportBinding(sl);
        if (lane == null) {
            staffing = Staffing.NONE;
            desk = null;
            // Unknown geometry (or chunk not loaded): never guess. A lane that goes invalid while someone is
            // inside keeps its last door targets; the machine's own timeouts and recovery still apply on reload.
            if (m.phase() != GatePhase.OUT_OF_SERVICE && !"chunk not loaded".equals(laneProblem)) {
                Init.LOGGER.warn("[BorderLink] gate reader at {} is out of service: {}", worldPosition.toShortString(), laneProblem);
                m.setOutOfService(now);
            }
            applyEffects(sl);
            if (!"chunk not loaded".equals(laneProblem)) failOpen(sl); // never leave anyone behind closed doors
            sync();
            persistIfChanged();
            return;
        }
        resolveStaffing(sl);
        showStaffing(sl);
        m.setTimings(staffing == Staffing.NONE ? BorderLinkConfig.timings() : desk != null ? desk.timings().applyTo(BorderLinkConfig.timings()) : BorderLinkConfig.staffedTimings());
        enforceOps(sl, m, now, BorderLinkData.get(sl.getServer()));
        syncTerritory(sl, m);

        boolean powered = sl.hasNeighborSignal(worldPosition);
        if (powered != emergencyLatched) {
            emergencyLatched = powered;
            m.setEmergency(now, powered);
        }

        if (m.hasActiveTransaction()) {
            String changed = contextChange(BorderLinkData.get(sl.getServer()));
            if (changed != null) abortTransaction(sl, "definitions changed: " + changed);
        }
        if (!m.hasActiveTransaction()) txContext = null;
        if (m.verifying() && desk != null && walkedAway(sl, m)) m.passengerLeft(now);
        Observation obs = observe(sl, m);
        m.tick(now, obs);
        watchTailgate(sl, m, obs);
        applyEffects(sl);
        applySecurity(sl, m);
        driveOfficer(sl, m, now);
        reconcileDoors(sl, m);
        sync();
        persistIfChanged();
    }

    private String reportedBinding = null;

    /**
     * Tell the BMS when this gate is bound by hand (the territory system cannot classify it), and when that stops being true.
     * One string comparison per tick; the data is touched only when the binding changed.
     */
    private void reportBinding(ServerLevel sl) {
        if (equipmentId == null) return;
        String wanted = autoBound ? "" : checkpointId;
        if (wanted.equals(reportedBinding)) return;
        BorderLinkData.get(sl.getServer()).bms().setHandBound(equipmentId, wanted);
        reportedBinding = wanted;
    }

    /** Give this reader its identity (and detect a copied block) on its first tick, even before its lane is complete. */
    private void registerIdentity(ServerLevel sl) {
        if (registered) return;
        var original = EquipmentCopy.originalOf(sl, equipmentId, worldPosition);
        Equipment eq = EquipmentSync.register(sl, equipmentId, BuiltinEquipmentTypes.GATE, worldPosition);
        adoptIdentity(eq);
        original.ifPresent(o -> takeCopiedBinding(BorderLinkData.get(sl.getServer()), o, eq));
        registered = true;
    }

    /**
     * This block is a copy of {@code original}. It must not keep what the original was bound to for a place it does not stand in: a generated
     * (territory) binding is dropped so the next sync derives the copy's own, and a hand binding stays only in the same country as the original.
     */
    private void takeCopiedBinding(BorderLinkData data, Equipment original, Equipment copy) {
        if (checkpointId.isEmpty()) return;
        if (!autoBound && EquipmentCopy.keepsHandBinding(data, original, copy)) return;
        Init.LOGGER.info("[BorderLink] gate copied from {} to {}: not keeping the binding '{}'", original.id(), copy.id(), checkpointId);
        bind("", false);
        stampSeen = -1;   // derive the copy's own binding from where it stands
    }

    /**
     * Keep this gate's binding in step with the territory map. Cheap: one comparison of a version stamp per tick; the real
     * work happens only when the map or equipment changed, and never while the lane is busy (it retries when idle).
     */
    private void syncTerritory(ServerLevel sl, GateMachine m) {
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        if (lane == null) return;
        long stamp = data.territory().stamp();
        if (stamp == stampSeen || m.phase() != GatePhase.IDLE) return;

        Equipment eq = EquipmentSync.register(sl, equipmentId, BuiltinEquipmentTypes.GATE, worldPosition);
        adoptIdentity(eq);
        var f = lane.facing();
        BlockPos entryOutside = lane.entryDoors().get(0).relative(f.getOpposite(), 2);
        BlockPos exitOutside = lane.exitDoors().get(0).relative(f, 2);
        eq = eq.withApproach(entryOutside.getX(), entryOutside.getZ(), exitOutside.getX(), exitOutside.getZ());
        data.territory().equipment().update(eq);

        var plan = GateBindingPlanner.plan(data, eq, getBlockState().getValue(BlockGateReader.WIDTH), checkpointId, autoBound);
        if (!plan.checkpointId().equals(checkpointId) || plan.auto() != autoBound) bind(plan.checkpointId(), plan.auto());
        stampSeen = data.territory().stamp();
        tellPlacer(sl, plan.assignment(), data);
    }

    private void adoptIdentity(Equipment eq) {
        if (!eq.id().equals(equipmentId)) {
            equipmentId = eq.id();
            setChanged();
        }
    }

    private void tellPlacer(ServerLevel sl, Assignment a, BorderLinkData data) {
        if (placer == null) return;
        ServerPlayer p = sl.getServer().getPlayerList().getPlayer(placer);
        placer = null;
        if (p != null) p.displayClientMessage(EquipmentHints.forGate(a, data.definitions()), false);
        if (lane != null && lane.flow() == GateFlow.CHAMBER_SCAN && p != null) {
            // An administrator who has just built a chamber-reader gate gets its side walls closed for them (only into empty air).
            int placed = LaneSides.seal(sl, lane, worldPosition);
            if (placed > 0) p.displayClientMessage(Component.translatable("borderlink.hint.sides_sealed", placed), false);
        }
    }

    private TxContext captureContext(BorderLinkData data) {
        Checkpoint cp = data.definitions().checkpoint(checkpointId).orElse(null);
        if (cp == null) return null;
        Country from = data.definitions().country(cp.fromCountryId()).orElse(null);
        Country to = data.definitions().country(cp.toCountryId()).orElse(null);
        // {@code to} is null only for a departure to any country (#258).
        return from == null || (to == null && !cp.anyDestination()) ? null : new TxContext(cp, from, to);
    }

    /** What, if anything, differs from the definitions this transaction was accepted under (null = nothing). */
    private String contextChange(BorderLinkData data) {
        if (txContext == null) return "no context was captured";
        var d = data.definitions();
        var cpOld = txContext.checkpoint();
        var cp = d.checkpoint(cpOld.id()).orElse(null);
        if (cp == null) return "checkpoint " + cpOld.id() + " is gone";
        if (!cp.equals(cpOld)) return "checkpoint " + cpOld.id() + " was edited";
        for (var old : java.util.stream.Stream.of(txContext.from(), txContext.to()).filter(java.util.Objects::nonNull).toList()) {
            var now = d.country(old.id()).orElse(null);
            if (now == null) return "country " + old.id() + " is gone";
            if (!now.equals(old)) return "country " + old.id() + " was edited";
        }
        return null;
    }

    /** Recovery of persisted state must precede any other use of the machine, including a tap before the first tick. */
    private void ensureRecovered(long now) {
        if (!recovered) {
            boolean hadTransaction = machine().hasActiveTransaction();
            machine().recover(now);
            recovered = true;
            justRecovered = hadTransaction;
            // A persisted emergency must be re-evaluated against the *current* power state, otherwise a gate that
            // was powered when the server stopped stays in emergency forever after the power source is gone.
            emergencyLatched = machine().phase() == GatePhase.EMERGENCY;
        }
    }

    /** Fail safe for broken geometry: open every door this lane owns so nobody is trapped. Idempotent; never touches another lane's doors. */
    private void failOpen(ServerLevel sl) {
        int t = BorderLinkConfig.timings().doorTicks();
        for (BlockPos p : everyDoorOfMine()) {
            if (!mayOperate(sl, p)) continue;
            BlockGateDoor.setTarget(sl, p, true, t);
            BlockGateDoor.settleIfStuck(sl, p);
        }
    }

    /** How many times the controller state was marked for saving; the persistence GameTest reads it (the chunk's own flag is shared with every other block change and save). */
    private int controllerDirtyMarks;
    private boolean markingControllerState;

    public int controllerDirtyMarks() { return controllerDirtyMarks; }

    @Override
    public void setChanged() {
        super.setChanged();
        if (markingControllerState) controllerDirtyMarks++;
    }

    /** Controller state lives only in this block entity; without setChanged() its chunk may not be written at all. */
    private void persistIfChanged() {
        GateMachine.Snapshot now = machine().snapshot();
        if (!now.equals(lastPersisted)) {
            lastPersisted = now;
            markingControllerState = true;
            try {
                setChanged();
            } finally {
                markingControllerState = false;
            }
        }
    }

    private static AABB aabb(Box b) {
        return new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
    }

    private List<LivingEntity> occupants(ServerLevel sl) {
        if (lane == null) refreshLane();
        if (lane == null) return List.of();
        return sl.getEntitiesOfClass(LivingEntity.class, aabb(lane.layout().chamber()), LaneEntityFilter::counts);
    }

    private Observation observe(ServerLevel sl, GateMachine m) {
        var layout = lane.layout();
        boolean present = false;
        Zone zone = Zone.OTHER;
        UUID bound = m.playerId();
        if (bound != null && m.hasActiveTransaction()) {
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(bound);
            if (p == null) {
                var e = sl.getEntity(bound); // also finds players that are in the level but not in the PlayerList
                p = e instanceof ServerPlayer s ? s : null;
            }
            if (p != null && p.isAlive() && !p.isSpectator() && p.level() == sl) {
                present = true;
                zone = layout.zoneOf(p.getX(), p.getY(), p.getZ());
            }
        }
        boolean entryBlocked = !sl.getEntitiesOfClass(LivingEntity.class, aabb(layout.entryCell()), LaneEntityFilter::counts).isEmpty();
        boolean exitBlocked = !sl.getEntitiesOfClass(LivingEntity.class, aabb(layout.exitCell()), LaneEntityFilter::counts).isEmpty();
        List<LivingEntity> inside = occupants(sl);
        int players = (int) inside.stream().filter(e -> e instanceof Player).count();
        return new Observation(present, zone, inside.size(), entryBlocked, exitBlocked,
                doorsSettled(sl, lane.entryDoors(), m.entryTarget()), doorsSettled(sl, lane.exitDoors(), m.exitTarget()), players);
    }

    /** True when every door block of the side is in the settled phase matching the commanded target (read from the world, not assumed). */
    private static boolean doorsSettled(ServerLevel sl, Iterable<BlockPos> doors, DoorTarget target) {
        DoorPhase want = target == DoorTarget.OPEN ? DoorPhase.OPEN : DoorPhase.CLOSED;
        for (BlockPos p : doors) {
            var s = sl.getBlockState(p);
            if (!(s.getBlock() instanceof BlockGateDoor) || s.getValue(BlockGateDoor.PHASE) != want) return false;
        }
        return true;
    }

    /** The Border Management System's safe reset and closure/maintenance override, applied from the tick and again at the moment of a tap. */
    private void enforceOps(ServerLevel sl, GateMachine m, long now, BorderLinkData bms) {
        if (equipmentId != null && bms.bms().consumeReset(equipmentId)) {
            m.adminReset(now);                // a safe reset: nobody is trapped, nothing is recorded as crossed
            applyEffects(sl);
        }
        BmsState.Ops ops = bms.bms().opsOf(equipmentId);
        if (ops != BmsState.Ops.NORMAL) {
            // Closed or in maintenance by an administrator: the same safe out-of-service behaviour as broken geometry
            // (doors shut when empty, entry opens if someone is inside), with its own message and recorded reason.
            m.setOutOfService(now, ops == BmsState.Ops.CLOSED ? Status.CLOSED_BY_ADMIN : Status.MAINTENANCE, ops == BmsState.Ops.CLOSED ? "closed_by_admin" : "maintenance");
            applyEffects(sl);
        } else if (equipmentId != null && bms.bms().scheduleOf(equipmentId).map(s -> !s.isOpen(sl.getDayTime())).orElse(false)) {
            // Outside the gate's daily opening hours: the same safe closure (doors shut when empty, nobody inside is trapped). An
            // administrator's own closure or maintenance (above) always takes precedence over the schedule.
            m.setOutOfService(now, Status.CLOSED_BY_SCHEDULE, "closed_by_schedule");
            applyEffects(sl);
        } else if (staffing == Staffing.UNSTAFFED || staffing == Staffing.MISALIGNED || staffing == Staffing.LEGACY) {
            // A booth without an officer at its desk (or with a desk that does not serve this lane) is unavailable, with the same safe
            // behaviour as any other closure: doors shut when empty, the entry opens if someone is inside, a running attempt ends as a fault.
            m.setOutOfService(now, Status.UNSTAFFED, "unstaffed");
            applyEffects(sl);
        } else if (m.phase() == GatePhase.OUT_OF_SERVICE) {
            m.clearOutOfService(now);
        }
    }

    /** Find this lane's booth desk (the cell beside the reader, away from the lane) and read its state. */
    private void resolveStaffing(ServerLevel sl) {
        BlockPos dp = BlockBoothDesk.deskPos(worldPosition, getBlockState());
        if (!sl.isLoaded(dp)) return;   // keep what was known: a neighbouring chunk that is not loaded says nothing about the desk
        BlockState ds = sl.getBlockState(dp);
        desk = null;
        if (!(ds.getBlock() instanceof BlockBoothDesk)) {
            staffing = legacyDesk(sl) ? Staffing.LEGACY : Staffing.NONE;
            return;
        }
        boolean aligned = lane != null && lane.flow() == GateFlow.ENTRY_SCAN && ds.getValue(BlockBoothDesk.FACING) == BlockBoothDesk.passengerSide(getBlockState());
        if (!aligned) { staffing = Staffing.MISALIGNED; return; }
        desk = sl.getBlockEntity(dp) instanceof BlockEntityBoothDesk d ? d : null;
        staffing = desk != null && desk.staffed() ? Staffing.STAFFED : Staffing.UNSTAFFED;
    }

    /** How far (blocks, horizontally) a passenger may step from the desk while the officer deals with them. */
    static final double WALK_AWAY = 4.0;

    /** The passenger being served is online and in this level but has walked away from the desk. */
    private boolean walkedAway(ServerLevel sl, GateMachine m) {
        UUID bound = m.playerId();
        if (bound == null) return false;
        var e = sl.getEntity(bound);
        if (!(e instanceof ServerPlayer p) || !p.isAlive()) return false;   // gone altogether: the machine's own disconnect path handles it
        double dx = p.getX() - (desk.getBlockPos().getX() + 0.5), dz = p.getZ() - (desk.getBlockPos().getZ() + 0.5);
        return dx * dx + dz * dz > WALK_AWAY * WALK_AWAY;
    }

    /** A desk in the first staffed-booth layout's place: one cell behind this chamber-layout reader, against the direction of travel. */
    private boolean legacyDesk(ServerLevel sl) {
        if (lane == null || lane.flow() != GateFlow.CHAMBER_SCAN) return false;
        BlockPos behind = worldPosition.relative(getBlockState().getValue(BlockGateReader.FACING).getOpposite());
        return sl.isLoaded(behind) && sl.getBlockState(behind).getBlock() instanceof BlockBoothDesk;
    }

    /** True when this lane is out of service because its booth was built by the first staffed-booth layout and must be rebuilt. */
    public boolean legacyBooth() { return staffing == Staffing.LEGACY; }

    /** The reader takes the look of the booth's corner while a desk stands beside it, and its own look again when the desk is gone. */
    private void showStaffing(ServerLevel sl) {
        BlockState st = getBlockState();
        // only the current layout's corner looks like a counter section; a legacy booth's reader keeps its own look
        boolean booth = (staffing == Staffing.STAFFED || staffing == Staffing.UNSTAFFED || staffing == Staffing.MISALIGNED) && !st.getValue(BlockGateReader.BOOTH);
        if (st.getValue(BlockGateReader.STAFFED) != booth) sl.setBlock(worldPosition, st.setValue(BlockGateReader.STAFFED, booth), net.minecraft.world.level.block.Block.UPDATE_ALL);
    }

    /**
     * Tell the officer what the lane is doing. Purely presentational: the machine has already decided, and the officer only shows it. The
     * whole inspection (hand-over, inspection, stamp, return of the passport) runs for exactly as long as the lane is verifying, with
     * the entry still shut, and anything that ends the attempt early (the passenger leaves, an emergency, a closure, a restart) ends the
     * animation with it.
     */
    private void driveOfficer(ServerLevel sl, GateMachine m, long now) {
        ImmigrationOfficer o = staffing == Staffing.STAFFED && desk != null ? desk.officer() : null;
        if (o == null) { quickStart = -1; shownApproved = false; return; }
        BoothTimings bt = desk.timings();   // this booth's own inspection length, when its administrator set one
        if (m.verifying() && m.hasActiveTransaction() && boothPassengerId >= 0) {
            long start = m.phaseSince();
            o.showInspection(bt, false, start, boothPassengerId, boothProxy);
            var verdict = m.pendingVerdict();   // empty until the officer has read the passport; then the stamp shows what the lane decided
            o.showVerdict(verdict.isEmpty() ? Choreography.Verdict.PENDING : verdict.get() ? Choreography.Verdict.APPROVED : Choreography.Verdict.REFUSED);
            if (verdict.isPresent() && verdict.get()) shownApproved = true;
            cues(sl, o, Choreography.Plan.accepted(bt), start, now, verdict.orElse(null));
            quickStart = -1;
            return;
        }
        if (quickStart >= 0 && boothPassengerId >= 0) {
            Choreography.Plan q = Choreography.Plan.quickRefusal(bt);
            if (now - quickStart < q.total()) {
                o.showInspection(bt, true, quickStart, boothPassengerId, boothProxy);
                o.showVerdict(Choreography.Verdict.REFUSED);
                cues(sl, o, q, quickStart, now, Boolean.FALSE);
                return;
            }
        }
        if (shownApproved && m.phase() == GatePhase.IDLE && !Status.READY.equals(m.statusKey()) && BorderLinkConfig.audioEnabled()) {
            // The stamp said approved but the approval no longer held when the entry was due to open (revoked, or policy changed, while the
            // officer was stamping and returning the passport): the lane refused it and keeps the door shut. The officer says so.
            sl.playSound(null, o.blockPosition(), BorderLinkSounds.REFUSED.get(), SoundSource.NEUTRAL, 0.9F * BorderLinkConfig.audioVolume(), 1.0F);
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.ANGRY_VILLAGER, o.getX(), o.getY() + 1.9, o.getZ(), 3, 0.2, 0.1, 0.2, 0.0);
        }
        shownApproved = false;
        quickStart = -1;
        boothPassengerId = -1;
        boothProxy = ItemStack.EMPTY;
        o.clearInspection();
    }

    /** The sounds and puffs of one inspection: page turns at the hand-over and the return, and the stamp when it lands. */
    private void cues(ServerLevel sl, ImmigrationOfficer o, Choreography.Plan plan, long start, long now, Boolean approved) {
        if (!BorderLinkConfig.audioEnabled()) return;
        long age = now - start;
        float vol = BorderLinkConfig.audioVolume();
        if (age == 1 || age == plan.handover() + plan.inspect() + plan.stamp()) {
            sl.playSound(null, o.blockPosition(), BorderLinkSounds.PAPER_SLIDE.get(), SoundSource.NEUTRAL, 0.7F * vol, 1.0F);
        }
        if (plan.inspect() > 0 && age == plan.handover() + 2) {
            sl.playSound(null, o.blockPosition(), BorderLinkSounds.SCANNER_CHIRP.get(), SoundSource.NEUTRAL, 0.6F * vol, 1.0F);
        }
        if (age >= Math.ceil(plan.impactAge()) && impactPlayedFor != start && approved != null) {
            impactPlayedFor = start;
            sl.playSound(null, o.blockPosition(), BorderLinkSounds.STAMP.get(), SoundSource.NEUTRAL, 0.9F * vol, 1.0F);
            sl.sendParticles(approved ? net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER : net.minecraft.core.particles.ParticleTypes.ANGRY_VILLAGER,
                    o.getX() + o.getLookAngle().x * 0.6, o.getY() + 1.0, o.getZ() + o.getLookAngle().z * 0.6, approved ? 4 : 1, 0.15, 0.1, 0.15, 0.0);
        }
    }

    private void reconcileDoors(ServerLevel sl, GateMachine m) {
        int t = BorderLinkConfig.timings().doorTicks();
        int accent = syncLook != null ? syncLook.colour() : -1; // cosmetic only: the governing country's accent on the housings
        int led = GateLed.mode(m.statusKey(), m.phase().name());
        // At a staffed booth the gate shows the officer's decision as the stamp comes down, before the door moves: green to come through, red if not.
        var stamped = m.verifying() ? m.pendingVerdict() : java.util.Optional.<Boolean>empty();
        if (stamped.isPresent()) led = stamped.get() ? GateLed.GRANTED : GateLed.REFUSED;
        // The security alarm LED only shows while it cannot contradict a green "go": with admissions paused always, otherwise only while the entry is not open.
        if (securityOutput(sl).visual() && (BorderLinkConfig.securityPauseAdmissions() || m.entryTarget() != DoorTarget.OPEN)) led = BorderLinkConfig.securitySteadyRed() ? GateLed.ALARM_STEADY : GateLed.ALARM;
        int period = (int) Math.max(10, Math.min(40, Math.round(20.0 / BorderLinkConfig.securityFlashHz())));
        long ledFrom = led == GateLed.ALARM || led == GateLed.ALARM_STEADY ? securityOutput(sl).visualFrom() : 0;
        boolean moved = false;
        for (BlockPos p : lane.entryDoors()) {
            moved |= BlockGateDoor.setTarget(sl, p, m.entryTarget() == DoorTarget.OPEN, t);
            BlockGateDoor.settleIfStuck(sl, p);
            if (sl.getBlockEntity(p) instanceof BlockEntityGateDoor d) { d.setAccent(accent); d.setLed(led); d.setLedPeriod(period); d.setLedFrom(ledFrom); }
        }
        if (moved) motorSound(sl, lane.entryDoors().get(0), m.entryTarget() == DoorTarget.OPEN);
        moved = false;
        for (BlockPos p : lane.exitDoors()) {
            moved |= BlockGateDoor.setTarget(sl, p, m.exitTarget() == DoorTarget.OPEN, t);
            BlockGateDoor.settleIfStuck(sl, p);
            if (sl.getBlockEntity(p) instanceof BlockEntityGateDoor d) { d.setAccent(accent); d.setLed(led); d.setLedPeriod(period); d.setLedFrom(ledFrom); }
        }
        if (moved) motorSound(sl, lane.exitDoors().get(0), m.exitTarget() == DoorTarget.OPEN);
    }

    // ------------------------------------------------------------------ security alarm (#65)

    /** What this lane's security incidents ask of the equipment right now. Read only: the incident itself is the ledger event. */
    private AlarmBoard.Output securityOutput(ServerLevel sl) {
        if (equipmentId == null || !BorderLinkConfig.securityOutputsEnabled()) return AlarmBoard.Output.IDLE;
        return SecurityAlarms.board().forLane(equipmentId, sl.getGameTime());
    }

    /** True while two players stand in the chamber at once (a tailgater, #259). */
    private boolean tailgating;

    /**
     * Two people in the chamber is a security incident (#259), recorded once each time a second player comes in, not on every tick they stay.
     * It goes through the ledger like every other security incident (#65): the recorder notifies the staff, the lane's alarm follows the recorded
     * event, and the console queue lists it for acknowledgement.
     */
    private void watchTailgate(ServerLevel sl, GateMachine m, Observation o) {
        boolean two = o.chamberPlayers() >= 2;
        java.util.Set<UUID> nowInside = new java.util.HashSet<>();
        Player joined = null;
        for (LivingEntity e : occupants(sl)) {
            if (!(e instanceof Player p)) continue;
            nowInside.add(p.getUUID());
            if (joined == null && !p.getUUID().equals(m.playerId()) && !playersInChamber.contains(p.getUUID())) joined = p;
        }
        playersInChamber.clear();
        playersInChamber.addAll(nowInside);
        if (two && !tailgating && equipmentId != null && checkpointId != null) recordTailgate(sl, m, joined);
        tailgating = two;
    }

    /**
     * Records the tailgating incident against the player who came in second: the one who was not in the chamber the tick before and is not the
     * passenger the gate is processing (falling back to any other player when nobody newly arrived). A tailgater presents no passport, so the event
     * carries no passport at all: nothing is invented for the record, and its passport fields stay empty.
     */
    private void recordTailgate(ServerLevel sl, GateMachine m, Player joined) {
        Player tailgater = joined;
        if (tailgater == null) {
            for (LivingEntity e : occupants(sl)) {
                if (e instanceof Player p && !p.getUUID().equals(m.playerId())) { tailgater = p; break; }
            }
        }
        if (tailgater == null) return;
        final Player who = tailgater;
        var meta = BorderRecorder.metaFor(BorderLinkData.get(sl.getServer()), equipmentId, checkpointId, null, who.getGameProfile().getName());
        meta.ifPresent(mt -> BorderRecorder.record(sl.getServer(), BorderRecorder.build(mt, null, who.getUUID(), null, equipmentId,
                Outcome.REFUSED, SecurityAlarm.TAILGATING_REASON, System.currentTimeMillis())));
    }

    /** The players inside the chamber on the previous tick, so a newcomer is told apart from someone already there (transient). */
    private final java.util.Set<UUID> playersInChamber = new java.util.HashSet<>();

    /** Per tick: apply the admission pause and show the (public, reason-only) hint once per incident. */
    private void applySecurity(ServerLevel sl, GateMachine m) {
        AlarmBoard.Output out = securityOutput(sl);
        m.setAdmissionHold(out.visual() && BorderLinkConfig.securityPauseAdmissions());
        long now = sl.getGameTime();
        // Optional fallback (off by default): a lane with no sounder of its own sounds the same custom cue from the reader. Never both at once.
        if (out.audible() && now % BlockEntitySecurityDevice.BEAT_TICKS == 0 && BorderLinkConfig.securityReaderFallbackSound() && BorderLinkConfig.audioEnabled()
                && !SecurityAlarms.servedBySounder(equipmentId, checkpointId == null || checkpointId.isEmpty() ? AutoCheckpoints.idFor(equipmentId) : checkpointId, now)) {
            float vol = BorderLinkConfig.audioVolume() * BorderLinkConfig.securitySounderVolume() * (BorderLinkConfig.securitySounderRange() / 16F);
            if (vol > 0F) sl.playSound(null, worldPosition, BorderLinkSounds.SECURITY_ALARM.get(), SoundSource.BLOCKS, vol, 1.0F);
        }
        if (out.visual() && out.visualUntil() != alarmHintFor) {
            alarmHintFor = out.visualUntil();
            Component msg = Component.literal("\u26A0 ").append(Component.translatable(out.kind().translationKey()));   // the reason only: no names, no document identifiers
            for (ServerPlayer p : sl.players()) {
                if (p.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 12 * 12) p.displayClientMessage(msg, true);
            }
        }
    }

    /** True while this lane's security incident output (flashing LEDs, admission pause) is running. */
    public boolean securityAlarmActive() { return level instanceof ServerLevel sl && securityOutput(sl).visual(); }

    /** The output this lane's incidents currently ask of its equipment (for tests and tools). */
    public AlarmBoard.Output securityOutput() { return level instanceof ServerLevel sl ? securityOutput(sl) : AlarmBoard.Output.IDLE; }

    /** One motor sound per door line per movement (a real edge), never per tick; a lane restored from disk starts from the doors' actual phases, so it is silent. */
    private void motorSound(ServerLevel sl, BlockPos at, boolean opening) {
        if (!BorderLinkConfig.audioEnabled()) return;
        sl.playSound(null, at, BorderLinkSounds.DOOR_MOTOR.get(), SoundSource.BLOCKS, 0.7F * BorderLinkConfig.audioVolume(), opening ? 1.0F : 0.82F);
    }

    // ------------------------------------------------------------------ effects

    private void applyEffects(ServerLevel sl) {
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        for (Effect e : machine().drainEffects()) {
            if (e instanceof Effect.Notify n) {
                ServerPlayer p = sl.getServer().getPlayerList().getPlayer(n.player());
                if (p != null) {
                    Component msg = Component.translatable(n.key(), n.args().toArray());
                    p.displayClientMessage(n.refusal() ? Component.literal("✖ ").append(msg) : Component.literal("✔ ").append(msg), true);
                    p.sendSystemMessage(msg);
                }
            } else if (e instanceof Effect.PlayCue c) {
                if (BorderLinkConfig.audioEnabled()) {
                    var sound = switch (c.cue()) {
                        case SCAN_ACCEPTED -> BorderLinkSounds.SCAN_ACK.get();
                        case APPROVED -> BorderLinkSounds.APPROVED.get();
                        case SCAN_REFUSED, REFUSED -> BorderLinkSounds.REFUSED.get();
                    };
                    sl.playSound(null, worldPosition, sound, SoundSource.BLOCKS, BorderLinkConfig.audioVolume(), 1.0F);
                }
            } else if (e instanceof Effect.RecordCrossing rc) {
                recordCrossing(sl, data, rc);
            } else if (e instanceof Effect.ScanRefused sr) {
                if (txMeta != null) {
                    BorderRecorder.record(sl.getServer(), withInfo(BorderRecorder.build(txMeta, sr.attemptId(), sr.playerId(), sr.passportId(), txMeta.equipmentId(),
                            Outcome.REFUSED, sr.reason().name().toLowerCase(java.util.Locale.ROOT), System.currentTimeMillis()), lastDecision == null ? null : lastDecision.info()));
                }
            } else if (e instanceof Effect.TransactionEnded te) {
                Init.LOGGER.debug("[BorderLink] {} tx {} ended: {}", worldPosition.toShortString(), te.txId(), te.outcome());
                recordEnded(sl, data, te);
            }
        }
        justRecovered = false;
        if (!machine().hasActiveTransaction() && txMeta != null) { txMeta = null; setChanged(); }
    }

    /** Every attempt that ends without a crossing becomes one event of the matching kind. A completed one was recorded by {@link #recordCrossing}. */
    private void recordEnded(ServerLevel sl, BorderLinkData data, Effect.TransactionEnded te) {
        if (te.outcome() == TxOutcome.COMPLETED) return;
        BorderRecorder.Meta meta = txMeta;
        // Only what was captured when the attempt was accepted may describe it. Without it (an attempt from before this was
        // persisted) nothing is invented from today's binding, and a gate that is not the one that accepted it (a copy that
        // inherited a saved transaction) records nothing: a missing event is honest, a misattributed one is not.
        if (meta == null) { Init.LOGGER.warn("[BorderLink] attempt {} at {} ended ({}) without recorded context; no event written", te.txId(), worldPosition.toShortString(), te.outcome()); return; }
        if (meta.equipmentId() != null && !meta.equipmentId().equals(equipmentId)) { Init.LOGGER.warn("[BorderLink] attempt {} belongs to another gate identity; no event written here", te.txId()); return; }
        Outcome outcome;
        String reason;
        switch (te.outcome()) {
            case REFUSED -> { outcome = Outcome.REFUSED; reason = te.detail(); }
            case TIMED_OUT -> { outcome = Outcome.ABANDONED; reason = te.detail().isEmpty() ? "timed_out" : te.detail(); }
            case DISCONNECTED -> { outcome = Outcome.INTERRUPTED; reason = te.detail().isEmpty() ? "player_left" : te.detail(); }
            case INTERRUPTED -> { outcome = Outcome.INTERRUPTED; reason = justRecovered ? "server_restart" : "interrupted"; }
            case FAULT -> { outcome = Outcome.INTERRUPTED; reason = te.detail().isEmpty() ? "fault" : te.detail(); }
            default -> { outcome = Outcome.INTERRUPTED; reason = te.detail().isEmpty() ? "reset" : te.detail(); }
        }
        UUID passport = te.passportId() != null ? te.passportId() : meta.passportId();
        // A refusal at the chamber carries the decision that refused it; any other end carries what was approved, if anything was.
        var info = outcome == Outcome.REFUSED && lastDecision != null && !lastDecision.approved() ? lastDecision.info() : txApproval;
        BorderRecorder.record(sl.getServer(), withInfo(BorderRecorder.build(meta, te.txId(), te.playerId(), passport, meta.equipmentId(), outcome, reason, System.currentTimeMillis()), info));
    }

    /** The immigration details of a decision on an event. The stay limit and the authorization only mean something on a completed entry or an explained refusal. */
    private static BorderEvent withInfo(BorderEvent e, io.github.alexpitcher.borderlink.core.policy.DecisionInfo info) {
        if (info == null) return e;
        return e.withDecision(info.policyRevision(), info.basis(), info.authorizationId(), e.outcome() == Outcome.CLEARED ? info.stayUntilMillis() : 0);
    }

    private void recordCrossing(ServerLevel sl, BorderLinkData data, Effect.RecordCrossing rc) {
        // The record describes the transaction as it was accepted, not whatever the binding is now.
        TxContext ctx = txContext;
        BorderRecorder.Meta meta = txMeta;
        if (ctx == null || meta == null || (meta.equipmentId() != null && !meta.equipmentId().equals(equipmentId))) {
            Init.LOGGER.error("[BorderLink] crossing {} not recorded: transaction context missing or not this gate's", rc.txId());
            return;
        }
        // An anonymous admission (open borders, no document required) has no passport: the ledger records it, the passport-keyed
        // compatibility log has nothing to say about it.
        var crossing = rc.passportId() == null ? null
                : new CrossingRecord(rc.txId(), rc.passportId(), rc.playerId(), ctx.checkpoint().id(), ctx.from().id(), ctx.to() == null ? "" : ctx.to().id(), sl.getGameTime());
        var event = withInfo(BorderRecorder.build(meta, rc.txId(), rc.playerId(), rc.passportId(), meta.equipmentId(), Outcome.CLEARED, "", System.currentTimeMillis()), txApproval);
        // Ledger and compatibility log together, then ONE durable save before anyone is told: a completed crossing survives a crash
        // (not the next world save), and never exists in one store without the other.
        boolean fresh = BorderRecorder.commitCleared(data, crossing, BorderLinkConfig.retention(), event);
        if (fresh) BorderLinkData.flush(sl.getServer());
        else Init.LOGGER.debug("[BorderLink] duplicate crossing {} ignored", rc.txId());
        // Presentation only, after the durable commit: a welcome never changes what is recorded, and nothing here can fail the crossing.
        if (WelcomePolicy.shouldWelcome(event.clearance(), event.outcome(), fresh, BorderLinkConfig.welcomeEnabled())) welcome(sl, data, rc.playerId(), ctx.to().id());
    }

    /** Greet the player who has just been cleared to enter {@code countryId}: the country's own languages first, plus a soft chime. */
    /** Test hook: told (player, country id) whenever a welcome is issued. Null in production. */
    public static final java.util.List<java.util.function.BiConsumer<UUID, String>> WELCOME_OBSERVERS = new java.util.concurrent.CopyOnWriteArrayList<>();

    private void welcome(ServerLevel sl, BorderLinkData data, UUID playerId, String countryId) {
        for (var obs : WELCOME_OBSERVERS) obs.accept(playerId, countryId);
        try {
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(playerId);
            var country = data.definitions().country(countryId);
            if (p == null || country.isEmpty()) return;
            BorderLinkNet.send(p, new BorderLinkNet.WelcomeMessage(Look.of(country.get())));
            if (BorderLinkConfig.audioEnabled()) p.playNotifySound(BorderLinkSounds.WELCOME.get(), SoundSource.PLAYERS, 0.8F * BorderLinkConfig.audioVolume(), 1.0F);
        } catch (RuntimeException presentationOnly) {
            Init.LOGGER.warn("[BorderLink] welcome for {} failed: {}", countryId, presentationOnly.toString());
        }
    }

    // ------------------------------------------------------------------ persistence + sync

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("checkpoint", checkpointId);
        if (!laneLabel.isEmpty()) tag.putString("lane_label", laneLabel);
        tag.putBoolean("auto_bound", autoBound);
        if (equipmentId != null) tag.putUUID("equipment", equipmentId);
        if (layoutPin != null) tag.putString("layout", layoutPin.name());
        if (txMeta != null) {
            CompoundTag m = new CompoundTag();
            m.putString("cp", txMeta.checkpointId()); m.putString("cp_name", txMeta.checkpointName());
            m.putString("from", txMeta.fromCountryId()); m.putString("to", txMeta.toCountryId()); m.putString("authority", txMeta.authorityCountryId());
            m.putString("clearance", txMeta.clearance().name()); m.putString("player", txMeta.playerName());
            m.putString("serial", txMeta.passportSerial()); m.putString("passport_country", txMeta.passportCountryId());
            if (txMeta.passportId() != null) m.putUUID("passport", txMeta.passportId());
            if (txMeta.equipmentId() != null) m.putUUID("equipment", txMeta.equipmentId());
            tag.put("tx_meta", m);
        }
        if (machine != null) tag.put("gate", DataNbt.write(machine.snapshot()));
        else if (loadedSnapshot != null) tag.put("gate", DataNbt.write(loadedSnapshot));
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        checkpointId = tag.getString("checkpoint");
        laneLabel = io.github.alexpitcher.borderlink.core.gate.OverheadInfo.cleanLabel(tag.getString("lane_label")) == null ? ""
                : io.github.alexpitcher.borderlink.core.gate.OverheadInfo.cleanLabel(tag.getString("lane_label"));
        autoBound = tag.getBoolean("auto_bound") && !checkpointId.isEmpty();
        equipmentId = tag.hasUUID("equipment") ? tag.getUUID("equipment") : null;
        layoutPin = null;
        try { if (tag.contains("layout")) layoutPin = GateFlow.valueOf(tag.getString("layout")); } catch (IllegalArgumentException unreadable) { /* resolved again */ }
        legacyLayout = layoutPin == null;
        claimed = null;
        txMeta = null;
        if (tag.contains("tx_meta")) {
            CompoundTag m = tag.getCompound("tx_meta");
            try {
                txMeta = new BorderRecorder.Meta(m.getString("cp"), m.getString("cp_name"), m.getString("from"), m.getString("to"), m.getString("authority"),
                        io.github.alexpitcher.borderlink.core.model.Clearance.valueOf(m.getString("clearance")), m.getString("player"), m.getString("serial"), m.getString("passport_country"),
                        m.hasUUID("passport") ? m.getUUID("passport") : null, m.hasUUID("equipment") ? m.getUUID("equipment") : null);
            } catch (IllegalArgumentException ignored) { /* damaged: the attempt is then attributed to the current binding */ }
        }
        if (tag.contains("gate")) {
            // Machine is created lazily with the persisted snapshot, then recover() runs on its first tick.
            loadedSnapshot = DataNbt.readGate(tag.getCompound("gate"), 0);
            lastPersisted = loadedSnapshot;
            machine = null;
            recovered = false;
        }
    }

    private void sync() {
        if (level == null || level.isClientSide || machine == null) return;
        String title = level instanceof ServerLevel sl
                ? BorderLinkData.get(sl.getServer()).definitions().checkpoint(checkpointId).map(Checkpoint::displayName).orElse("") : "";
        String phase = machine.phase().name();
        Look look = level instanceof ServerLevel sl2 ? lookFor(BorderLinkData.get(sl2.getServer())) : null;
        if (!machine.statusKey().equals(syncKey) || !machine.statusArgs().equals(syncArgs) || !phase.equals(syncPhase)
                || !title.equals(syncTitle) || !Objects.equals(look, syncLook)) {
            syncLook = look;
            syncKey = machine.statusKey();
            syncArgs = machine.statusArgs();
            syncPhase = phase;
            syncTitle = title;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    /**
     * The country whose authority runs this gate presents itself on the display: its checkpoint's authority, whether the
     * checkpoint was generated from the map or bound by hand. An unbound gate shows the generic display.
     */
    private Look lookFor(BorderLinkData data) {
        var byAuthority = data.definitions().checkpoint(checkpointId)
                .flatMap(cp -> data.definitions().country(cp.authorityCountryId())).map(Look::of);
        if (byAuthority.isPresent()) return byAuthority.get();
        // Not (yet) a border crossing: a gate that still needs a direction presents itself as the country it stands in.
        if (!(level instanceof ServerLevel sl)) return null;
        long stamp = data.territory().stamp();
        if (stamp == homeLookStamp && data.definitions() == homeLookDefs) return homeLook;      // the map has not changed: no need to look the position up again every tick
        homeLookStamp = stamp;
        homeLookDefs = data.definitions();
        return homeLook = data.territory().equipment().at(EquipmentSync.dimensionOf(sl), worldPosition.getX(), worldPosition.getY(), worldPosition.getZ())
                .map(eq -> BorderLinkServices.equipmentTypes().assign(data.territory().map(), eq, id -> data.definitions().country(id).isPresent()))
                .flatMap(a -> a instanceof Assignment.Unassigned u && u.location() != null && !u.location().isEmpty() ? data.definitions().country(u.location()) : java.util.Optional.empty())
                .map(Look::of).orElse(null);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        if (syncLook != null) t.put("look", LookNbt.write(syncLook));
        // Everyone tracking the block receives this: a refusal is public only as "not cleared" (see PublicStatus); the passenger gets the reason privately.
        t.putString("status", io.github.alexpitcher.borderlink.core.gate.PublicStatus.key(syncKey));
        t.putString("phase", syncPhase);
        t.putString("title", syncTitle);
        var l = new net.minecraft.nbt.ListTag();
        for (String a : io.github.alexpitcher.borderlink.core.gate.PublicStatus.args(syncKey, syncArgs)) l.add(net.minecraft.nbt.StringTag.valueOf(a));
        t.put("args", l);
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // client-side mirror
    public String displayKey() { return syncKey; }

    public List<String> displayArgs() { return syncArgs; }

    public String displayPhase() { return syncPhase; }

    public String displayTitle() { return syncTitle; }

    /** The governing country's presentation, or null for the generic display. */
    public Look displayLook() { return syncLook; }

    /**
     * Incremental updates (sent whenever the status changes) arrive here. Forge's default routes them to
     * {@code load()}, which only understands the persisted format, so the live display would never change after
     * the chunk was first sent; route them to {@link #handleUpdateTag} like a chunk-load update.
     */
    @Override
    public void onDataPacket(net.minecraft.network.Connection net, ClientboundBlockEntityDataPacket pkt) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) handleUpdateTag(tag);
    }

    @Override
    public void handleUpdateTag(CompoundTag t) {
        syncLook = t.contains("look") ? LookNbt.read(t.getCompound("look")) : null;
        syncKey = t.getString("status").isEmpty() ? Status.READY : t.getString("status");
        syncPhase = t.getString("phase");
        syncTitle = t.getString("title");
        List<String> a = new ArrayList<>();
        var l = t.getList("args", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) a.add(l.getString(i));
        syncArgs = a;
    }

    /** Which entities count as people in the lane: players and mobs, not armour stands, items or projectiles. */
    static final class LaneEntityFilter {
        static boolean counts(LivingEntity e) {
            return e.isAlive() && !e.isSpectator() && (e instanceof Player || e instanceof Mob) && !(e instanceof ImmigrationOfficer);
        }
    }
}
