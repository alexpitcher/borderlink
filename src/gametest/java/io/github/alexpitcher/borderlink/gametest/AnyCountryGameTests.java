package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** A departure gate to any country (#258), set up as the gate screen does it and then used by a passenger. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class AnyCountryGameTests {

    private static final String AUR = "borderlink_example:aurelia";
    private static final String BOR = "borderlink_example:borealis";
    private static final int T = 900;

    /** A lane standing in Aurelia whose gate is not bound to anything yet. */
    private static LaneRig laneInAurelia(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, net.minecraft.core.Direction.EAST, 1, null);
        BlockPos a = h.absolutePos(new BlockPos(0, LaneRig.Y, 0)), b = h.absolutePos(new BlockPos(10, LaneRig.Y, 10));
        var r = TerritoryService.applyEdits(lane.data, TerritoryGameTests.ADMIN, lane.data.territory().map().revision(),
                List.of(new Edit.Add(AUR, TerritoryGameTests.dim(h), Rect.ofCorners(a.getX(), a.getZ(), b.getX(), b.getZ()))), 1L);
        if (!r.ok()) h.fail("territory edit rejected: " + r.failure() + " " + r.rejection() + " " + r.detail());
        return lane;
    }

    private static TerritoryService.Result configure(LaneRig lane, Direction dir, String authority) {
        return TerritoryService.configureGate(lane.data, TerritoryGameTests.ADMIN, lane.reader().equipmentId(), dir, GateSetting.ANY_COUNTRY, authority, LaneMode.ALL, 2L);
    }

    private static List<BorderEvent> eventsOf(BorderLinkData data, ServerPlayer p) {
        return data.ledger().query(Scope.ALL, EventQuery.all(0, 50).withPlayer(p.getGameProfile().getName())).rows().stream()
                .filter(e -> p.getUUID().equals(e.playerId())).toList();
    }

    private static void assertRecord(GameTestHelper h, BorderLinkData data, ServerPlayer p, UUID passport, String when) {
        var events = eventsOf(data, p);
        if (events.size() != 1) h.fail(when + ": expected one event, got " + events);
        BorderEvent e = events.get(0);
        if (e.clearance() != Clearance.DEPARTURE || !passport.equals(e.passportId())) h.fail(when + ": wrong event " + e);
        if (!AUR.equals(e.fromCountryId()) || !AUR.equals(e.authorityCountryId())) h.fail(when + ": wrong origin/authority " + e);
        if (!e.toCountryId().isEmpty()) h.fail(when + ": no destination country may be recorded, got " + e.toCountryId());
        var crossings = data.crossings().forHolder(p.getUUID(), 10);
        if (crossings.size() != 1 || !crossings.get(0).toCountryId().isEmpty()) h.fail(when + ": wrong crossing record " + crossings);
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aPassengerDepartsThroughAnAnyCountryGate(GameTestHelper h) {
        LaneRig lane = laneInAurelia(h);
        ServerPlayer p = lane.player();
        UUID passport = lane.give(p, "borealis");
        lane.moveTo(p, -4, -1);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("not registered"); })
                .thenExecute(() -> {
                    if (configure(lane, Direction.ARRIVAL, "").ok()) h.fail("there is no arrival from any country");
                    if (configure(lane, Direction.DEPARTURE, BOR).ok()) h.fail("no foreign country can run an any-country departure");
                    var r = configure(lane, Direction.DEPARTURE, "");
                    if (!r.ok()) h.fail("configure rejected: " + r.failure() + " " + r.detail());
                })
                .thenWaitUntil(() -> { if (lane.reader().checkpointId().isEmpty()) h.fail("the gate should bind itself"); })
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open; " + lane.dbg(p)); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open; " + lane.dbg(p)); })
                .thenExecute(() -> lane.moveTo(p, 3, 0))
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail("crossing should be recorded; " + lane.dbg(p)); })
                .thenExecute(() -> {
                    assertRecord(h, lane.data, p, passport, "live");
                    BorderLinkData back = BorderLinkData.load(lane.data.save(new CompoundTag()));
                    assertRecord(h, back, p, passport, "after reload");
                    var cp = back.definitions().checkpoint(lane.reader().checkpointId());
                    if (cp.isEmpty() || !cp.get().anyDestination()) h.fail("the checkpoint should reload, got " + cp);
                })
                .thenSucceed();
    }

    /** Sets the gate up, lets {@code prepare} arrange the passenger's document, and expects a refusal at the reader. */
    private static void refused(GameTestHelper h, String reason, java.util.function.BiConsumer<LaneRig, ServerPlayer> prepare) {
        LaneRig lane = laneInAurelia(h);
        ServerPlayer p = lane.player();
        lane.moveTo(p, -4, -1);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("not registered"); })
                .thenExecute(() -> { if (!configure(lane, Direction.DEPARTURE, "").ok()) h.fail("configure rejected"); })
                .thenWaitUntil(() -> { if (lane.reader().checkpointId().isEmpty()) h.fail("the gate should bind itself"); })
                .thenExecute(() -> { prepare.accept(lane, p); lane.tap(p); })
                .thenIdle(20)
                .thenExecute(() -> {
                    if (!lane.reader().displayKey().equals(reason)) h.fail("expected " + reason + ", was " + lane.reader().displayKey());
                    if (lane.entry() != DoorPhase.CLOSED || lane.exit() != DoorPhase.CLOSED) h.fail("no door may open");
                    if (lane.crossingsOf(p) != 0) h.fail("a refused passenger must not be recorded as crossed");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anAnyCountryGateRefusesARevokedPassport(GameTestHelper h) {
        refused(h, "borderlink.denial.document_revoked", (lane, p) ->
                lane.data.passports().revoke(lane.give(p, "borealis"), h.getLevel().getGameTime(), "test"));
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anAnyCountryGateRefusesSomeoneElsesPassport(GameTestHelper h) {
        refused(h, "borderlink.denial.wrong_holder", (lane, p) -> {
            ServerPlayer owner = lane.player();
            lane.give(owner, "borealis");
            for (var stack : owner.getInventory().items) if (!stack.isEmpty()) p.getInventory().add(stack.copy());
        });
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anAnyCountryGateRefusesNoPassport(GameTestHelper h) {
        refused(h, "borderlink.denial.no_document", (lane, p) -> {});
    }
}
