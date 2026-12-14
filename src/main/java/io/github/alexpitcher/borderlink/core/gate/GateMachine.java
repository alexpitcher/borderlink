package io.github.alexpitcher.borderlink.core.gate;

import io.github.alexpitcher.borderlink.core.geometry.Zone;
import io.github.alexpitcher.borderlink.core.policy.Decision;
import io.github.alexpitcher.borderlink.core.policy.Stage;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Deterministic, tick-driven state machine for a single two-door lane.
 *
 * <p>It never touches the world. The adapter feeds it an {@link Observation} each tick and performs the
 * {@link Effect}s it emits. Because it is pure it can be tested for every transition and fuzzed for the safety
 * invariants documented on {@link GatePhase}. All time is absolute server ticks, so a persisted machine resumes
 * correctly after a restart.
 *
 * <h2>Safety rules (enforced here, verified in {@code GateMachineTest}/{@code GateFuzzTest})</h2>
 * <ol>
 *   <li>A door is only commanded CLOSED on a tick where its cell is observed clear.</li>
 *   <li>The entry door never closes while the chamber is occupied unless the passenger was admitted and the
 *       machine is about to run checks (SECURING/PROCESSING); every abort path re-opens the <em>entry</em> side.</li>
 *   <li>The exit door only opens after an approving decision made by the server in PROCESSING.</li>
 *   <li>A crossing is emitted at most once per transaction and only after the passenger is seen on the exit side.</li>
 *   <li>Anything unexpected in the chamber while IDLE/OUT_OF_SERVICE opens the entry door (egress).</li>
 * </ol>
 *
 * <h2>Two flows</h2>
 * {@link GateFlow#ENTRY_SCAN} (the original layout) scans at the entry and rests with both doors closed.
 * {@link GateFlow#CHAMBER_SCAN} rests with the entry open: the passenger walks in, the entry closes behind them
 * ({@code SECURING}), they present the passport to the reader inside ({@code AWAITING_PASSPORT}), and the checks and exit are the
 * same as in the other flow. Rule 2 is relaxed for that one case in the one way the sequence requires: the entry may close on a
 * lone passenger who has not been admitted yet, but only for a bounded wait ({@code AWAITING_PASSPORT} times out), and every
 * refusal, timeout, fault, reset, closure and emergency path reopens the entry, exactly as in the other flow.
 */
public final class GateMachine {

    /** Immutable persisted form. */
    public record Snapshot(GatePhase phase, long phaseSince, long deadline, UUID txId, UUID playerId, UUID passportId,
                           boolean txActive, boolean approved, boolean crossingRecorded,
                           String statusKey, List<String> statusArgs,
                           DoorTarget entryTarget, DoorTarget exitTarget, long holdUntil) {
        public Snapshot {
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(statusKey, "statusKey");
            statusArgs = List.copyOf(statusArgs);
            Objects.requireNonNull(entryTarget, "entryTarget");
            Objects.requireNonNull(exitTarget, "exitTarget");
        }
    }

    private GateTimings t;
    private final DecisionProvider provider;
    private final List<Effect> effects = new ArrayList<>();

    private GatePhase phase = GatePhase.IDLE;
    private long phaseSince;
    private long deadline;
    private UUID txId;
    private UUID playerId;
    private UUID passportId;
    private boolean txActive;
    private boolean approved;
    private boolean crossingRecorded;
    private String statusKey = Status.READY;
    /** Security alarm running on this lane: no NEW admission starts (#65). Never interrupts a transaction, a return or an emergency. */
    private boolean admissionHold;
    private List<String> statusArgs = List.of();
    private DoorTarget entryTarget = DoorTarget.CLOSED;
    private DoorTarget exitTarget = DoorTarget.CLOSED;
    private long holdUntil;
    /** Derived from the lane's geometry by the adapter, never persisted. */
    private GateFlow flow = GateFlow.ENTRY_SCAN;

    /** Decision reached in PROCESSING and waiting out the release delay. Transient: a restart interrupts the transaction anyway. */
    private Decision held;
    private long heldAt;
    /** A staffed lane's officer is dealing with an accepted scan until this tick (entry still shut); 0 = not verifying. Transient. */
    private long verifyUntil;
    private long verdictAt;

    // Transient dwell counters (deliberately not persisted; they restart after a reload).
    private int chamberTicks;
    private int exitTicks;
    private int emptyTicks;
    private int occupiedTicks;

    public GateMachine(GateTimings timings, DecisionProvider provider) {
        this.t = Objects.requireNonNull(timings);
        this.provider = Objects.requireNonNull(provider);
    }

    // ------------------------------------------------------------------ queries

    public GatePhase phase() { return phase; }

    public GateFlow flow() { return flow; }

    public GateTimings timings() { return t; }

    /** Server tick at which the current phase began. */
    public long phaseSince() { return phaseSince; }

    /**
     * Change the timings (a lane gaining or losing an officer's desk). Ignored while a transaction is running, so a decision in flight
     * never changes its own rules; the adapter simply offers the timings again on later ticks.
     */
    public void setTimings(GateTimings timings) {
        if (!txActive) t = Objects.requireNonNull(timings);
    }

    /**
     * The CHAMBER-stage decision already made for the running transaction but not yet acted on (a staffed lane's release delay), or
     * empty. Only ever present during {@link GatePhase#PROCESSING} or while {@link #verifying()}; {@code true}: approved.
     */
    public java.util.Optional<Boolean> pendingVerdict() {
        return (phase == GatePhase.PROCESSING || verifying()) && held != null ? java.util.Optional.of(held.approved()) : java.util.Optional.empty();
    }

    /**
     * True while an officer deals with an accepted passenger at a staffed lane and the entry door is still shut ({@link
     * GateTimings#preAdmitTicks()}). Only ever present during {@link GatePhase#ADMITTING}; {@link #phaseSince()} is when it began.
     */
    public boolean verifying() { return phase == GatePhase.ADMITTING && verifyUntil > 0; }

    /** Server tick at which the pending verdict was reached (meaningful only while {@link #pendingVerdict()} is present). */
    public long pendingSince() { return heldAt; }

    /** The adapter tells the machine which layout its lane has (before ticking and before any scan). */
    public void setFlow(GateFlow flow) { this.flow = Objects.requireNonNull(flow); }

    /** While true, an idle lane admits nobody new (a valid scan is answered "security check" and nothing starts); refusals are still evaluated and recorded. */
    public void setAdmissionHold(boolean hold) { this.admissionHold = hold; }

    public boolean admissionHold() { return admissionHold; }

    /** How long a passenger may stand in a closed chamber before presenting the passport. */
    private int presentTimeoutTicks() { return t.admitTimeoutTicks() * 2; }

    public DoorTarget entryTarget() { return entryTarget; }

    public DoorTarget exitTarget() { return exitTarget; }

    public String statusKey() { return statusKey; }

    public List<String> statusArgs() { return statusArgs; }

    public UUID playerId() { return playerId; }

    public UUID txId() { return txId; }

    public UUID passportId() { return passportId; }

    public boolean hasActiveTransaction() { return txActive; }

    public Snapshot snapshot() {
        return new Snapshot(phase, phaseSince, deadline, txId, playerId, passportId, txActive, approved,
                crossingRecorded, statusKey, statusArgs, entryTarget, exitTarget, holdUntil);
    }

    /** Take (and clear) the effects accumulated since the last call. */
    public List<Effect> drainEffects() {
        if (effects.isEmpty()) return List.of();
        List<Effect> out = List.copyOf(effects);
        effects.clear();
        return out;
    }

    public static GateMachine restore(Snapshot s, GateTimings timings, DecisionProvider provider) {
        GateMachine m = new GateMachine(timings, provider);
        m.phase = s.phase();
        m.phaseSince = s.phaseSince();
        m.deadline = s.deadline();
        m.txId = s.txId();
        m.playerId = s.playerId();
        m.passportId = s.passportId();
        m.txActive = s.txActive();
        m.approved = s.approved();
        m.crossingRecorded = s.crossingRecorded();
        m.statusKey = s.statusKey();
        m.statusArgs = s.statusArgs();
        m.entryTarget = s.entryTarget();
        m.exitTarget = s.exitTarget();
        m.holdUntil = s.holdUntil();
        return m;
    }

    // ------------------------------------------------------------------ inputs

    /** A passenger interacts with the reader. Never throws; always leaves the machine consistent. */
    public ScanResult scan(long now, ScanRequest req) {
        if (phase == GatePhase.OUT_OF_SERVICE) return ScanResult.of(ScanResult.Kind.OUT_OF_SERVICE);
        if (flow == GateFlow.CHAMBER_SCAN) return scanInChamber(now, req);
        if (phase != GatePhase.IDLE) {
            boolean same = txActive && req.playerId().equals(playerId);
            return ScanResult.of(same ? ScanResult.Kind.IN_PROGRESS : ScanResult.Kind.BUSY);
        }
        if (req.chamberOccupants() > 0) return ScanResult.of(ScanResult.Kind.BUSY);

        Decision d = provider.decide(req.playerId(), req.passportId(), Stage.READER);
        if (!d.approved()) {
            statusKey = d.reason().translationKey();
            statusArgs = d.args();
            holdUntil = now + t.displayHoldTicks();
            effects.add(new Effect.PlayCue(Effect.Cue.SCAN_REFUSED));
            effects.add(new Effect.Notify(req.playerId(), d.reason().translationKey(), d.args(), true));
            effects.add(new Effect.ScanRefused(req.txId(), req.playerId(), req.passportId(), d.reason()));
            return new ScanResult(ScanResult.Kind.REFUSED, d);
        }
        if (admissionHold) {   // a valid passport is not turned into a refusal; the lane just is not admitting right now
            statusKey = Status.SECURITY_HOLD;
            statusArgs = List.of();
            holdUntil = now + t.displayHoldTicks();
            return ScanResult.of(ScanResult.Kind.BUSY);
        }

        txId = req.txId();
        playerId = req.playerId();
        passportId = d.passportId();
        txActive = true;
        approved = false;
        crossingRecorded = false;
        if (t.preAdmitTicks() > 0) {
            // A staffed lane: the officer sees the passenger first, with both doors shut; the entry opens when they are done.
            deadline = now + t.preAdmitTicks() + t.admitTimeoutTicks();
            enter(GatePhase.ADMITTING, now, Status.CHECKING);
            verifyUntil = now + t.preAdmitTicks();
            verdictAt = verifyUntil - t.verdictTailTicks();
            setDoors(DoorTarget.CLOSED, DoorTarget.CLOSED);
        } else {
            deadline = now + t.admitTimeoutTicks();
            enter(GatePhase.ADMITTING, now, Status.PLEASE_ENTER);
            setDoors(DoorTarget.OPEN, DoorTarget.CLOSED);
        }
        effects.add(new Effect.PlayCue(Effect.Cue.SCAN_ACCEPTED));
        return ScanResult.of(ScanResult.Kind.ACCEPTED);
    }

    /** The reader inside the chamber: only the lone passenger standing in the closed chamber can present a passport. */
    private ScanResult scanInChamber(long now, ScanRequest req) {
        switch (phase) {
            case AWAITING_PASSPORT -> { /* handled below */ }
            case IDLE -> { return ScanResult.of(req.playerInChamber() ? ScanResult.Kind.NOT_READY : ScanResult.Kind.NOT_IN_CHAMBER); }
            case SECURING -> { return ScanResult.of(req.playerInChamber() ? ScanResult.Kind.NOT_READY : ScanResult.Kind.BUSY); }
            default -> {
                boolean same = txActive && req.playerId().equals(playerId);
                return ScanResult.of(same ? ScanResult.Kind.IN_PROGRESS : ScanResult.Kind.BUSY);
            }
        }
        if (!req.playerInChamber()) return ScanResult.of(ScanResult.Kind.NOT_IN_CHAMBER);
        if (req.chamberOccupants() != 1) return ScanResult.of(ScanResult.Kind.BUSY);   // one at a time: the passport must be this person's

        Decision d = provider.decide(req.playerId(), req.passportId(), Stage.READER);
        if (!d.approved()) {
            // Same record and cues as a refusal at an entry reader; the person is already inside, so the entry reopens for them.
            effects.add(new Effect.PlayCue(Effect.Cue.SCAN_REFUSED));
            effects.add(new Effect.Notify(req.playerId(), d.reason().translationKey(), d.args(), true));
            effects.add(new Effect.ScanRefused(req.txId(), req.playerId(), req.passportId(), d.reason()));
            beginReturn(now, d.reason().translationKey(), d.args());
            return new ScanResult(ScanResult.Kind.REFUSED, d);
        }
        txId = req.txId();
        playerId = req.playerId();
        passportId = d.passportId();
        txActive = true;
        approved = false;
        crossingRecorded = false;
        enter(GatePhase.PROCESSING, now, Status.CHECKING);
        effects.add(new Effect.PlayCue(Effect.Cue.SCAN_ACCEPTED));
        return ScanResult.of(ScanResult.Kind.ACCEPTED);
    }

    /** Advance one tick. Call exactly once per server tick while the lane is loaded. */
    public void tick(long now, Observation o) {
        switch (phase) {
            case OUT_OF_SERVICE -> tickOutOfService(o);
            case IDLE -> tickIdle(now, o);
            case ADMITTING -> tickAdmitting(now, o);
            case SECURING -> tickSecuring(now, o);
            case AWAITING_PASSPORT -> tickAwaiting(now, o);
            case PROCESSING -> tickProcessing(now, o);
            case OPENING_EXIT -> {
                if (!doorsDone(now, o)) {
                    if (doorsOverdue(now)) { // the exit never confirmed open: do not release anyone into it, walk back out
                        endTx(TxOutcome.FAULT);
                        beginReturn(now, Status.INTERRUPTED, List.of());
                    }
                } else {
                    deadline = now + t.exitTimeoutTicks();
                    exitTicks = 0;
                    enter(GatePhase.EXIT_OPEN, now, Status.APPROVED);
                }
            }
            case EXIT_OPEN -> tickExitOpen(now, o);
            case OPENING_RETURN -> {
                if (doorsDone(now, o) || doorsOverdue(now)) {
                    emptyTicks = 0;
                    enter(GatePhase.RETURN_OPEN, now, statusKey);
                }
            }
            case RETURN_OPEN -> tickReturnOpen(now, o);
            case RESETTING -> {
                if (doorsDone(now, o) || doorsOverdue(now)) toIdle(now);
            }
            case EMERGENCY -> { /* held until released */ }
        }
    }

    /**
     * A staffed lane's passenger walked away from the desk while the officer was dealing with them (they are still online, but no longer there
     * to be admitted). The attempt ends as interrupted ("walked_away"): no door has moved and nobody is inside, so the lane simply rests again.
     * Ignored unless the machine is {@link #verifying()}.
     */
    public void passengerLeft(long now) {
        if (!verifying()) return;
        verifyUntil = 0;
        endTx(TxOutcome.INTERRUPTED, "walked_away");
        toIdle(now);
    }

    /** Lane geometry/definitions became invalid. Safe: shuts doors unless someone is inside. */
    public void setOutOfService(long now) { setOutOfService(now, Status.OUT_OF_SERVICE, ""); }

    /**
     * Out of service for a stated reason: {@code statusKey} is what the display shows (e.g. closed by an administrator), and
     * {@code detail} is recorded with the interrupted attempt, if one was running.
     */
    public void setOutOfService(long now, String statusKey, String detail) {
        if (phase == GatePhase.OUT_OF_SERVICE) {
            if (!statusKey.equals(this.statusKey)) { this.statusKey = statusKey; statusArgs = List.of(); }
            return;
        }
        endTx(TxOutcome.FAULT, detail);
        enter(GatePhase.OUT_OF_SERVICE, now, statusKey);
        clearTx();
    }

    public void clearOutOfService(long now) {
        if (phase == GatePhase.OUT_OF_SERVICE) toIdle(now);
    }

    /** Redstone/operator emergency: both doors open until {@link #setEmergency(long, boolean)} is called with false. */
    public void setEmergency(long now, boolean active) {
        if (active && phase != GatePhase.EMERGENCY) {
            endTx(TxOutcome.RESET);
            enter(GatePhase.EMERGENCY, now, Status.EMERGENCY);
            setDoors(DoorTarget.OPEN, DoorTarget.OPEN);
        } else if (!active && phase == GatePhase.EMERGENCY) {
            beginReturn(now, Status.PLEASE_EXIT_ENTRANCE, List.of());
        }
    }

    /** Operator reset: drop any transaction and walk everyone back out through the entry. Never closes on anyone. */
    public void adminReset(long now) {
        if (phase == GatePhase.OUT_OF_SERVICE || phase == GatePhase.EMERGENCY) return;
        endTx(TxOutcome.RESET, "admin_reset");
        beginReturn(now, Status.PLEASE_EXIT_ENTRANCE, List.of());
    }

    /**
     * Call once after loading persisted state, before ticking. Any transaction that was in flight is interrupted,
     * and the lane is steered to the one state that is always safe: entry side open, nobody trapped.
     */
    public void recover(long now) {
        counters();
        switch (phase) {
            case OUT_OF_SERVICE, IDLE, EMERGENCY, OPENING_RETURN, RETURN_OPEN, RESETTING -> {
                // Idempotent states. Make sure a stale transaction cannot linger.
                if (phase == GatePhase.IDLE) clearTx();
                if (phase == GatePhase.OPENING_RETURN || phase == GatePhase.RETURN_OPEN || phase == GatePhase.RESETTING) {
                    if (txActive) endTx(TxOutcome.INTERRUPTED);
                }
                phaseSince = Math.min(phaseSince, now);
            }
            case EXIT_OPEN, OPENING_EXIT -> {
                if (crossingRecorded) {
                    // Crossing already written. Just finish closing up.
                    phaseSince = now;
                    deadline = now;
                } else {
                    endTx(TxOutcome.INTERRUPTED);
                    beginReturn(now, Status.INTERRUPTED, List.of());
                }
            }
            case ADMITTING, SECURING, AWAITING_PASSPORT, PROCESSING -> {
                endTx(TxOutcome.INTERRUPTED);
                beginReturn(now, Status.INTERRUPTED, List.of());
            }
        }
    }

    // ------------------------------------------------------------------ phase logic

    private void tickOutOfService(Observation o) {
        // Doors shut when empty; if anyone is inside, the entry opens so they can leave.
        setDoors(o.chamberOccupants() > 0 ? DoorTarget.OPEN : DoorTarget.CLOSED, DoorTarget.CLOSED);
    }

    private void tickIdle(long now, Observation o) {
        if (holdUntil != 0 && now >= holdUntil) {
            holdUntil = 0;
            statusKey = Status.READY;
            statusArgs = List.of();
        }
        if (admissionHold) {
            if (Status.READY.equals(statusKey) && o.chamberOccupants() == 0) { statusKey = Status.SECURITY_HOLD; statusArgs = List.of(); }
        } else if (Status.SECURITY_HOLD.equals(statusKey) && holdUntil == 0) {
            statusKey = Status.READY;
            statusArgs = List.of();
        }
        if (flow == GateFlow.CHAMBER_SCAN) {
            tickIdleChamberScan(now, o);
            return;
        }
        // A lane that used to rest open (its reader was moved) is brought back to its resting state once nobody is in the way.
        if (entryTarget == DoorTarget.OPEN && o.chamberOccupants() == 0 && !o.entryCellBlocked()) setDoors(DoorTarget.CLOSED, DoorTarget.CLOSED);
        if (o.chamberOccupants() > 0) {
            if (++occupiedTicks >= t.egressDwellTicks()) {
                clearTx();
                beginReturn(now, Status.PLEASE_EXIT_ENTRANCE, List.of());
            }
        } else {
            occupiedTicks = 0;
        }
    }

    /** Entry open and exit closed; one passenger who settles inside makes the entry close behind them. */
    private void tickIdleChamberScan(long now, Observation o) {
        // Held lane: the resting-open entry closes while nobody is inside; anyone already inside keeps it open and the normal flow applies.
        setDoors(admissionHold && o.chamberOccupants() == 0 && !o.entryCellBlocked() ? DoorTarget.CLOSED : DoorTarget.OPEN, DoorTarget.CLOSED);
        if (o.chamberOccupants() == 0) {
            occupiedTicks = 0;
            if (Status.ONE_AT_A_TIME.equals(statusKey)) { statusKey = Status.READY; statusArgs = List.of(); }
            return;
        }
        if (o.chamberOccupants() > 1 || o.chamberPlayers() != 1) {
            // Two people (or a person and a mob): the entry stays open until only one remains. Nothing closes on anybody.
            occupiedTicks = 0;
            if (o.chamberOccupants() > 1 && o.chamberPlayers() > 0) { statusKey = Status.ONE_AT_A_TIME; statusArgs = List.of(); }
            return;
        }
        if (Status.ONE_AT_A_TIME.equals(statusKey)) { statusKey = Status.READY; statusArgs = List.of(); }
        if (++occupiedTicks >= t.admitDwellTicks() && !o.entryCellBlocked() && entryTarget == DoorTarget.OPEN && o.entryDoorsSettled()) {
            enter(GatePhase.SECURING, now, Status.CLOSING);
            setDoors(DoorTarget.CLOSED, DoorTarget.CLOSED);
        }
    }

    /** Entry closed behind a lone passenger; the reader waits for their passport. */
    private void tickAwaiting(long now, Observation o) {
        if (o.chamberOccupants() == 0) {   // they vanished (teleport, death, logout): reopen and reset
            beginReturn(now, Status.READY, List.of());
            return;
        }
        String want = o.chamberOccupants() > 1 ? Status.ONE_AT_A_TIME : Status.PRESENT_PASSPORT;
        if (!want.equals(statusKey)) { statusKey = want; statusArgs = List.of(); }
        if (now >= deadline) beginReturn(now, Status.TIMED_OUT, List.of());   // never leave anyone waiting behind a closed entry
    }

    private void tickAdmitting(long now, Observation o) {
        if (verifyUntil > 0) {
            tickVerifying(now, o);
            return;
        }
        if (!o.boundPresent()) {
            abortEntryOpen(now, TxOutcome.DISCONNECTED, Status.INTERRUPTED);
            return;
        }
        boolean inside = o.boundInChamber();
        boolean exclusive = o.foreignInChamber() == 0;
        chamberTicks = inside && exclusive ? chamberTicks + 1 : 0;

        if (inside && !exclusive) {
            statusKey = Status.ONE_AT_A_TIME;
        } else if (Status.ONE_AT_A_TIME.equals(statusKey)) {
            statusKey = Status.PLEASE_ENTER;
        }

        if (chamberTicks >= t.admitDwellTicks() && !o.entryCellBlocked()) {
            enter(GatePhase.SECURING, now, Status.CLOSING);
            setDoors(DoorTarget.CLOSED, DoorTarget.CLOSED);
            return;
        }
        if (now >= deadline) {
            abortEntryOpen(now, TxOutcome.TIMED_OUT, Status.TIMED_OUT);
        }
    }

    /**
     * A staffed lane's officer is inspecting the passenger at the desk; both doors are shut and nobody is in the chamber. When the
     * officer is done the approval is looked at once more (it may have lapsed while the passport was being stamped) before the entry opens.
     */
    private void tickVerifying(long now, Observation o) {
        if (!o.boundPresent()) {
            verifyUntil = 0;
            endTx(TxOutcome.DISCONNECTED, "player_left");
            if (o.chamberOccupants() > 0) beginReturn(now, Status.INTERRUPTED, List.of());
            else toIdle(now);
            return;
        }
        if (o.chamberOccupants() > 0) {   // someone got into the chamber by another way: the entry opens for them, the attempt ends
            verifyUntil = 0;
            endTx(TxOutcome.FAULT, "chamber_occupied");
            beginReturn(now, Status.PLEASE_EXIT_ENTRANCE, List.of());
            return;
        }
        if (held == null && now >= verdictAt) {   // the officer has read the passport: the verdict is reached now, and shown by the stamp
            held = provider.decide(playerId, passportId, Stage.READER);
            heldAt = now;
        }
        if (now < verifyUntil) return;
        verifyUntil = 0;
        Decision d = held != null ? held : provider.decide(playerId, passportId, Stage.READER);
        held = null;
        // The approval is only ever as good as the moment the entry opens: look at it again. A refusal stands, it is never upgraded.
        if (d.approved()) d = provider.decide(playerId, passportId, Stage.READER);
        if (d.approved()) {
            deadline = now + t.admitTimeoutTicks();
            enter(GatePhase.ADMITTING, now, Status.PLEASE_ENTER);
            setDoors(DoorTarget.OPEN, DoorTarget.CLOSED);
            return;
        }
        endTx(TxOutcome.REFUSED, d.reason().name().toLowerCase(java.util.Locale.ROOT));
        effects.add(new Effect.PlayCue(Effect.Cue.REFUSED));
        effects.add(new Effect.Notify(playerId, d.reason().translationKey(), d.args(), true));
        toIdle(now);
        statusKey = d.reason().translationKey();
        statusArgs = d.args();
        holdUntil = now + t.displayHoldTicks();
    }

    /** Safety margin after the nominal door time before an unconfirmed door is treated as a fault. */
    static final int DOOR_SETTLE_GRACE_TICKS = 100;

    /** A door move is finished only when its time has elapsed AND the door blocks report the commanded state. */
    private boolean doorsDone(long now, Observation o) {
        return now - phaseSince >= t.doorTicks() && o.doorsSettled();
    }

    private boolean doorsOverdue(long now) {
        return now - phaseSince >= (long) t.doorTicks() + DOOR_SETTLE_GRACE_TICKS;
    }

    private void tickSecuring(long now, Observation o) {
        if (flow == GateFlow.CHAMBER_SCAN && !txActive) {
            // Closing behind a passenger who has not presented anything yet.
            if (!doorsDone(now, o)) {
                if (doorsOverdue(now)) beginReturn(now, Status.INTERRUPTED, List.of());   // the entry never confirmed closed: do not treat it as secure
                return;
            }
            if (o.chamberOccupants() == 0) { beginReturn(now, Status.READY, List.of()); return; }   // they walked back out as it closed
            deadline = now + presentTimeoutTicks();
            enter(GatePhase.AWAITING_PASSPORT, now, o.chamberOccupants() > 1 ? Status.ONE_AT_A_TIME : Status.PRESENT_PASSPORT);
            return;
        }
        if (!doorsDone(now, o)) {
            if (doorsOverdue(now)) { // the entry never confirmed closed: it must not be treated as secure
                endTx(TxOutcome.FAULT);
                beginReturn(now, Status.INTERRUPTED, List.of());
            }
            return;
        }
        if (!o.boundInChamber()) {
            // The passenger vanished (disconnect/teleport/death) while the door closed.
            endTx(TxOutcome.DISCONNECTED);
            if (o.chamberOccupants() > 0) beginReturn(now, Status.INTERRUPTED, List.of());
            else toIdle(now);
            return;
        }
        enter(GatePhase.PROCESSING, now, Status.CHECKING);
    }

    private void tickProcessing(long now, Observation o) {
        if (!o.boundInChamber()) {
            endTx(TxOutcome.DISCONNECTED);
            if (o.chamberOccupants() > 0) beginReturn(now, Status.INTERRUPTED, List.of());
            else toIdle(now);
            return;
        }
        if (held == null) {
            if (now - phaseSince < t.processingTicks()) return;
            // Final, authoritative decision: re-evaluated now, so revocation/expiry mid-transaction is honoured.
            held = provider.decide(playerId, passportId, Stage.CHAMBER);
            heldAt = now;
        }
        // A staffed lane keeps the passenger inside while the officer stamps and returns the passport.
        if (now - heldAt < t.releaseDelayTicks()) return;
        Decision d = held;
        held = null;
        // The approval is only ever as good as the moment the exit opens: revalidate at the actual release. A refusal stands (a decision is
        // only ever downgraded here, never upgraded), and a lane with no hold acts in the very tick it decided, so it needs no second look.
        if (d.approved() && t.releaseDelayTicks() > 0) d = provider.decide(playerId, passportId, Stage.CHAMBER);
        if (d.approved()) {
            approved = true;
            enter(GatePhase.OPENING_EXIT, now, Status.APPROVED);
            setDoors(DoorTarget.CLOSED, DoorTarget.OPEN);
            effects.add(new Effect.PlayCue(Effect.Cue.APPROVED));
            effects.add(new Effect.Notify(playerId, Status.APPROVED, List.of(), false));
        } else {
            approved = false;
            endTx(TxOutcome.REFUSED, d.reason().name().toLowerCase(java.util.Locale.ROOT));
            effects.add(new Effect.PlayCue(Effect.Cue.REFUSED));
            effects.add(new Effect.Notify(playerId, d.reason().translationKey(), d.args(), true));
            beginReturn(now, d.reason().translationKey(), d.args());
        }
    }

    private void tickExitOpen(long now, Observation o) {
        if (crossingRecorded) {
            closeExitIfClear(now, o);
            return;
        }
        exitTicks = o.boundPresent() && o.boundZone() == Zone.EXIT_SIDE ? exitTicks + 1 : 0;
        if (exitTicks >= t.exitDwellTicks()) {
            crossingRecorded = true;
            effects.add(new Effect.RecordCrossing(txId, passportId, playerId));
            statusKey = Status.CROSSED;
            endTx(TxOutcome.COMPLETED);
            closeExitIfClear(now, o);
            return;
        }
        if (!o.boundPresent() || now >= deadline) {
            // Not crossed. Close the exit when clear; anyone left inside is then handled by egress detection.
            if (!o.exitCellBlocked()) {
                endTx(!o.boundPresent() ? TxOutcome.DISCONNECTED : TxOutcome.TIMED_OUT, o.boundPresent() ? "did_not_exit" : "player_left");
                enter(GatePhase.RESETTING, now, o.boundPresent() ? Status.TIMED_OUT : Status.INTERRUPTED);
                setDoors(DoorTarget.CLOSED, DoorTarget.CLOSED);
            }
        }
    }

    private void closeExitIfClear(long now, Observation o) {
        if (!o.exitCellBlocked()) {
            enter(GatePhase.RESETTING, now, statusKey);
            setDoors(DoorTarget.CLOSED, DoorTarget.CLOSED);
        }
    }

    private void tickReturnOpen(long now, Observation o) {
        emptyTicks = o.chamberOccupants() == 0 ? emptyTicks + 1 : 0;
        if (emptyTicks >= t.clearDwellTicks() && !o.entryCellBlocked()) {
            if (flow == GateFlow.CHAMBER_SCAN) { // the lane rests with the entry open: it is already as it should be
                toIdle(now);
                return;
            }
            enter(GatePhase.RESETTING, now, statusKey);
            setDoors(DoorTarget.CLOSED, DoorTarget.CLOSED);
        }
    }

    // ------------------------------------------------------------------ helpers

    /** Abort while the entry door is already open: keep it open until the chamber has emptied. */
    private void abortEntryOpen(long now, TxOutcome outcome, String key) {
        endTx(outcome, outcome == TxOutcome.TIMED_OUT ? "did_not_enter" : outcome == TxOutcome.DISCONNECTED ? "player_left" : "");
        emptyTicks = 0;
        enter(GatePhase.RETURN_OPEN, now, key);
        setDoors(DoorTarget.OPEN, DoorTarget.CLOSED);
    }

    /** Safe egress: open the entry side, wait for the chamber to empty, then reset. */
    private void beginReturn(long now, String key, List<String> args) {
        emptyTicks = 0;
        enter(GatePhase.OPENING_RETURN, now, key);
        statusArgs = List.copyOf(args);
        setDoors(DoorTarget.OPEN, DoorTarget.CLOSED);
    }

    private void toIdle(long now) {
        clearTx();
        enter(GatePhase.IDLE, now, Status.READY);
        setDoors(flow == GateFlow.CHAMBER_SCAN ? DoorTarget.OPEN : DoorTarget.CLOSED, DoorTarget.CLOSED);
    }

    private void endTx(TxOutcome outcome) { endTx(outcome, ""); }

    private void endTx(TxOutcome outcome, String detail) {
        if (txActive) {
            txActive = false;
            effects.add(new Effect.TransactionEnded(txId, playerId, passportId, outcome, detail));   // the passport is captured here: clearTx() forgets it right after
        }
    }

    private void clearTx() {
        endTx(TxOutcome.INTERRUPTED);
        txId = null;
        playerId = null;
        passportId = null;
        approved = false;
        crossingRecorded = false;
        holdUntil = 0;
    }

    private void enter(GatePhase next, long now, String key) {
        phase = next;
        phaseSince = now;
        held = null;
        verifyUntil = 0;
        // Keep the arguments of a status that continues across phases (e.g. a refusal reason's destination name).
        if (!key.equals(statusKey)) statusArgs = List.of();
        statusKey = key;
        counters();
    }

    private void counters() {
        chamberTicks = 0;
        exitTicks = 0;
        emptyTicks = 0;
        occupiedTicks = 0;
    }

    private void setDoors(DoorTarget entry, DoorTarget exit) {
        if (entry != entryTarget) {
            entryTarget = entry;
            effects.add(new Effect.DoorCommand(Door.ENTRY, entry));
        }
        if (exit != exitTarget) {
            exitTarget = exit;
            effects.add(new Effect.DoorCommand(Door.EXIT, exit));
        }
    }
}
