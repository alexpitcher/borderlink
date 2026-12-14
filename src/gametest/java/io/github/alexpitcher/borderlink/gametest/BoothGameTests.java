package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockBoothDesk;
import io.github.alexpitcher.borderlink.block.BlockEntityBoothDesk;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.booth.BoothTimings;
import io.github.alexpitcher.borderlink.core.booth.Choreography;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.gate.Status;
import io.github.alexpitcher.borderlink.entity.ImmigrationOfficer;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * Staffed passport booths (issue #61, ADR 0013): a chamber-layout lane with a booth desk behind its reader and an officer at the desk.
 * Every decision is still the lane's; these tests prove that the officer shows it, that nothing is lost, duplicated or acted on twice,
 * and that every interruption ends the way it does at an automated gate.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class BoothGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final String AUR_TO_BOR = "borderlink_example:aurelia_citizens_only";
    private static final int T = 1200;
    private static final BoothTimings FAST = new BoothTimings(6, 14, 6, 8);

    /** A chamber lane with a desk behind the reader (lane coordinates: reader a=1,l=-1; desk a=0,l=-1; officer a=0,l=-2). */
    private static final class Booth {
        final GameTestHelper h;
        final LaneRig lane;
        final BlockPos deskRel;

        Booth(GameTestHelper h, Direction dir, String checkpoint) {
            BorderLinkConfig.overrideBoothTimingsForTests(FAST);
            this.h = h;
            this.lane = LaneRig.chamber(h, dir, 1, checkpoint);
            this.deskRel = lane.rel(0, -1);
            h.setBlock(deskRel, Blocks.BOOTH_DESK.get().defaultBlockState()
                    .setValue(BlockBoothDesk.FACING, BlockBoothDesk.passengerSide(h.getBlockState(lane.readerRel))));
        }

        BlockEntityBoothDesk desk() { return (BlockEntityBoothDesk) h.getBlockEntity(deskRel); }

        ImmigrationOfficer officer() { return desk() == null ? null : desk().officer(); }

        List<ImmigrationOfficer> officers() {
            BlockPos abs = h.absolutePos(deskRel);
            return h.getLevel().getEntitiesOfClass(ImmigrationOfficer.class, new AABB(abs).inflate(4, 3, 4));
        }

        void ready() {
            if (!desk().staffed()) h.fail("waiting for the officer: " + lane.dbg());
            if (lane.reader().phase() != GatePhase.IDLE) h.fail("waiting for the lane to open: " + lane.dbg());
            if (lane.entry() != DoorPhase.OPEN) h.fail("entry rests open: " + lane.dbg());
        }
    }

    private static UUID heldId(ServerPlayer p) { return ItemPassport.passportId(p.getMainHandItem()).orElse(null); }

    // ---------------------------------------------------------------------------------------------- staffing

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aDeskGetsExactlyOneInvulnerableOfficerAtItsPostAndTheLaneOpens(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        h.startSequence()
                .thenIdle(5)
                .thenExecute(() -> { if (b.lane.reader().phase() == GatePhase.IDLE && !b.desk().staffed()) h.fail("a booth without an officer must not be open"); })
                .thenWaitUntil(b::ready)
                .thenExecute(() -> {
                    if (b.officers().size() != 1) h.fail("exactly one officer expected, found " + b.officers().size());
                    ImmigrationOfficer o = b.officer();
                    if (!o.isInvulnerable() || !o.isNoAi() || o.isPushable()) h.fail("the officer is pinned and invulnerable");
                    if (!o.atPost()) h.fail("the officer stands at its post: " + o.position());
                    // it cannot be hurt, knocked off its post or shoved
                    ServerPlayer p = b.lane.player();
                    o.hurt(h.getLevel().damageSources().playerAttack(p), 1000F);
                    o.push(5, 5, 5);
                    if (!o.isAlive()) h.fail("invulnerable");
                })
                .thenIdle(25)
                .thenExecute(() -> { if (!b.officer().atPost()) h.fail("a displaced officer returns to its post"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aDisplacedOfficerIsPutBackAndADuplicateIsRemoved(GameTestHelper h) {
        Booth b = new Booth(h, Direction.SOUTH, BOR_TO_AUR);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> {
                    b.officer().setPos(b.officer().getX() + 0.9, b.officer().getY(), b.officer().getZ());
                    // a second officer claiming the same desk (a restored copy, a pasted entity)
                    ImmigrationOfficer twin = io.github.alexpitcher.borderlink.BorderLinkEntities.IMMIGRATION_OFFICER.get().create(h.getLevel());
                    var post = b.desk().post();
                    twin.moveTo(post.x, post.y, post.z);
                    twin.pinTo(h.absolutePos(b.deskRel), post, 0);
                    h.getLevel().addFreshEntity(twin);
                })
                .thenIdle(70)
                .thenExecute(() -> {
                    if (b.officers().size() != 1) h.fail("one officer must remain, found " + b.officers().size());
                    if (!b.officer().atPost()) h.fail("back at the post");
                    if (!b.desk().staffed()) h.fail("still staffed");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aMissingOfficerMakesTheBoothUnavailableAndAReplacementReopensIt(GameTestHelper h) {
        Booth b = new Booth(h, Direction.NORTH, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        b.lane.give(p, "borealis");
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.officer().discard())
                .thenWaitUntil(() -> {
                    if (b.lane.reader().phase() != GatePhase.OUT_OF_SERVICE || !Status.UNSTAFFED.equals(b.lane.reader().displayKey())) h.fail("unstaffed: " + b.lane.dbg());
                })
                .thenExecute(() -> {
                    if (b.lane.entry() != DoorPhase.CLOSED && b.lane.entry() != DoorPhase.CLOSING) h.fail("an empty unstaffed booth shuts: " + b.lane.dbg());
                    b.lane.moveTo(p, -4, 0);
                    b.lane.tap(p);   // an automated tap must not get through either
                    if (b.lane.reader().machineForTests().hasActiveTransaction()) h.fail("no transaction while unstaffed");
                })
                .thenWaitUntil(b::ready)
                .thenExecute(() -> { if (b.officers().size() != 1) h.fail("one replacement officer"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void breakingTheDeskRemovesTheOfficerAndTheLaneIsAnOrdinaryGateAgain(GameTestHelper h) {
        Booth b = new Booth(h, Direction.WEST, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        b.lane.give(p, "borealis");
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> h.destroyBlock(b.deskRel))
                .thenIdle(5)
                .thenExecute(() -> {
                    if (!b.officers().isEmpty()) h.fail("the officer goes with its desk");
                    b.lane.moveTo(p, -1, 0);
                })
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("automated again: " + b.lane.dbg(p)); })
                .thenExecute(() -> b.lane.tap(p))
                .thenWaitUntil(() -> { if (b.lane.exit() != DoorPhase.OPEN) h.fail("the reader works as it always did: " + b.lane.dbg(p)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aDeskThatDoesNotFaceTheChamberIsReportedAndNeverFailsOpen(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> h.setBlock(b.deskRel, h.getBlockState(b.deskRel).setValue(BlockBoothDesk.FACING, b.desk().passengerSide().getOpposite())))
                .thenWaitUntil(() -> { if (!Status.UNSTAFFED.equals(b.lane.reader().displayKey())) h.fail("misaligned desk: unavailable. " + b.lane.dbg()); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void theOfficersLinkSurvivesAReloadWithoutANewOfficer(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> {
                    UUID before = b.desk().officerId();
                    BlockPos abs = h.absolutePos(b.deskRel);
                    var tag = b.desk().saveWithFullMetadata();
                    h.getLevel().setBlockEntity(BlockEntity.loadStatic(abs, h.getLevel().getBlockState(abs), tag));
                    if (!before.equals(b.desk().officerId())) h.fail("the link is persisted");
                })
                .thenIdle(90)
                .thenExecute(() -> {
                    if (b.officers().size() != 1) h.fail("a reloaded desk adopts its officer, found " + b.officers().size());
                    if (!b.desk().staffed()) h.fail("staffed after the reload");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------- inspections

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anApprovedPassengerIsInspectedStampedAndHandedTheirPassportBackBeforeTheBarrierLifts(GameTestHelper h) { approved(h, Direction.EAST); }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void approvedNorth(GameTestHelper h) { approved(h, Direction.NORTH); }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void approvedSouth(GameTestHelper h) { approved(h, Direction.SOUTH); }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void approvedWest(GameTestHelper h) { approved(h, Direction.WEST); }

    private static void approved(GameTestHelper h, Direction dir) {
        Booth b = new Booth(h, dir, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("waiting for the passport: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    b.lane.tap(p);   // the reader itself refers the passenger to the officer
                    if (b.lane.reader().machineForTests().hasActiveTransaction()) h.fail("the reader of a staffed lane does not take the passport");
                    if (!passport.equals(heldId(p))) h.fail("holding the passport");
                    b.officer().interact(p, InteractionHand.MAIN_HAND);   // talking to the officer is the way in
                })
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.PROCESSING || !b.officer().inspecting()) h.fail("the inspection runs as PROCESSING and the officer shows it: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    ImmigrationOfficer o = b.officer();
                    if (!o.inspecting() || o.passengerId() != p.getId()) h.fail("the officer is serving this passenger");
                    if (o.verdict() != Choreography.Verdict.PENDING) h.fail("no verdict is shown before the decision");
                    if (o.proxy().getTag() == null || o.proxy().getTag().contains(ItemPassport.KEY_ID) || o.proxy().getTag().contains(ItemPassport.KEY_HOLDER) || o.proxy().getTag().contains(ItemPassport.KEY_SERIAL))
                        h.fail("the shown passport is cosmetic only: " + o.proxy().getTag());
                    if (!passport.equals(heldId(p))) h.fail("the real passport never leaves the passenger");
                    if (b.lane.exit() != DoorPhase.CLOSED) h.fail("exit closed while inspecting");
                })
                .thenWaitUntil(() -> { if (b.officer().verdict() != Choreography.Verdict.APPROVED) h.fail("the stamp shows the approval: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.lane.exit() != DoorPhase.CLOSED || b.lane.reader().phase() != GatePhase.PROCESSING) h.fail("the barrier waits for the stamp and the return: " + b.lane.dbg(p));
                    if (!passport.equals(heldId(p))) h.fail("passport still held");
                    if (b.lane.crossingsOf(p) != 0) h.fail("not crossed");
                })
                .thenWaitUntil(() -> { if (b.lane.exit() != DoorPhase.OPEN) h.fail("the barrier lifts after the release: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.officer().inspecting()) h.fail("the officer is idle again");
                    b.lane.moveTo(p, 3, 0);
                })
                .thenWaitUntil(() -> { if (b.lane.crossingsOf(p) != 1) h.fail("exactly one crossing: " + b.lane.dbg(p)); })
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.IDLE) h.fail("idle again: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    var ev = b.lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50)).rows().stream().filter(e -> p.getUUID().equals(e.playerId())).toList();
                    if (ev.stream().filter(e -> e.outcome() == Outcome.CLEARED).count() != 1) h.fail("one CLEARED event expected: " + ev);
                    if (!passport.equals(heldId(p))) h.fail("the passenger still has the passport, and only one of it");
                    long copies = p.getInventory().items.stream().filter(s -> passport.equals(ItemPassport.passportId(s).orElse(null))).count();
                    if (copies != 1) h.fail("no duplicate passport: " + copies);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aRevocationDuringTheInspectionIsStampedRefusedAndTheEntryOnlyReopensAfterTheReturn(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await: " + b.lane.dbg(p)); })
                .thenExecute(() -> b.desk().serve(p))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.PROCESSING) h.fail("PROCESSING: " + b.lane.dbg(p)); })
                .thenExecute(() -> b.lane.data.passports().revoke(passport, h.getLevel().getGameTime(), "revoked while at the desk"))
                .thenWaitUntil(() -> { if (b.officer().verdict() != Choreography.Verdict.REFUSED) h.fail("the stamp shows the refusal: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.lane.entry() != DoorPhase.CLOSED) h.fail("the entry waits for the passport to be handed back: " + b.lane.dbg(p));
                    if (b.lane.exit() != DoorPhase.CLOSED) h.fail("the exit never opens");
                })
                .thenWaitUntil(() -> { if (b.lane.entry() != DoorPhase.OPEN) h.fail("then the passenger is sent back out: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.lane.exit() != DoorPhase.CLOSED) h.fail("exit stays closed");
                    if (b.lane.crossingsOf(p) != 0) h.fail("no crossing");
                    if (!passport.equals(heldId(p))) h.fail("the passenger keeps their (revoked) passport");
                    var ev = b.lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50)).rows().stream().filter(e -> p.getUUID().equals(e.playerId())).toList();
                    if (ev.stream().filter(e -> e.outcome() == Outcome.REFUSED).count() != 1) h.fail("one REFUSED event expected: " + ev);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anApprovalRevokedWhileTheOfficerStampsAndReturnsItNeverOpensTheBarrier(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await: " + b.lane.dbg(p)); })
                .thenExecute(() -> b.desk().serve(p))
                .thenWaitUntil(() -> { if (b.officer() == null || b.officer().verdict() != Choreography.Verdict.APPROVED) h.fail("the stamp shows the approval: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.lane.exit() != DoorPhase.CLOSED) h.fail("still held");
                    b.lane.data.passports().revoke(passport, h.getLevel().getGameTime(), "revoked after the approval, before the barrier lifts");
                })
                .thenWaitUntil(() -> { if (b.lane.reader().phase() == GatePhase.PROCESSING) h.fail("waiting for the release: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.lane.exit() == DoorPhase.OPEN || b.lane.reader().phase() == GatePhase.OPENING_EXIT) h.fail("a stale approval must not lift the barrier: " + b.lane.dbg(p));
                })
                .thenWaitUntil(() -> { if (b.lane.entry() != DoorPhase.OPEN) h.fail("the passenger is sent back: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.lane.exit() != DoorPhase.CLOSED) h.fail("the exit stays closed");
                    if (b.lane.crossingsOf(p) != 0) h.fail("no crossing from a stale approval");
                    var ev = b.lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50)).rows().stream().filter(e -> p.getUUID().equals(e.playerId())).toList();
                    if (ev.stream().filter(e -> e.outcome() == Outcome.REFUSED).count() != 1 || ev.stream().anyMatch(e -> e.outcome() == Outcome.CLEARED)) h.fail("one REFUSED event and no CLEARED: " + ev);
                    if (!passport.equals(heldId(p))) h.fail("the passenger keeps their passport");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aWrongLanePassportIsRefusedAtOnceWithAQuickStamp(GameTestHelper h) {
        Booth b = new Booth(h, Direction.NORTH, AUR_TO_BOR);   // a nationals-only lane
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await: " + b.lane.dbg(p)); })
                .thenExecute(() -> b.desk().serve(p))
                .thenIdle(2)
                .thenExecute(() -> {
                    ImmigrationOfficer o = b.officer();
                    if (!o.inspecting() || o.plan().inspect() != 0) h.fail("a refusal at the document check is a quick stamp, with no inspection");
                    if (o.verdict() != Choreography.Verdict.REFUSED) h.fail("refused");
                })
                .thenWaitUntil(() -> { if (b.lane.entry() != DoorPhase.OPEN) h.fail("sent back: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.lane.exit() != DoorPhase.CLOSED || b.lane.crossingsOf(p) != 0) h.fail("never through");
                    if (!passport.equals(heldId(p))) h.fail("passport kept");
                })
                .thenWaitUntil(() -> { if (b.officer().inspecting()) h.fail("the officer finishes the return"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aPassengerWithoutAPassportInHandIsToldToHoldOneAndNothingStarts(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        b.lane.give(p, "borealis");
        p.getInventory().selected = 5;   // the passport is in slot 0, not in hand
        b.lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await"); })
                .thenExecute(() -> b.desk().serve(p))
                .thenIdle(10)
                .thenExecute(() -> {
                    if (b.lane.reader().phase() != GatePhase.AWAITING_PASSPORT || b.lane.reader().machineForTests().hasActiveTransaction()) h.fail("keeps waiting: " + b.lane.dbg(p));
                    if (b.officer().inspecting()) h.fail("the officer has nothing to inspect");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------- interruptions

    @GameTest(template = "empty", timeoutTicks = T)
    public static void walkingAwayDuringTheInspectionEndsItWithoutACrossingOrAStamp(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await"); })
                .thenExecute(() -> b.desk().serve(p))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.PROCESSING) h.fail("PROCESSING"); })
                .thenExecute(() -> b.lane.moveTo(p, -6, 0))   // walked (or was teleported) out of the lane
                .thenWaitUntil(() -> { if (b.lane.reader().phase() == GatePhase.PROCESSING) h.fail("the inspection must end: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.lane.exit() == DoorPhase.OPEN) h.fail("never opens");
                    if (b.lane.crossingsOf(p) != 0) h.fail("no crossing");
                    if (!passport.equals(heldId(p))) h.fail("passport intact");
                })
                .thenWaitUntil(() -> { if (b.officer().inspecting()) h.fail("the officer goes back to idle"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void theOfficerDisappearingMidInspectionEndsItSafelyAndOpensTheEntry(GameTestHelper h) {
        Booth b = new Booth(h, Direction.SOUTH, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await"); })
                .thenExecute(() -> b.desk().serve(p))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.PROCESSING) h.fail("PROCESSING"); })
                .thenExecute(() -> b.officer().discard())
                .thenWaitUntil(() -> { if (b.lane.entry() != DoorPhase.OPEN) h.fail("somebody is inside: the entry opens. " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.lane.exit() == DoorPhase.OPEN) h.fail("no exit");
                    if (b.lane.crossingsOf(p) != 0) h.fail("no crossing");
                    if (!passport.equals(heldId(p))) h.fail("passport intact");
                    var ev = b.lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50)).rows().stream().filter(e -> p.getUUID().equals(e.playerId())).toList();
                    if (ev.stream().noneMatch(e -> e.outcome() == Outcome.INTERRUPTED)) h.fail("the interruption is recorded once: " + ev);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aRestartDuringTheInspectionInterruptsItAndNeverApprovesLater(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await"); })
                .thenExecute(() -> b.desk().serve(p))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.PROCESSING) h.fail("PROCESSING"); })
                .thenExecute(() -> {
                    BlockPos abs = h.absolutePos(b.lane.readerRel);
                    var tag = b.lane.reader().saveWithFullMetadata();
                    h.getLevel().setBlockEntity(BlockEntity.loadStatic(abs, h.getLevel().getBlockState(abs), tag));
                })
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.RETURN_OPEN) h.fail("recovery reopens the entry: " + b.lane.dbg(p)); })
                .thenIdle(50)
                .thenExecute(() -> {
                    if (b.lane.exit() == DoorPhase.OPEN) h.fail("a stale approval is never replayed");
                    if (b.lane.crossingsOf(p) != 0) h.fail("no crossing");
                    if (b.officer().inspecting()) h.fail("the officer is idle");
                    if (!passport.equals(heldId(p))) h.fail("passport intact");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aSecondPassengerCannotJoinOrDisturbAnInspection(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        ServerPlayer q = b.lane.player();
        UUID otherPassport = b.lane.give(q, "borealis");
        b.lane.moveTo(p, -4, 0);
        b.lane.moveTo(q, -5, 0);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.AWAITING_PASSPORT) h.fail("await"); })
                .thenExecute(() -> {
                    b.desk().serve(q);   // not in the chamber: nothing happens
                    if (b.lane.reader().machineForTests().hasActiveTransaction()) h.fail("a passenger outside cannot start an inspection");
                    b.desk().serve(p);
                })
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.PROCESSING || !b.officer().inspecting()) h.fail("PROCESSING"); })
                .thenExecute(() -> {
                    b.lane.moveTo(q, 0, 0);   // forces their way into the chamber
                    b.desk().serve(q);
                    if (!p.getUUID().equals(b.lane.reader().machineForTests().playerId())) h.fail("the inspection belongs to the first passenger");
                    if (!passport.equals(b.lane.reader().machineForTests().passportId())) h.fail("with the first passenger's passport, never " + otherPassport);
                    if (b.officer().passengerId() != p.getId()) h.fail("the officer keeps serving the first passenger");
                })
                .thenSucceed();
    }
}
