package io.github.alexpitcher.borderlink.gametest;

import java.util.UUID;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * In-world scenarios on a real (headless) server level. They drive real blocks, block entities, the real policy
 * engine and real persistence classes. Mock players do not run client-side movement, so "walking" is a teleport
 * between lane cells; collision itself is covered by the door-shape tests, and timing/safety by the fuzzed core.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class LaneGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final String AUR_TO_BOR = "borderlink_example:aurelia_to_borealis";
    private static final String CITIZENS = "borderlink_example:aurelia_citizens_only";
    private static final int T = 900;

    // ---------------------------------------------------------------- happy path in every direction

    private static void fullCrossing(GameTestHelper h, Direction dir) {
        LaneRig lane = new LaneRig(h, dir, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, -1);
        h.startSequence()
                .thenExecute(() -> {
                    if (lane.entry() != DoorPhase.CLOSED || lane.exit() != DoorPhase.CLOSED) h.fail("doors must start closed");
                    lane.tap(p);
                })
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open after an accepted scan"); })
                .thenExecute(() -> { if (lane.exit() != DoorPhase.CLOSED) h.fail("exit must stay closed while checking"); lane.moveTo(p, -1, 0); })
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open after approval; " + lane.dbg(p)); })
                .thenExecute(() -> {
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("entry must be closed behind the passenger");
                    if (lane.crossingsOf(p) != 0) h.fail("crossing must not be recorded before the passenger has left");
                    lane.moveTo(p, 3, 0);
                })
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail("crossing should be recorded once the passenger is seen beyond the exit"); })
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.CLOSED) h.fail("exit should close behind the passenger"); })
                .thenExecute(() -> lane.tap(p)) // rescan from the far side: must not create a second crossing
                .thenIdle(40)
                .thenExecute(() -> {
                    if (lane.crossingsOf(p) != 1) h.fail("repeated scan must not duplicate the crossing, found " + lane.crossingsOf(p));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T) public static void crossingNorth(GameTestHelper h) { fullCrossing(h, Direction.NORTH); }
    @GameTest(template = "empty", timeoutTicks = T) public static void crossingEast(GameTestHelper h) { fullCrossing(h, Direction.EAST); }
    @GameTest(template = "empty", timeoutTicks = T) public static void crossingSouth(GameTestHelper h) { fullCrossing(h, Direction.SOUTH); }
    @GameTest(template = "empty", timeoutTicks = T) public static void crossingWest(GameTestHelper h) { fullCrossing(h, Direction.WEST); }

    // ---------------------------------------------------------------- refusals

    @GameTest(template = "empty", timeoutTicks = T)
    public static void refusedAtChamberReturnsToEntrance(GameTestHelper h) {
        // An Aurelian cannot enter Borealis (nationals only): passes the reader, refused after the check.
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, AUR_TO_BOR);
        ServerPlayer p = lane.player();
        lane.give(p, "aurelia");
        lane.moveTo(p, -4, -1);
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.RETURN_OPEN) h.fail("expected refusal and return-open, was " + lane.reader().phase()); })
                .thenExecute(() -> {
                    if (!lane.reader().displayKey().equals("borderlink.denial.entry_not_permitted")) h.fail("refusal reason must be shown, was " + lane.reader().displayKey());
                    if (lane.exit() != DoorPhase.CLOSED) h.fail("exit must never open for a refused passenger");
                    if (lane.entry() != DoorPhase.OPEN) h.fail("entry must be open so the passenger can leave");
                    lane.moveTo(p, -4, 0);
                })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE) h.fail("lane should reset after the passenger leaves, was " + lane.reader().phase()); })
                .thenExecute(() -> {
                    if (lane.crossingsOf(p) != 0) h.fail("a refused passenger must not be recorded as crossed");
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("entry should close again");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void wrongLaneRefusedAtReader(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, CITIZENS);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, -1);
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenIdle(20)
                .thenExecute(() -> {
                    if (lane.entry() != DoorPhase.CLOSED || lane.exit() != DoorPhase.CLOSED) h.fail("no door may open for a wrong-lane scan");
                    if (!lane.reader().displayKey().equals("borderlink.denial.wrong_lane")) h.fail("display should show wrong lane, was " + lane.reader().displayKey());
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void noPassportRefused(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.tap(p);
        h.runAfterDelay(10, () -> {
            if (lane.entry() != DoorPhase.CLOSED) h.fail("entry must stay closed without a passport");
            if (!lane.reader().displayKey().equals("borderlink.denial.no_document")) h.fail("expected no_document, was " + lane.reader().displayKey());
            h.succeed();
        });
    }

    /** A passport in a pocket is not presented: the gate takes the one in the hand and nothing else. */
    @GameTest(template = "empty", timeoutTicks = T)
    public static void passportInThePocketIsNotPresented(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        var inv = p.getInventory();
        inv.items.set(5, inv.items.get(0)); inv.items.set(0, net.minecraft.world.item.ItemStack.EMPTY);   // moved out of the hand
        lane.tap(p);
        h.runAfterDelay(10, () -> {
            if (lane.entry() != DoorPhase.CLOSED) h.fail("a passport that is only in the inventory must not open the gate");
            if (!lane.reader().displayKey().equals("borderlink.denial.no_document")) h.fail("expected no_document, was " + lane.reader().displayKey());
            h.succeed();
        });
    }

    /** The revoked passport in the hand is judged as itself: a valid one in the inventory cannot rescue it (the reported bug). */
    @GameTest(template = "empty", timeoutTicks = T)
    public static void revokedPassportInHandIsNotRescuedByAValidOneInThePocket(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        UUID revoked = lane.give(p, "borealis");
        lane.data.passports().revoke(revoked, h.getLevel().getGameTime(), "test");
        UUID valid = lane.give(p, "borealis");
        if (valid.equals(revoked)) h.fail("test setup: a second passport was expected");
        lane.tap(p);   // slot 0 (the hand) holds the revoked one
        h.runAfterDelay(10, () -> {
            if (lane.entry() != DoorPhase.CLOSED) h.fail("a revoked passport in hand must not be admitted because another passport is in the pocket");
            if (lane.crossingsOf(p) != 0) h.fail("no crossing may be recorded");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void unboundReaderRefuses(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.tap(p);
        h.runAfterDelay(10, () -> {
            if (lane.entry() != DoorPhase.CLOSED) h.fail("an unconfigured gate must not admit anyone");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void wrongHolderCopiedItemRefused(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer owner = lane.player();
        ServerPlayer thief = lane.player();
        lane.give(owner, "borealis");
        // The thief holds an exact copy of the owner's item (same registry id).
        thief.getInventory().add(owner.getInventory().items.stream().filter(s -> !s.isEmpty()).findFirst().orElseThrow().copy());
        lane.moveTo(thief, -4, -1);
        lane.tap(thief);
        h.runAfterDelay(20, () -> {
            if (lane.entry() != DoorPhase.CLOSED) h.fail("someone else's passport must not open the gate");
            if (!lane.reader().displayKey().equals("borderlink.denial.wrong_holder")) h.fail("expected wrong_holder, was " + lane.reader().displayKey());
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void revokedAndExpiredAndReplacedRefused(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        var id = lane.give(p, "borealis");
        lane.data.passports().revoke(id, h.getLevel().getGameTime(), "test");
        lane.tap(p);
        h.runAfterDelay(5, () -> {
            if (!lane.reader().displayKey().equals("borderlink.denial.document_revoked")) h.fail("expected revoked, was " + lane.reader().displayKey());
            // replaced: issue a new one, old item is permanently invalid
            ServerPlayer q = lane.player();
            var oldId = lane.give(q, "borealis");
            lane.give(q, "borealis"); // admin issue supersedes the first
            q.getInventory().clearContent();
            q.getInventory().add(io.github.alexpitcher.borderlink.item.ItemPassport.create(oldId, "x", "y", "z"));
            lane.moveTo(q, -4, -1);
            lane.tap(q);
            h.runAfterDelay(5, () -> {
                if (!lane.reader().displayKey().equals("borderlink.denial.document_replaced")) h.fail("expected replaced, was " + lane.reader().displayKey());
                // expired
                ServerPlayer r = lane.player();
                var country = lane.country("borealis");
                var rec = lane.data.passports().issue(java.util.UUID.randomUUID(), r.getUUID(), "r", country, -10L * 24000L * country.passportValidityDays()).orElseThrow();
                r.getInventory().add(io.github.alexpitcher.borderlink.item.ItemPassport.create(rec.id(), "x", "y", "z"));
                lane.tap(r);
                h.runAfterDelay(5, () -> {
                    if (!lane.reader().displayKey().equals("borderlink.denial.document_expired")) h.fail("expected expired, was " + lane.reader().displayKey());
                    h.succeed();
                });
            });
        });
    }

    // ---------------------------------------------------------------- concurrency & isolation

    @GameTest(template = "empty", timeoutTicks = T)
    public static void secondPersonCannotJoinChamber(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer a = lane.player();
        ServerPlayer b = lane.player();
        ServerPlayer c = lane.player();   // a later, passport-less tailgater for the second incident
        lane.give(a, "borealis");
        lane.give(b, "borealis");
        lane.moveTo(a, -4, -1);
        lane.moveTo(b, -4, 0);
        h.startSequence()
                .thenExecute(() -> lane.tap(a))
                .thenExecute(() -> lane.tap(b)) // concurrent scan while A is being admitted
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("A's entry should open"); })
                .thenExecute(() -> { lane.moveTo(a, -1, 0); lane.moveTo(b, 0, 0); }) // B tailgates into the chamber
                .thenIdle(25)
                .thenExecute(() -> {
                    if (lane.exit() == DoorPhase.OPEN) h.fail("exit must not open while two people are in the chamber");
                    if (!lane.reader().securityAlarmActive()) h.fail("a second person in the chamber should set off the lane's alarm (#259)");
                    var inc = tailgateIncidents(lane);
                    if (inc.size() != 1) h.fail("one tailgating incident should be in the ledger, was " + inc.size());
                    var ev = inc.get(0);
                    if (!ev.playerId().equals(b.getUUID())) h.fail("the incident should name the second person (B), not the passenger being processed");
                    if (ev.passportId() != null || !ev.passportSerial().isEmpty()) h.fail("a tailgater presents no passport: the incident must not carry one");
                    if (!ev.checkpointId().equals(BOR_TO_AUR) || ev.equipmentId() == null) h.fail("the incident should be against this lane's checkpoint and gate");
                    if (lane.data.ledger().acknowledged(ev.id())) h.fail("a new incident is unacknowledged until the console handles it");
                    if (!lane.data.ledger().query(io.github.alexpitcher.borderlink.core.border.Scope.ALL,
                            io.github.alexpitcher.borderlink.core.border.EventQuery.all(0, 50)).rows().contains(ev)) h.fail("the console query must list the incident");
                })
                .thenIdle(60) // both stay in the chamber: no repeated incident while the same tailgate lasts
                .thenExecute(() -> {
                    if (tailgateIncidents(lane).size() != 1) h.fail("the same tailgate must not raise a new incident every tick");
                    lane.moveTo(b, -4, 0); // B backs out
                })
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("with the chamber exclusive again, A should be processed"); })
                .thenExecute(() -> lane.moveTo(a, 3, 0))
                .thenWaitUntil(() -> { if (lane.crossingsOf(a) != 1) h.fail("A crossing recorded"); })
                .thenExecute(() -> { if (lane.crossingsOf(b) != 0) h.fail("B must not be recorded"); })
                // reset and a subsequent incident: B walks in alone (no incident), then C joins him (a new incident, against C)
                .thenExecute(() -> {
                    if (tailgateIncidents(lane).size() != 1) h.fail("A passenger's normal processing must not add an incident");
                    lane.moveTo(b, 0, 0);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    if (tailgateIncidents(lane).size() != 1) h.fail("one person in the chamber is not a tailgate");
                    lane.moveTo(c, 0, 0);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    var inc = tailgateIncidents(lane);
                    if (inc.size() != 2) h.fail("C's arrival should be a second incident, was " + inc.size());
                    if (inc.stream().noneMatch(e -> e.playerId().equals(c.getUUID()))) h.fail("the second incident should name C, the newcomer");
                    // the operator's console: it is actionable, and acknowledging it takes it off the pending queue
                    for (var e : inc) lane.data.ledger().acknowledge(e.id());
                    if (inc.stream().anyMatch(e -> !lane.data.ledger().acknowledged(e.id()))) h.fail("acknowledging an incident must record it");
                    lane.moveTo(b, -4, 0);
                    lane.moveTo(c, -4, 0); // both leave: the chamber is clear again
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    if (tailgateIncidents(lane).size() != 2) h.fail("leaving the chamber must not raise an incident");
                })
                .thenSucceed();
    }

    /** The tailgating incidents in this ledger (#259): refused events with the tailgating reason, and no other security incident. */
    private static java.util.List<io.github.alexpitcher.borderlink.core.border.BorderEvent> tailgateIncidents(LaneRig lane) {
        return lane.data.ledger().query(io.github.alexpitcher.borderlink.core.border.Scope.ALL,
                        io.github.alexpitcher.borderlink.core.border.EventQuery.all(0, 50)).rows().stream()
                .filter(e -> io.github.alexpitcher.borderlink.core.security.SecurityAlarm.incidentKind(e)
                        .orElse(null) == io.github.alexpitcher.borderlink.core.security.SecurityAlarm.Kind.TAILGATING)
                .toList();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void adjacentLanesAreIndependent(GameTestHelper h) {
        // Lane A: doors at l=0 with the reader at l=-1 (right). Lane B directly left of it: doors at l=1, reader at l=2 (doors to its right).
        LaneRig a = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        var b0 = a.rel(-2, 1);
        var b1 = a.rel(1, 1);
        var door = io.github.alexpitcher.borderlink.Blocks.GATE_DOOR.get().defaultBlockState().setValue(io.github.alexpitcher.borderlink.block.BlockGateDoor.FACING, Direction.EAST);
        h.setBlock(b0, door);
        h.setBlock(b1, door);
        var rb = a.rel(-2, 2);
        h.setBlock(rb, io.github.alexpitcher.borderlink.Blocks.GATE_READER.get().defaultBlockState()
                .setValue(io.github.alexpitcher.borderlink.block.BlockGateReader.FACING, Direction.EAST)
                .setValue(io.github.alexpitcher.borderlink.block.BlockGateReader.DOORS_LEFT, false));
        ((io.github.alexpitcher.borderlink.block.BlockEntityGateReader) h.getBlockEntity(rb)).bind(BOR_TO_AUR);
        ServerPlayer p = a.player();
        a.give(p, "borealis");
        a.moveTo(p, -4, -1);
        h.startSequence()
                .thenExecute(() -> a.tap(p))
                .thenWaitUntil(() -> { if (a.entry() != DoorPhase.OPEN) h.fail("lane A entry should open"); })
                .thenExecute(() -> {
                    if (h.getBlockState(b0).getValue(io.github.alexpitcher.borderlink.block.BlockGateDoor.PHASE) != DoorPhase.CLOSED) h.fail("lane B entry must stay closed");
                    a.moveTo(p, -1, 0);
                })
                .thenWaitUntil(() -> { if (a.exit() != DoorPhase.OPEN) h.fail("lane A exit should open"); })
                .thenExecute(() -> {
                    if (h.getBlockState(b1).getValue(io.github.alexpitcher.borderlink.block.BlockGateDoor.PHASE) != DoorPhase.CLOSED) h.fail("lane B exit must stay closed");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------- accessible (2-wide) lane

    @GameTest(template = "empty", timeoutTicks = T)
    public static void accessibleWideLaneCrossing(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.SOUTH, 2, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, -1);
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> {
                    if (h.getBlockState(lane.rel(-2, 1)).getValue(io.github.alexpitcher.borderlink.block.BlockGateDoor.PHASE) != DoorPhase.OPEN) h.fail("both entry leaves must open together");
                    lane.moveTo(p, -1, 1);
                })
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> lane.moveTo(p, 3, 1))
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail("crossing recorded for wide lane"); })
                .thenSucceed();
    }
}
