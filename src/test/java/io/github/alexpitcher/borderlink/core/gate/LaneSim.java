package io.github.alexpitcher.borderlink.core.gate;

import io.github.alexpitcher.borderlink.core.geometry.Zone;
import io.github.alexpitcher.borderlink.core.policy.Decision;
import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import io.github.alexpitcher.borderlink.core.policy.Stage;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * A tiny physical model of one lane around a {@link GateMachine}: two doors with the real collision rules
 * (solid unless fully OPEN; refuse to close on an occupied cell) and passengers who can only walk through
 * open doors. Mirrors what the Forge adapter does so tests exercise the same contract.
 */
final class LaneSim {

    enum DoorState { CLOSED, OPENING, OPEN, CLOSING }

    static final class SimDoor {
        DoorState state = DoorState.CLOSED;
        long since;

        void request(DoorTarget target, long now, boolean cellBlocked) {
            if (target == DoorTarget.OPEN && (state == DoorState.CLOSED || state == DoorState.CLOSING)) {
                state = DoorState.OPENING;
                since = now;
            } else if (target == DoorTarget.CLOSED && (state == DoorState.OPEN || state == DoorState.OPENING) && !cellBlocked) {
                state = DoorState.CLOSING;
                since = now;
            }
        }

        void step(long now, int doorTicks) {
            if (state == DoorState.OPENING && now - since >= doorTicks) state = DoorState.OPEN;
            if (state == DoorState.CLOSING && now - since >= doorTicks) state = DoorState.CLOSED;
        }

        boolean passable() { return state == DoorState.OPEN; }

        boolean solid() { return !passable(); }
    }

    final GateTimings timings;
    GateMachine machine;
    long now = 10_000;

    // Fake world state
    final UUID player = UUID.randomUUID();
    final UUID passport = UUID.randomUUID();
    boolean playerOnline = true;
    Zone playerZone = Zone.OTHER;
    int foreignOccupants = 0;
    /** How many of the foreign occupants are mobs rather than players. */
    int foreignMobs = 0;
    boolean entryBlocked, exitBlocked;
    boolean readerOk = true;
    DenialReason readerDenial = DenialReason.DOCUMENT_EXPIRED;
    boolean chamberOk = true;
    DenialReason chamberDenial = DenialReason.ENTRY_NOT_PERMITTED;

    final SimDoor entry = new SimDoor();
    final SimDoor exit = new SimDoor();
    final List<Effect> log = new ArrayList<>();
    final List<GatePhase> phaseHistory = new ArrayList<>();

    LaneSim() { this(GateTimings.defaults()); }

    LaneSim(GateTimings timings) {
        this.timings = timings;
        this.machine = new GateMachine(timings, this::decide);
    }

    /** A lane whose reader stands inside the chamber, beside the exit line. */
    static LaneSim chamberScan() { return chamberScan(null); }

    static LaneSim chamberScan(GateTimings timings) {
        LaneSim s = timings == null ? new LaneSim() : new LaneSim(timings);
        s.machine.setFlow(GateFlow.CHAMBER_SCAN);
        return s;
    }

    private Decision decide(UUID who, UUID pass, Stage stage) {
        if (stage == Stage.READER) {
            return readerOk ? Decision.approve(pass == null ? passport : pass, "t:a") : Decision.deny(readerDenial);
        }
        return chamberOk ? Decision.approve(pass, "t:a") : Decision.deny(chamberDenial, "Borealis");
    }

    // ---- passenger physics

    /** Move the player, enforcing that closed doors are impassable. */
    void moveTo(Zone target) {
        Zone from = playerZone;
        if (from == target) return;
        boolean ok = switch (from) {
            case OTHER -> target == Zone.CHAMBER && entry.passable();
            case CHAMBER -> (target == Zone.OTHER && entry.passable()) || (target == Zone.EXIT_SIDE && exit.passable());
            case EXIT_SIDE -> target == Zone.CHAMBER && exit.passable();
        };
        if (!ok) throw new AssertionError("player cannot walk " + from + " -> " + target
                + " (entry=" + entry.state + ", exit=" + exit.state + ", phase=" + machine.phase() + ")");
        playerZone = target;
    }

