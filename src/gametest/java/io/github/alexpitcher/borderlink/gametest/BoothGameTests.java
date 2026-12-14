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
 * Staffed passport booths (issue #61, ADR 0013): an entry-layout lane with a booth desk beside its reader (away from the lane), whose window
 * faces the approach, and an officer at the desk. The passenger walks up to the desk, the officer inspects and stamps, and only then does
 * the entry door open. Every decision is still the lane's; these tests prove that the officer shows it, that nothing is lost, duplicated or
 * acted on twice, and that every interruption ends the way it does at an automated gate.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class BoothGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final String AUR_TO_BOR = "borderlink_example:aurelia_citizens_only";
    private static final int T = 1200;
    private static final BoothTimings FAST = new BoothTimings(6, 14, 6, 8);

    /**
     * An entry lane with a desk beside its reader (rig coordinates: entry door a=-2 l=0, reader a=-2 l=-1, desk a=-2 l=-2, officer a=-1
     * l=-2). The passenger stands in front of the desk at a=-3 l=-2.
     */
    private static final class Booth {
        final GameTestHelper h;
        final LaneRig lane;
        final BlockPos deskRel;

        Booth(GameTestHelper h, Direction dir, String checkpoint) {
            BorderLinkConfig.overrideBoothTimingsForTests(FAST);
            this.h = h;
            this.lane = new LaneRig(h, dir, 1, checkpoint);
            this.deskRel = lane.rel(-2, -2);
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
        }

        /** In front of the desk, where the passengers stand. */
        void standAtDesk(ServerPlayer p) { lane.moveTo(p, -3, -2); }

        /** Walk into the chamber once the entry is open. */
        void enter(ServerPlayer p) { lane.moveTo(p, -1, 0); }
    }

    private static UUID heldId(ServerPlayer p) { return ItemPassport.passportId(p.getMainHandItem()).orElse(null); }

    private static boolean verifying(Booth b) { return b.lane.reader().machineForTests().verifying(); }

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
                    // it faces the passengers, against the lane's direction of travel
                    Direction want = Direction.EAST.getOpposite();
                    if (Direction.fromYRot(o.getYRot()) != want) h.fail("the officer faces the approach: " + o.getYRot());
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
                    b.standAtDesk(p);
                    b.lane.tap(p);   // an automated tap must not get through either
                    b.desk().serve(p);
                    if (b.lane.reader().machineForTests().hasActiveTransaction()) h.fail("no transaction while unstaffed");
                    if (b.lane.entry() != DoorPhase.CLOSED) h.fail("the entry stays shut: " + b.lane.dbg());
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
                    b.lane.moveTo(p, -3, -1);
                    b.lane.tap(p);
                })
                .thenWaitUntil(() -> { if (b.lane.entry() != DoorPhase.OPEN) h.fail("the reader works as it always did, with no officer in between: " + b.lane.dbg(p)); })
                .thenExecute(() -> b.enter(p))
                .thenWaitUntil(() -> { if (b.lane.exit() != DoorPhase.OPEN) h.fail("and the lane lets the passenger through: " + b.lane.dbg(p)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aDeskThatDoesNotFaceTheApproachIsReportedAndNeverFailsOpen(GameTestHelper h) {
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
    public static void anApprovedPassengerIsInspectedStampedAndHandedTheirPassportBackBeforeTheEntryOpens(GameTestHelper h) { approved(h, Direction.EAST); }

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
        b.standAtDesk(p);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> {
                    b.lane.tap(p);   // the reader itself refers the passenger to the officer
                    if (b.lane.reader().machineForTests().hasActiveTransaction()) h.fail("the reader of a staffed lane does not take the passport");
                    if (!passport.equals(heldId(p))) h.fail("holding the passport");
                    b.officer().interact(p, InteractionHand.MAIN_HAND);   // talking to the officer is the way in
                })
                .thenWaitUntil(() -> { if (!verifying(b) || !b.officer().inspecting()) h.fail("the inspection runs with the entry shut and the officer shows it: " + b.lane.dbg(p)); })
                .thenExecute(() -> { if (b.lane.reader().boothSignState() != io.github.alexpitcher.borderlink.core.gate.OverheadState.IN_USE) h.fail("the sign shows processing while the officer inspects"); })
                .thenExecute(() -> {
                    ImmigrationOfficer o = b.officer();
                    if (!o.inspecting() || o.passengerId() != p.getId()) h.fail("the officer is serving this passenger");
                    if (o.proxy().getTag() == null || o.proxy().getTag().contains(ItemPassport.KEY_ID) || o.proxy().getTag().contains(ItemPassport.KEY_HOLDER) || o.proxy().getTag().contains(ItemPassport.KEY_SERIAL))
                        h.fail("the shown passport is cosmetic only: " + o.proxy().getTag());
                    if (!passport.equals(heldId(p))) h.fail("the real passport never leaves the passenger");
                    if (b.lane.entry() != DoorPhase.CLOSED || b.lane.exit() != DoorPhase.CLOSED) h.fail("both doors shut while the officer inspects");
                })
                .thenIdle(FAST.totalTicks() - 12)
                .thenExecute(() -> {
                    if (!verifying(b) || b.lane.entry() != DoorPhase.CLOSED) h.fail("the entry waits for the stamp and the return of the passport: " + b.lane.dbg(p));
                    if (b.officer().verdict() != Choreography.Verdict.APPROVED) h.fail("the stamp shows the approval");
                    if (b.lane.reader().boothSignState() != io.github.alexpitcher.borderlink.core.gate.OverheadState.AVAILABLE) h.fail("the sign agrees with the stamp and the gate's lights: " + b.lane.reader().boothSignState());
                    if (!passport.equals(heldId(p))) h.fail("passport still held");
                })
                .thenWaitUntil(() -> { if (b.lane.entry() != DoorPhase.OPEN) h.fail("the entry opens once the officer is done: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.officer().inspecting()) h.fail("the officer is idle again");
                    b.enter(p);   // the passenger steps to the side and through the gate
                })
                .thenWaitUntil(() -> { if (b.lane.exit() != DoorPhase.OPEN) h.fail("the exit opens after the short check: " + b.lane.dbg(p)); })
                .thenExecute(() -> b.lane.moveTo(p, 3, 0))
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
    public static void anApprovalRevokedWhileTheOfficerStampsKeepsTheEntryShutAndIsRecordedRefused(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.standAtDesk(p);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.desk().serve(p))
                .thenWaitUntil(() -> { if (!verifying(b) || b.officer().verdict() != Choreography.Verdict.APPROVED) h.fail("the stamp shows the approval: " + b.lane.dbg(p)); })
                .thenExecute(() -> b.lane.data.passports().revoke(passport, h.getLevel().getGameTime(), "revoked after the stamp, before the entry opens"))
                .thenWaitUntil(() -> { if (verifying(b)) h.fail("waiting for the officer to finish: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.lane.entry() == DoorPhase.OPEN || b.lane.entry() == DoorPhase.OPENING) h.fail("a stale approval must not open the entry: " + b.lane.dbg(p));
                    if (b.lane.reader().phase() != GatePhase.IDLE) h.fail("the lane is back at rest: " + b.lane.dbg(p));
                    if (b.lane.reader().boothSignState() != io.github.alexpitcher.borderlink.core.gate.OverheadState.CLOSED) h.fail("the sign shows the refusal while the lane holds it: " + b.lane.reader().boothSignState());
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    if (b.lane.entry() != DoorPhase.CLOSED || b.lane.exit() != DoorPhase.CLOSED) h.fail("both doors stay shut");
                    if (b.lane.crossingsOf(p) != 0) h.fail("no crossing from a stale approval");
                    var ev = b.lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50),
                            e -> p.getUUID().equals(e.playerId()) && b.lane.reader().equipmentId().equals(e.equipmentId())).rows();
                    if (ev.stream().filter(e -> e.outcome() == Outcome.REFUSED).count() != 1 || ev.stream().anyMatch(e -> e.outcome() == Outcome.CLEARED)) h.fail("one REFUSED event and no CLEARED: " + ev);
                    if (ev.stream().noneMatch(e -> io.github.alexpitcher.borderlink.core.security.SecurityAlarm.incidentKind(e)
                            .orElse(null) == io.github.alexpitcher.borderlink.core.security.SecurityAlarm.Kind.REVOKED_DOCUMENT
                            && !b.lane.data.ledger().acknowledged(e.id()))) h.fail("the console must see the unacknowledged booth incident");
                    if (!passport.equals(heldId(p))) h.fail("the passenger keeps their passport");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aWrongLanePassportIsRefusedAtOnceWithAQuickStamp(GameTestHelper h) {
        Booth b = new Booth(h, Direction.NORTH, AUR_TO_BOR);   // a nationals-only lane
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.standAtDesk(p);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.desk().serve(p))
                .thenIdle(2)
                .thenExecute(() -> {
                    ImmigrationOfficer o = b.officer();
                    if (!o.inspecting() || o.plan().inspect() != 0) h.fail("a refusal at the document check is a quick stamp, with no inspection");
                    if (o.verdict() != Choreography.Verdict.REFUSED) h.fail("refused");
                    if (b.lane.reader().machineForTests().hasActiveTransaction()) h.fail("nothing was admitted");
                })
                .thenWaitUntil(() -> { if (b.officer().inspecting()) h.fail("the officer finishes the return"); })
                .thenExecute(() -> {
                    if (b.lane.entry() != DoorPhase.CLOSED || b.lane.exit() != DoorPhase.CLOSED || b.lane.crossingsOf(p) != 0) h.fail("the doors never moved and nobody crossed: " + b.lane.dbg(p));
                    if (!passport.equals(heldId(p))) h.fail("passport kept");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aPassengerWithoutAPassportInHandIsToldToHoldOneAndNothingStarts(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        b.lane.give(p, "borealis");
        p.getInventory().selected = 5;   // the passport is in slot 0, not in hand
        b.standAtDesk(p);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.desk().serve(p))
                .thenIdle(10)
                .thenExecute(() -> {
                    if (b.lane.reader().phase() != GatePhase.IDLE || b.lane.reader().machineForTests().hasActiveTransaction()) h.fail("nothing starts: " + b.lane.dbg(p));
                    if (b.officer().inspecting()) h.fail("the officer has nothing to inspect");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------- interruptions

    @GameTest(template = "empty", timeoutTicks = T)
    public static void walkingAwayDuringTheInspectionEndsItAtOnceAndTheEntryNeverOpens(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.standAtDesk(p);
        long[] left = {0};
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.desk().serve(p))
                .thenWaitUntil(() -> { if (!verifying(b)) h.fail("inspecting"); })
                .thenExecute(() -> { b.lane.moveTo(p, -8, -2); left[0] = h.getTick(); })   // walked away from the desk, still online
                .thenWaitUntil(() -> { if (b.lane.reader().machineForTests().hasActiveTransaction()) h.fail("the attempt ends when the passenger walks away: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (h.getTick() - left[0] > 10) h.fail("ended promptly, not by a timeout: " + (h.getTick() - left[0]) + " ticks");
                    if (b.lane.reader().phase() != GatePhase.IDLE) h.fail("back at rest: " + b.lane.dbg(p));
                    if (!p.isAlive() || h.getLevel().getEntity(p.getUUID()) == null) h.fail("the passenger is still online");
                })
                .thenIdle(FAST.totalTicks() + 20)
                .thenExecute(() -> {
                    if (b.lane.entry() != DoorPhase.CLOSED || b.lane.exit() != DoorPhase.CLOSED) h.fail("the entry never opened: " + b.lane.dbg(p));
                    if (b.lane.crossingsOf(p) != 0) h.fail("no crossing");
                    if (b.officer().inspecting()) h.fail("the officer goes back to idle");
                    if (!passport.equals(heldId(p))) h.fail("passport intact");
                    var ev = b.lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50)).rows().stream().filter(e -> p.getUUID().equals(e.playerId())).toList();
                    if (ev.stream().noneMatch(e -> e.outcome() == Outcome.INTERRUPTED)) h.fail("the abandoned attempt is recorded once as interrupted: " + ev);
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------- the first layout (PR #72)

    /**
     * A booth built by the first staffed-booth prefab: a chamber-layout lane (reader at the exit line) with the desk one cell behind the reader,
     * facing the chamber. It must stay closed as unstaffed until rebuilt, never fall back to an automated e-gate, and refuse a direct reader tap.
     */
    @GameTest(template = "empty", timeoutTicks = T)
    public static void aBoothFromTheFirstLayoutStaysClosedUntilRebuiltAndItsReaderRefusesTaps(GameTestHelper h) {
        BorderLinkConfig.overrideBoothTimingsForTests(FAST);
        LaneRig lane = LaneRig.chamber(h, Direction.EAST, 1, BOR_TO_AUR);
        BlockPos deskRel = lane.rel(0, -1);   // #72: CheckpointPlan put the desk at depth, the reader at depth + 1, in the same column
        h.setBlock(deskRel, Blocks.BOOTH_DESK.get().defaultBlockState().setValue(BlockBoothDesk.FACING,
                io.github.alexpitcher.borderlink.block.LaneAssembler.lateral(Direction.EAST, true)));   // #72's passenger side: towards the chamber
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        h.startSequence()
                .thenWaitUntil(() -> {
                    if (lane.reader().phase() != GatePhase.OUT_OF_SERVICE || !Status.UNSTAFFED.equals(lane.reader().displayKey()) || !lane.reader().legacyBooth())
                        h.fail("an old booth is closed as unstaffed: " + lane.dbg());
                })
                .thenExecute(() -> {
                    if (h.getBlockState(lane.readerRel).getValue(io.github.alexpitcher.borderlink.block.BlockGateReader.STAFFED)) h.fail("the old reader keeps its own look");
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("nobody inside: the entry is shut: " + lane.dbg());
                    lane.moveTo(p, -1, 0);   // in the chamber, where an automated chamber reader would take the passport
                    lane.tap(p);
                    ((BlockEntityBoothDesk) h.getBlockEntity(deskRel)).serve(p);
                    if (lane.reader().machineForTests().hasActiveTransaction()) h.fail("neither the reader nor the officer starts anything: " + lane.dbg(p));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    if (lane.exit() != DoorPhase.CLOSED || lane.crossingsOf(p) != 0) h.fail("never through: " + lane.dbg(p));
                    if (lane.reader().phase() != GatePhase.OUT_OF_SERVICE) h.fail("still closed: " + lane.dbg(p));
                    lane.moveTo(p, -4, 0);
                    h.destroyBlock(deskRel);   // the owner takes the old booth down ...
                })
                .thenWaitUntil(() -> { if (lane.reader().phase() != GatePhase.IDLE || lane.reader().legacyBooth()) h.fail("... and the lane is an ordinary chamber gate again: " + lane.dbg()); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void theOfficerDisappearingMidInspectionEndsItSafelyAndNothingOpens(GameTestHelper h) {
        Booth b = new Booth(h, Direction.SOUTH, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.standAtDesk(p);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.desk().serve(p))
                .thenWaitUntil(() -> { if (!verifying(b)) h.fail("inspecting"); })
                .thenExecute(() -> b.officer().discard())
                .thenWaitUntil(() -> { if (b.lane.reader().phase() != GatePhase.OUT_OF_SERVICE) h.fail("unstaffed: " + b.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (b.lane.entry() == DoorPhase.OPEN || b.lane.exit() == DoorPhase.OPEN) h.fail("nobody is inside, so nothing opens: " + b.lane.dbg(p));
                    if (b.lane.crossingsOf(p) != 0) h.fail("no crossing");
                    if (!passport.equals(heldId(p))) h.fail("passport intact");
                    var ev = b.lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50)).rows().stream().filter(e -> p.getUUID().equals(e.playerId())).toList();
                    if (ev.stream().noneMatch(e -> e.outcome() == Outcome.INTERRUPTED)) h.fail("the interruption is recorded once: " + ev);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aRestartDuringTheInspectionInterruptsItAndNeverAdmitsLater(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        ServerPlayer p = b.lane.player();
        UUID passport = b.lane.give(p, "borealis");
        b.standAtDesk(p);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.desk().serve(p))
                .thenWaitUntil(() -> { if (!verifying(b)) h.fail("inspecting"); })
                .thenExecute(() -> {
                    BlockPos abs = h.absolutePos(b.lane.readerRel);
                    var tag = b.lane.reader().saveWithFullMetadata();
                    h.getLevel().setBlockEntity(BlockEntity.loadStatic(abs, h.getLevel().getBlockState(abs), tag));
                })
                .thenWaitUntil(() -> { if (b.lane.reader().machineForTests().hasActiveTransaction() || verifying(b)) h.fail("recovery ends the attempt: " + b.lane.dbg(p)); })
                .thenIdle(80)
                .thenExecute(() -> {
                    if (b.lane.exit() == DoorPhase.OPEN) h.fail("a stale approval is never replayed");
                    if (b.lane.crossingsOf(p) != 0) h.fail("no crossing");
                    if (b.officer().inspecting()) h.fail("the officer is idle");
                    if (!passport.equals(heldId(p))) h.fail("passport intact");
                    var ev = b.lane.data.ledger().query(Scope.ALL, EventQuery.all(0, 50)).rows().stream().filter(e -> p.getUUID().equals(e.playerId())).toList();
                    if (ev.stream().noneMatch(e -> e.outcome() == Outcome.INTERRUPTED)) h.fail("the interruption is recorded: " + ev);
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
        b.standAtDesk(p);
        b.lane.moveTo(q, -3, -3);
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> b.desk().serve(p))
                .thenWaitUntil(() -> { if (!verifying(b) || !b.officer().inspecting()) h.fail("inspecting"); })
                .thenExecute(() -> {
                    b.desk().serve(q);   // the next passenger asks for the desk while it is busy
                    if (!p.getUUID().equals(b.lane.reader().machineForTests().playerId())) h.fail("the inspection belongs to the first passenger");
                    if (!passport.equals(b.lane.reader().machineForTests().passportId())) h.fail("with the first passenger's passport, never " + otherPassport);
                    if (b.officer().passengerId() != p.getId()) h.fail("the officer keeps serving the first passenger");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------- the administrator's settings

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anAdminSetsTheBoothNumberTitleInspectionAndAppearanceAndCanCloseAndReopenIt(GameTestHelper h) {
        Booth b = new Booth(h, Direction.EAST, BOR_TO_AUR);
        ServerPlayer admin = b.lane.player();
        ServerPlayer passenger = b.lane.player();
        h.startSequence()
                .thenWaitUntil(b::ready)
                .thenExecute(() -> {
                    var id = b.lane.reader().equipmentId();
                    var settings = new io.github.alexpitcher.borderlink.core.booth.BoothSettings("b7", "Arrivals", true, 3, 2);
                    var req = new io.github.alexpitcher.borderlink.core.dashboard.Request.ConfigureBooth(id, null, settings);
                    // a player who administers nothing is refused, and nothing changes
                    var refused = io.github.alexpitcher.borderlink.admin.DashboardSessions.configureBooth(passenger, b.lane.data, req);
                    if (refused.ok() || !b.lane.reader().laneLabel().isEmpty()) h.fail("a non-administrator cannot change a booth: " + refused);
                    h.getLevel().getServer().getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(admin.getGameProfile(), 4, false));
                    var bad = io.github.alexpitcher.borderlink.admin.DashboardSessions.configureBooth(admin,
                            b.lane.data, new io.github.alexpitcher.borderlink.core.dashboard.Request.ConfigureBooth(id, null, new io.github.alexpitcher.borderlink.core.booth.BoothSettings("TOOLONG", "", true, 0, 0)));
                    if (bad.ok()) h.fail("invalid settings are refused by the server whatever the client sent");
                    var ok = io.github.alexpitcher.borderlink.admin.DashboardSessions.configureBooth(admin, b.lane.data, req);
                    if (!ok.ok()) h.fail("an operator may set up the booth: " + ok);
                    if (!"B7".equals(b.lane.reader().laneLabel())) h.fail("the booth number is the lane label: " + b.lane.reader().laneLabel());
                    if (!"Arrivals".equals(b.desk().title())) h.fail("the sign title is kept on the desk");
                    if (b.desk().timings().inspectTicks() != 60) h.fail("a 3 s inspection: " + b.desk().timings());
                    if (b.officer().appearance() != 2) h.fail("the officer takes the chosen appearance");
                    var snap = io.github.alexpitcher.borderlink.admin.DashboardSessions.snapshotFor(admin);
                    if (snap.equipment().stream().noneMatch(e -> id.equals(e.id()) && e.booth() != null && "B7".equals(e.booth().laneLabel()) && "Arrivals".equals(e.booth().title())))
                        h.fail("the dashboard shows the booth's settings with its gate");
                    // close the booth
                    io.github.alexpitcher.borderlink.admin.DashboardSessions.configureBooth(admin, b.lane.data, new io.github.alexpitcher.borderlink.core.dashboard.Request.ConfigureBooth(id, null,
                            new io.github.alexpitcher.borderlink.core.booth.BoothSettings("B7", "Arrivals", false, 3, 2)));
                })
                .thenWaitUntil(() -> { if (!b.officers().isEmpty() || !Status.UNSTAFFED.equals(b.lane.reader().displayKey())) h.fail("a closed booth has no officer and is out of service: " + b.lane.dbg()); })
                .thenExecute(() -> io.github.alexpitcher.borderlink.admin.DashboardSessions.configureBooth(admin, b.lane.data, new io.github.alexpitcher.borderlink.core.dashboard.Request.ConfigureBooth(
                        b.lane.reader().equipmentId(), null, new io.github.alexpitcher.borderlink.core.booth.BoothSettings("B7", "Arrivals", true, 3, 2))))
                .thenWaitUntil(b::ready)
                .thenExecute(() -> {
                    if (b.officer().appearance() != 2) h.fail("the officer who comes back on duty has the chosen appearance");
                    h.getLevel().getServer().getPlayerList().getOps().remove(admin.getGameProfile());
                })
                .thenSucceed();
    }
}
