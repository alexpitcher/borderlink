package io.github.alexpitcher.borderlink.core.gate;

import static org.junit.jupiter.api.Assertions.fail;

import io.github.alexpitcher.borderlink.core.geometry.Zone;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Randomised soak of the lane against the safety invariants. Every seed is deterministic, so a failure message
 * ("seed N, tick T") reproduces exactly. This is the strongest automated evidence for "nobody is ever trapped".
 *
 * <p>Invariants checked after every tick:
 * <ol>
 *   <li><b>No trap:</b> an occupant inside never stays sealed in (both door targets CLOSED) beyond the bound that
 *       legitimate SECURING/PROCESSING can explain.</li>
 *   <li><b>Crossing integrity:</b> a crossing is recorded at most once per transaction and only while the
 *       passenger is observed on the exit side.</li>
 *   <li><b>Exit discipline:</b> the exit door is only ever targeted OPEN during an approved exit or an emergency.</li>
 *   <li><b>No leak:</b> an idle lane with clear door cells converges to both doors physically closed.</li>
 * </ol>
 */
class GateFuzzTest {

    private static final int TICKS = 8_000;

    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {1, 2, 3, 5, 8, 13, 21, 34, 55, 89, 144, 233, 377, 610, 987, 1597, 2584, 4181, 6765, 10946,
            17711, 28657, 46368, 75025, 121393, 196418, 317811, 514229, 832040, 1346269, 2178309, 3524578, 5702887,
            9227465, 14930352, 24157817, 39088169, 63245986, 102334155, 165580141})
    void invariantsHoldUnderRandomEvents(long seed) { soak(seed, GateFlow.ENTRY_SCAN); }

    /** The same soak for the reader-in-the-chamber sequence (entry open at rest, closes behind the passenger, scan inside). */
    @ParameterizedTest(name = "chamber-scan seed {0}")
    @ValueSource(longs = {1, 2, 3, 5, 8, 13, 21, 34, 55, 89, 144, 233, 377, 610, 987, 1597, 2584, 4181, 6765, 10946,
            17711, 28657, 46368, 75025, 121393, 196418, 317811, 514229, 832040, 1346269, 2178309, 3524578, 5702887,
            9227465, 14930352, 24157817, 39088169, 63245986, 102334155, 165580141})
    void invariantsHoldInTheChamberScanFlow(long seed) { soak(seed, GateFlow.CHAMBER_SCAN); }

    /** An officer at a desk beside the entry: the original sequence, with the officer's inspection in front of the entry door. */
    @ParameterizedTest(name = "staffed booth seed {0}")
    @ValueSource(longs = {1, 2, 3, 5, 8, 13, 21, 34, 55, 89, 144, 233, 377, 610, 987, 1597, 2584, 4181, 6765, 10946,
            17711, 28657, 46368, 75025, 121393, 196418, 317811, 514229, 832040, 1346269, 2178309, 3524578, 5702887,
            9227465, 14930352, 24157817, 39088169, 63245986, 102334155, 165580141})
    void invariantsHoldAtAStaffedBooth(long seed) { soak(seed, GateFlow.ENTRY_SCAN, GateTimings.defaults().atDesk(98, 28, 20)); }

    /** A chamber-scan lane that holds its decision after making it: the release hold is a general capability of the machine. */
    @ParameterizedTest(name = "held decision seed {0}")
    @ValueSource(longs = {1, 2, 3, 5, 8, 13, 21, 34, 55, 89, 144, 233, 377, 610, 987, 1597, 2584, 4181, 6765, 10946,
            17711, 28657, 46368, 75025, 121393, 196418, 317811, 514229, 832040, 1346269, 2178309, 3524578, 5702887,
            9227465, 14930352, 24157817, 39088169, 63245986, 102334155, 165580141})
    void invariantsHoldWhenTheDecisionIsHeld(long seed) { soak(seed, GateFlow.CHAMBER_SCAN, GateTimings.defaults().staffed(34, 24)); }

    private void soak(long seed, GateFlow flow) { soak(seed, flow, null); }

    private void soak(long seed, GateFlow flow, GateTimings timings) {
        Random rnd = new Random(seed);
        // Odd seeds: hostile (frequent disruptions). Even seeds: calm (rare disruptions, so full crossings complete).
        final double calm = seed % 2 == 0 ? 0.1 : 1.0;
        LaneSim s = flow == GateFlow.CHAMBER_SCAN ? LaneSim.chamberScan(timings) : timings == null ? new LaneSim() : new LaneSim(timings);
        Set<UUID> recorded = new HashSet<>();
        int seenEffects = 0;
        int sealedTicks = 0;
        int idleOpenTicks = 0;
        boolean emergency = false, oos = false;
        long crossings = 0;

        for (int tick = 0; tick < TICKS; tick++) {
            act(rnd, s, calm);
            // operator-level events
            if (!emergency && rnd.nextDouble() < 0.002 * calm) { emergency = true; s.machine.setEmergency(s.now, true); }
            else if (emergency && rnd.nextDouble() < 0.03) { emergency = false; s.machine.setEmergency(s.now, false); }
            if (rnd.nextDouble() < 0.002 * calm) s.machine.adminReset(s.now);
            if (!oos && rnd.nextDouble() < 0.002 * calm) { oos = true; s.machine.setOutOfService(s.now); }
            else if (oos && rnd.nextDouble() < 0.05) { oos = false; s.machine.clearOutOfService(s.now); }

            s.tick();
            String where = "seed " + seed + ", tick " + tick + ", phase " + s.machine.phase();

            // 2. crossing integrity
            var all = s.effects(Effect.RecordCrossing.class);
            for (Effect e : s.log.subList(seenEffects, s.log.size())) {
                if (e instanceof Effect.RecordCrossing rc) {
                    if (!recorded.add(rc.txId())) fail("duplicate crossing for tx " + rc.txId() + " at " + where);
                    if (!(s.playerOnline && s.playerZone == Zone.EXIT_SIDE)) {
                        fail("crossing recorded while player not on exit side (zone " + s.playerZone + ", online " + s.playerOnline + ") at " + where);
                    }
                    crossings++;
                }
            }
            seenEffects = s.log.size();

            // 3. exit discipline
            GatePhase p = s.machine.phase();
            if (s.machine.exitTarget() == DoorTarget.OPEN
                    && p != GatePhase.OPENING_EXIT && p != GatePhase.EXIT_OPEN && p != GatePhase.EMERGENCY) {
                fail("exit door targeted open outside an approved exit at " + where);
            }

            // 1. no trap
            boolean sealed = s.chamberOccupants() > 0
                    && s.machine.entryTarget() == DoorTarget.CLOSED && s.machine.exitTarget() == DoorTarget.CLOSED;
            sealedTicks = sealed ? sealedTicks + 1 : 0;
            int bound = s.timings.doorTicks() + s.timings.processingTicks() + s.timings.releaseDelayTicks() + s.timings.preAdmitTicks() + s.timings.egressDwellTicks()
                    + s.timings.clearDwellTicks() + 20
                    // a passenger may legitimately wait behind the closed entry for the passport, but only for a bounded time
                    + (flow == GateFlow.CHAMBER_SCAN ? 2 * s.timings.admitTimeoutTicks() + s.timings.doorTicks() : 0);
            if (sealedTicks > bound) fail("occupant sealed in for " + sealedTicks + " ticks at " + where);

            // 4. no leak
            boolean idleClear = p == GatePhase.IDLE && !s.entryBlocked && !s.exitBlocked;
            boolean leaking = flow == GateFlow.CHAMBER_SCAN
                    ? s.exit.state != LaneSim.DoorState.CLOSED                                  // at rest the entry is open, the exit never
                    : s.entry.state != LaneSim.DoorState.CLOSED || s.exit.state != LaneSim.DoorState.CLOSED;
            idleOpenTicks = idleClear && leaking ? idleOpenTicks + 1 : 0;
            if (idleOpenTicks > s.timings.doorTicks() + 3) fail("idle lane left a door open at " + where);
        }
        TOTAL_CROSSINGS.addAndGet(crossings);
        TOTAL_REFUSALS.addAndGet(s.outcomes().stream().filter(o -> o == TxOutcome.REFUSED).count());
        TOTAL_INTERRUPTED.addAndGet(s.outcomes().stream().filter(o -> o == TxOutcome.INTERRUPTED).count());
    }

    private static final AtomicLong TOTAL_CROSSINGS = new AtomicLong();
    private static final AtomicLong TOTAL_REFUSALS = new AtomicLong();
    private static final AtomicLong TOTAL_INTERRUPTED = new AtomicLong();

    /** The soak must not be vacuous: across all seeds it has to reach every interesting path many times. */
    @AfterAll
    static void soakWasMeaningful() {
        System.out.printf("GateFuzzTest coverage: crossings=%d refusals=%d interrupted=%d%n",
                TOTAL_CROSSINGS.get(), TOTAL_REFUSALS.get(), TOTAL_INTERRUPTED.get());
        if (TOTAL_CROSSINGS.get() < 200) fail("fuzz completed only " + TOTAL_CROSSINGS + " crossings; generator too hostile");
        if (TOTAL_REFUSALS.get() < 50) fail("fuzz hit only " + TOTAL_REFUSALS + " refusals");
        if (TOTAL_INTERRUPTED.get() < 20) fail("fuzz hit only " + TOTAL_INTERRUPTED + " restart interruptions");
    }

    private static void act(Random rnd, LaneSim s, double calm) {
        double r = rnd.nextDouble();
        if (r < 0.04 && s.playerOnline) s.scan();
        if (rnd.nextDouble() < 0.01) s.scanAs(UUID.randomUUID(), UUID.randomUUID());

        // Walk with intent: mostly forward, lingering on the far side, occasionally retreating or wandering.
        // Having crossed, passengers wander off through the destination concourse (they are not stranded forever).
        if (s.playerOnline && s.playerZone == Zone.EXIT_SIDE && rnd.nextDouble() < 0.04) s.placePlayer(Zone.OTHER);
        if (s.playerOnline) {
            double move = switch (s.playerZone) { case OTHER -> 0.2; case CHAMBER -> 0.1; case EXIT_SIDE -> 0.015; };
            if (rnd.nextDouble() < move) {
                Zone forward = s.playerZone == Zone.OTHER ? Zone.CHAMBER : s.playerZone == Zone.CHAMBER ? Zone.EXIT_SIDE : Zone.OTHER;
                Zone back = s.playerZone == Zone.EXIT_SIDE ? Zone.CHAMBER : Zone.OTHER;
                double d = rnd.nextDouble();
                Zone target = d < 0.7 ? forward : d < 0.9 ? back : Zone.values()[rnd.nextInt(Zone.values().length)];
                try { s.moveTo(target); } catch (AssertionError ignored) { /* a closed door stopped them: realistic */ }
            }
        }
        if (s.playerOnline && rnd.nextDouble() < 0.004 * calm) s.playerOnline = false;
        else if (!s.playerOnline && rnd.nextDouble() < 0.02) {
            s.playerOnline = true;
            // Logging in where you logged out can be anywhere, including a sealed chamber.
            s.placePlayer(Zone.values()[rnd.nextInt(Zone.values().length)]);
        }

        if (rnd.nextDouble() < 0.01 * calm) s.foreignOccupants = s.entry.passable() || rnd.nextDouble() < 0.1 ? 1 : 0;
        else if (s.foreignOccupants > 0 && rnd.nextDouble() < 0.06) s.foreignOccupants = 0;
        if (!s.entryBlocked) s.entryBlocked = rnd.nextDouble() < 0.01 * calm; else if (rnd.nextDouble() < 0.1) s.entryBlocked = false;
        if (!s.exitBlocked) s.exitBlocked = rnd.nextDouble() < 0.01 * calm; else if (rnd.nextDouble() < 0.1) s.exitBlocked = false;
        if (rnd.nextDouble() < 0.01) s.readerOk = rnd.nextDouble() < 0.8;
        if (rnd.nextDouble() < 0.01) s.chamberOk = rnd.nextDouble() < 0.8;
        if (rnd.nextDouble() < 0.003 * calm) s.restart();
    }
}