    /** Teleport / relog: ignores doors, like logging in where you logged out. */
    void placePlayer(Zone z) { playerZone = z; }

    int chamberOccupants() {
        return foreignOccupants + (playerOnline && playerZone == Zone.CHAMBER ? 1 : 0);
    }

    /** Extra ticks a door takes beyond the nominal time (a late scheduled block tick); {@code Integer.MAX_VALUE} = never completes. */
    int doorLag = 0;

    private static boolean settled(SimDoor d, DoorTarget target) {
        return d.state == (target == DoorTarget.OPEN ? DoorState.OPEN : DoorState.CLOSED);
    }

    Observation observe() {
        boolean present = playerOnline;
        return new Observation(present, playerZone, chamberOccupants(), entryBlocked, exitBlocked,
                settled(entry, machine.entryTarget()), settled(exit, machine.exitTarget()), chamberOccupants() - foreignMobs);
    }

    // ---- driving

    ScanResult scan() {
        int occupants = chamberOccupants();
        ScanResult r = machine.scan(now, new ScanRequest(player, passport, UUID.randomUUID(), occupants, playerOnline && playerZone == Zone.CHAMBER));
        absorb();
        return r;
    }

    ScanResult scanAs(UUID other, UUID otherPassport) {
        ScanResult r = machine.scan(now, new ScanRequest(other, otherPassport, UUID.randomUUID(), chamberOccupants()));
        absorb();
        return r;
    }

    void tick() {
        machine.tick(now, observe());
        absorb();
        entry.request(machine.entryTarget(), now, entryBlocked);
        exit.request(machine.exitTarget(), now, exitBlocked);
        now++;
        entry.step(now, (int) Math.min(Integer.MAX_VALUE, (long) timings.doorTicks() + doorLag));
        exit.step(now, (int) Math.min(Integer.MAX_VALUE, (long) timings.doorTicks() + doorLag));
        if (phaseHistory.isEmpty() || phaseHistory.get(phaseHistory.size() - 1) != machine.phase()) {
            phaseHistory.add(machine.phase());
        }
    }

    void tick(int n) { for (int i = 0; i < n; i++) tick(); }

    /** Tick until the condition holds, failing with context after {@code max} ticks. */
    void until(String what, int max, BooleanSupplier cond) {
        for (int i = 0; i < max; i++) {
            if (cond.getAsBoolean()) return;
            tick();
        }
        if (!cond.getAsBoolean()) {
            throw new AssertionError("timed out waiting for " + what + " (phase=" + machine.phase()
                    + ", entry=" + entry.state + ", exit=" + exit.state + ", zone=" + playerZone + ")");
        }
    }

    void untilPhase(GatePhase p) { until("phase " + p, 2_000, () -> machine.phase() == p); }

    /** Simulate a server restart: snapshot, rebuild from the snapshot, run recovery. Doors keep their physical state. */
    void restart() {
        GateMachine.Snapshot s = machine.snapshot();
        GateFlow flow = machine.flow();
        machine = GateMachine.restore(s, timings, this::decide);
        machine.setFlow(flow);
        machine.recover(now);
        absorb();
    }

    private void absorb() { log.addAll(machine.drainEffects()); }

    <T extends Effect> List<T> effects(Class<T> type) {
        List<T> out = new ArrayList<>();
        for (Effect e : log) if (type.isInstance(e)) out.add(type.cast(e));
        return out;
    }

    List<TxOutcome> outcomes() {
        return effects(Effect.TransactionEnded.class).stream().map(Effect.TransactionEnded::outcome).toList();
    }

    /** Walk a fully approved passenger up to the point where they stand in the chamber with checks running. */
    void admitAndEnter() {
        assert scan().kind() == ScanResult.Kind.ACCEPTED;
        until("entry open", 100, entry::passable);
        moveTo(Zone.CHAMBER);
    }
}
