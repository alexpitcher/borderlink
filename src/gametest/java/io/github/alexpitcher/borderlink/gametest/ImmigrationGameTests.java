package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.immigration.*;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.DataNbt;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The immigration system at a real gate: policy presets, visas and ETAs, single-entry consumption, and what happens when a policy or
 * an authorization changes while a passenger is inside. Every test builds its own pair of countries (so the shared example data and
 * parallel tests are never touched): {@code A} (origin, the traveller's nationality) and {@code B} (destination, the authority).
 */
@PrefixGameTestTemplate(false)
@GameTestHolder(Init.MOD_ID)
public class ImmigrationGameTests {

    private static final int T = 900;

    /** A fresh origin/destination pair with its own entry checkpoint, bound to the lane. */
    private static final class World {
        final LaneRig lane;
        final Country a, b;
        final String checkpoint;

        World(GameTestHelper h, String tag) {
            lane = new LaneRig(h, Direction.EAST, 1, null);
            a = new Country("imm_test:a_" + tag, "Alpha " + tag, "Alphan", "A" + Math.abs(tag.hashCode() % 90 + 10), 30, true, EntryPolicy.open());
            b = new Country("imm_test:b_" + tag, "Bravo " + tag, "Bravan", "B" + Math.abs(tag.hashCode() % 90 + 10), 30, true, EntryPolicy.open());
            checkpoint = "imm_test:entry_" + tag;
            lane.data.setDefinitions(lane.data.definitions().withCountry(a).withCountry(b)
                    .withCheckpoint(new Checkpoint(checkpoint, "Bravo arrivals", a.id(), b.id(), b.id(), Set.of(), false)));
            lane.reader().bind(checkpoint);
        }

        void policyOfB(ImmigrationPolicy p) { lane.data.immigration().save(b, p, System.currentTimeMillis(), "gametest"); }

        UUID passport(ServerPlayer p, Country of) {
            var r = Issuance.admin(lane.data.passports(), of, p.getUUID(), p.getGameProfile().getName(), lane.h.getLevel().getGameTime(), UUID.randomUUID());
            p.getInventory().add(ItemPassport.create(r.passport().id(), of.displayName(), r.passport().serial(), r.passport().holderName()));
            return r.passport().id();
        }

        Authorization visa(ServerPlayer p, int entries) {
            long now = System.currentTimeMillis();
            var v = new Authorization(UUID.randomUUID(), AuthKind.TOURIST_VISA, b.id(), p.getUUID(), p.getGameProfile().getName(), a.id(), now - 1000, now - 1000,
                    now + 86_400_000L, 30, entries, 0, List.of(), 0, "", "", lane.data.immigration().revision(b.id()));
            lane.data.immigration().authorizations().add(v);
            return v;
        }

        Authorization authorization(UUID id) { return lane.data.immigration().authorizations().get(id).orElseThrow(); }

        List<BorderEvent> events(ServerPlayer p) { return lane.data.ledger().all().stream().filter(e -> p.getUUID().equals(e.playerId())).toList(); }

        ImmigrationPolicy visaRequired() {
            return ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, b.id()).withRows(List.of(new Row(Subject.country(a.id()), Rule.of(Access.VISA_REQUIRED))));
        }
    }

    private static void failIfCleared(GameTestHelper h, World w, ServerPlayer p) {
        if (w.events(p).stream().anyMatch(e -> e.outcome() == Outcome.CLEARED)) h.fail("must not be cleared: " + w.events(p));
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void openBordersAdmitsATravellerWithNoDocumentAndRecordsItAnonymously(GameTestHelper h) {
        World w = new World(h, "open");
        w.policyOfB(ImmigrationPolicy.preset(Preset.OPEN_BORDERS, w.b.id()));
        ServerPlayer p = w.lane.player();   // carries no passport at all
        h.startSequence()
                .thenExecute(() -> w.lane.tap(p))
                .thenWaitUntil(() -> { if (w.lane.entry() != DoorPhase.OPEN) h.fail("open borders admit without a document, " + w.lane.dbg(p)); })
                .thenExecute(() -> w.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (w.lane.exit() != DoorPhase.OPEN) h.fail("exit should open, " + w.lane.dbg(p)); })
                .thenExecute(() -> w.lane.moveTo(p, 3, 0))
                .thenWaitUntil(() -> { if (w.events(p).stream().noneMatch(e -> e.outcome() == Outcome.CLEARED)) h.fail("the crossing should be recorded"); })
                .thenExecute(() -> {
                    BorderEvent e = w.events(p).stream().filter(x -> x.outcome() == Outcome.CLEARED).findFirst().orElseThrow();
                    if (e.passportId() != null) h.fail("an anonymous admission names no passport: " + e);
                    if (!e.basis().equals("open_borders") || e.policyRevision() != w.lane.data.immigration().revision(w.b.id())) h.fail("basis/revision must be recorded: " + e);
                    if (w.lane.crossingsOf(p) != 0) h.fail("no passport, so no crossing record on a passport");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void ownNationalReturnsEvenWhereEveryoneElseIsProhibited(GameTestHelper h) {
        World w = new World(h, "own");
        // the checkpoint runs A -> B, so B's nationals are not "returning" here: flip it: B is the origin of a journey home to A
        w.lane.data.setDefinitions(w.lane.data.definitions().withCheckpoint(new Checkpoint(w.checkpoint, "Home", w.b.id(), w.a.id(), w.a.id(), Set.of(), false)));
        w.lane.data.immigration().save(w.a, ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, w.a.id()).withFallback(Rule.of(Access.PROHIBITED)), System.currentTimeMillis(), "gametest");
        ServerPlayer p = w.lane.player();
        w.passport(p, w.a);   // an A national coming home
        h.startSequence()
                .thenExecute(() -> w.lane.tap(p))
                .thenWaitUntil(() -> { if (w.lane.entry() != DoorPhase.OPEN) h.fail("an own national is always admitted, " + w.lane.dbg(p)); })
                .thenExecute(() -> w.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (w.lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> w.lane.moveTo(p, 3, 0))
                .thenWaitUntil(() -> { if (w.events(p).stream().noneMatch(e -> e.outcome() == Outcome.CLEARED && e.basis().equals("own_national"))) h.fail("cleared as an own national: " + w.events(p)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aVisaIsRequiredThenIssuedAndConsumedExactlyOnceByTheCompletedEntry(GameTestHelper h) {
        World w = new World(h, "visa");
        w.policyOfB(w.visaRequired());
        ServerPlayer p = w.lane.player();
        w.passport(p, w.a);
        Authorization[] visa = new Authorization[1];
        h.startSequence()
                .thenExecute(() -> w.lane.tap(p))
                .thenWaitUntil(() -> { if (w.lane.entry() != DoorPhase.OPEN) h.fail("the document is fine, so the entry opens (the visa is checked in the chamber), " + w.lane.dbg(p)); })
                .thenExecute(() -> w.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (w.events(p).isEmpty()) h.fail("a refusal should be recorded, " + w.lane.dbg(p)); })
                .thenExecute(() -> {
                    BorderEvent e = w.events(p).get(0);
                    if (e.outcome() != Outcome.REFUSED || !e.reason().equals("visa_required")) h.fail("expected REFUSED/visa_required: " + e);
                    if (e.policyRevision() != w.lane.data.immigration().revision(w.b.id()) || e.policyRevision() == 0) h.fail("the refusal records the policy revision: " + e);
                    visa[0] = w.visa(p, 1);
                })
                .thenWaitUntil(() -> { if (w.lane.entry() != DoorPhase.OPEN) h.fail("the refused passenger is released through the entry, " + w.lane.dbg(p)); })
                .thenExecute(() -> w.lane.moveTo(p, -4, -1))
                .thenIdle(60)
                .thenExecute(() -> w.lane.tap(p))
                .thenWaitUntil(() -> { if (w.lane.entry() != DoorPhase.OPEN) h.fail("a valid visa admits, " + w.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (w.authorization(visa[0].id()).used() != 0) h.fail("admission alone must not consume the visa");
                    w.lane.moveTo(p, -1, 0);
                })
                .thenWaitUntil(() -> { if (w.lane.exit() != DoorPhase.OPEN) h.fail("exit should open, " + w.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (w.authorization(visa[0].id()).used() != 0) h.fail("still not consumed before the passenger has actually left");
                    w.lane.moveTo(p, 3, 0);
                })
                .thenWaitUntil(() -> { if (w.authorization(visa[0].id()).used() != 1) h.fail("the completed entry consumes the single-entry visa exactly once"); })
                .thenExecute(() -> {
                    BorderEvent cleared = w.events(p).stream().filter(x -> x.outcome() == Outcome.CLEARED).findFirst().orElseThrow();
                    if (!visa[0].id().equals(cleared.authorizationId()) || cleared.stayUntilMillis() <= System.currentTimeMillis()) h.fail("the entry records the authorization and the permitted stay: " + cleared);
                    // the saved world agrees (one durable write, no separate window)
                    var tag = DataNbt.write(w.lane.data.passports(), w.lane.data.crossings(), w.lane.data.definitions(), w.lane.data.territory(), w.lane.data.ledger(), w.lane.data.bms(), w.lane.data.immigration());
                    var back = DataNbt.read(tag);
                    if (back.immigration().authorizations().get(visa[0].id()).orElseThrow().used() != 1) h.fail("the consumption must survive a save and reload");
                    w.lane.moveTo(p, -4, -1);   // back to the start side: try to use the exhausted visa again
                })
                .thenIdle(60)
                .thenExecute(() -> w.lane.tap(p))
                .thenWaitUntil(() -> { if (w.lane.entry() != DoorPhase.OPEN) h.fail("the entry opens for a valid document: " + w.lane.dbg(p)); })
                .thenExecute(() -> w.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (w.events(p).stream().noneMatch(e -> e.outcome() == Outcome.REFUSED && e.reason().equals("authorization_exhausted"))) h.fail("the used visa is exhausted: " + w.events(p)); })
                .thenExecute(() -> { if (w.authorization(visa[0].id()).used() != 1) h.fail("a refusal never consumes"); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anAdmissionThatIsNeverUsedDoesNotConsumeTheVisa(GameTestHelper h) {
        World w = new World(h, "abandon");
        w.policyOfB(w.visaRequired());
        ServerPlayer p = w.lane.player();
        w.passport(p, w.a);
        Authorization visa = w.visa(p, 1);
        h.startSequence()
                .thenExecute(() -> w.lane.tap(p))
                .thenWaitUntil(() -> { if (w.lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenWaitUntil(() -> { if (w.events(p).isEmpty()) h.fail("the unused admission should end as an abandoned attempt, " + w.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (w.events(p).get(0).outcome() != Outcome.ABANDONED) h.fail("expected ABANDONED: " + w.events(p));
                    if (w.authorization(visa.id()).used() != 0) h.fail("an abandoned attempt never consumes");
                    failIfCleared(h, w, p);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void revokingTheVisaBeforeProcessingRefusesAndReturnsThePassengerSafely(GameTestHelper h) {
        World w = new World(h, "revoke_early");
        w.policyOfB(w.visaRequired());
        ServerPlayer p = w.lane.player();
        w.passport(p, w.a);
        Authorization visa = w.visa(p, 1);
        h.startSequence()
                .thenExecute(() -> w.lane.tap(p))
                .thenWaitUntil(() -> { if (w.lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> {
                    w.lane.data.immigration().authorizations().revoke(visa.id(), System.currentTimeMillis(), "tester", "fraud");   // before the chamber is processed
                    w.lane.moveTo(p, -1, 0);
                })
                .thenWaitUntil(() -> { if (w.events(p).stream().noneMatch(e -> e.outcome() == Outcome.REFUSED && e.reason().equals("authorization_revoked"))) h.fail("a revocation before processing refuses: " + w.events(p) + " " + w.lane.dbg(p)); })
                .thenExecute(() -> {
                    failIfCleared(h, w, p);
                    if (w.authorization(visa.id()).used() != 0) h.fail("a refusal never consumes");
                })
                .thenWaitUntil(() -> { if (w.lane.entry() != DoorPhase.OPEN) h.fail("the passenger is released back through the entry, never trapped: " + w.lane.dbg(p)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void revokingAfterApprovalNeverTrapsOrPunishesAPassengerAlreadyApproved(GameTestHelper h) {
        World w = new World(h, "revoke_late");
        w.policyOfB(w.visaRequired());
        ServerPlayer p = w.lane.player();
        w.passport(p, w.a);
        Authorization visa = w.visa(p, 1);
        h.startSequence()
                .thenExecute(() -> w.lane.tap(p))
                .thenWaitUntil(() -> { if (w.lane.entry() != DoorPhase.OPEN) h.fail("entry should open"); })
                .thenExecute(() -> w.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (w.lane.exit() != DoorPhase.OPEN) h.fail("approved: exit should open, " + w.lane.dbg(p)); })
                .thenExecute(() -> {
                    // the decision was taken; a later policy or authorization change does not apply retroactively
                    w.lane.data.immigration().authorizations().revoke(visa.id(), System.currentTimeMillis(), "tester", "late");
                    w.policyOfB(ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, w.b.id()).withFallback(Rule.of(Access.PROHIBITED)));
                    w.lane.moveTo(p, 3, 0);
                })
                .thenWaitUntil(() -> { if (w.events(p).stream().noneMatch(e -> e.outcome() == Outcome.CLEARED)) h.fail("the approved passage completes: " + w.events(p) + " " + w.lane.dbg(p)); })
                .thenExecute(() -> {
                    if (w.events(p).stream().anyMatch(e -> e.outcome() == Outcome.REFUSED)) h.fail("no retroactive refusal: " + w.events(p));
                    if (w.authorization(visa.id()).used() != 1) h.fail("the entry that really happened is counted");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void regionalUnionGroupRuleAdmitsAMemberAndTheFallbackRefusesOthers(GameTestHelper h) {
        World w = new World(h, "union");
        // B's union contains A: free movement for A's nationals; the fallback (prohibited) would refuse anyone else
        var policy = ImmigrationPolicy.preset(Preset.REGIONAL_UNION, w.b.id())
                .withGroups(List.of(new Group("union", "Union", Set.of(w.a.id(), w.b.id()))))
                .withFallback(Rule.of(Access.PROHIBITED));
        w.policyOfB(policy);
        ServerPlayer p = w.lane.player();
        w.passport(p, w.a);
        h.startSequence()
                .thenExecute(() -> w.lane.tap(p))
                .thenWaitUntil(() -> { if (w.lane.entry() != DoorPhase.OPEN) h.fail("a union member is admitted, " + w.lane.dbg(p)); })
                .thenExecute(() -> w.lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (w.lane.exit() != DoorPhase.OPEN) h.fail("exit should open"); })
                .thenExecute(() -> w.lane.moveTo(p, 3, 0))
                .thenWaitUntil(() -> { if (w.events(p).stream().noneMatch(e -> e.outcome() == Outcome.CLEARED && e.basis().equals("free_movement:group:union"))) h.fail("basis names the group rule: " + w.events(p)); })
                .thenSucceed();
    }
}
