package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.ServiceApprovalService;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.api.ApiAdvisory;
import io.github.alexpitcher.borderlink.api.ApiApproval;
import io.github.alexpitcher.borderlink.api.BorderLinkApi;
import io.github.alexpitcher.borderlink.api.event.BorderLinkChangedEvent;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.service.ServiceApprovals;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The public integration API (#230-#235, ADR 0016) against a real server world: the same objects another mod would use, real gates, real territory and the
 * real Forge event bus. Each test uses ids of its own because the local GameTest world persists between runs.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class IntegrationApiGameTests {

    private static final String AUR = "borderlink_example:aurelia";
    private static final String BOR = "borderlink_example:borealis";
    private static final int T = 900;
    private static final List<String> ROUTE = List.of(AUR, BOR);

    private static void claim(GameTestHelper h, LaneRig lane) {
        var r = TerritoryService.applyEdits(lane.data, TerritoryGameTests.ADMIN, lane.data.territory().map().revision(),
                List.of(new Edit.Add(AUR, TerritoryGameTests.dim(h), TerritoryGameTests.zone(h, lane, -5, -1)),
                        new Edit.Add(BOR, TerritoryGameTests.dim(h), TerritoryGameTests.zone(h, lane, 0, 5))), 1L);
        if (!r.ok()) h.fail("territory edit rejected: " + r.failure() + " " + r.rejection() + " " + r.detail());
    }

    /** Collects change events for the length of a test; call {@code close} (also on failure paths that matter) so a leftover listener cannot colour another test. */
    private static final class Events implements AutoCloseable {
        final List<BorderLinkChangedEvent> seen = Collections.synchronizedList(new ArrayList<>());
        private final Consumer<BorderLinkChangedEvent> listener = seen::add;

        Events() { MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, BorderLinkChangedEvent.class, listener); }

        boolean has(BorderLinkChangedEvent.Kind kind, java.util.function.Predicate<BorderLinkChangedEvent> p) {
            synchronized (seen) { return seen.stream().anyMatch(e -> e.kind() == kind && p.test(e)); }
        }

        @Override public void close() { MinecraftForge.EVENT_BUS.unregister(listener); }
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void apiAnswersWhichCountryAndWhichBordersAreCrossed(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, net.minecraft.core.Direction.EAST, 1, null);
        claim(h, lane);
        var api = BorderLinkApi.of(h.getLevel().getServer());
        String dim = TerritoryGameTests.dim(h);
        BlockPos behind = h.absolutePos(lane.rel(-3, 0)), ahead = h.absolutePos(lane.rel(3, 0));
        h.startSequence()
                .thenExecute(() -> {
                    if (!BorderLinkApi.isCompatible(BorderLinkApi.API_VERSION)) h.fail("the api is compatible with its own version");
                    if (api.countries().stream().noneMatch(c -> c.id().equals(AUR)) || api.countries().stream().noneMatch(c -> c.id().equals(BOR))) h.fail("both countries are listed");
                    if (!AUR.equals(api.countryAt(dim, behind.getX(), behind.getZ()))) h.fail("behind the gate is Aurelia, got '" + api.countryAt(dim, behind.getX(), behind.getZ()) + "'");
                    if (!BOR.equals(api.countryAt(dim, ahead.getX(), ahead.getZ()))) h.fail("ahead of the gate is Borealis");
                    if (!api.countryAt("minecraft:the_end", behind.getX(), behind.getZ()).isEmpty()) h.fail("another dimension has no country here");
                    if (api.regions(dim).stream().noneMatch(r -> r.countryId().equals(AUR))) h.fail("regions are listed per dimension");
                    var crossings = api.crossings(dim, behind.getX(), behind.getZ(), ahead.getX(), ahead.getZ());
                    if (crossings.size() != 1 || !crossings.get(0).betweenCountries() || !AUR.equals(crossings.get(0).fromCountryId()) || !BOR.equals(crossings.get(0).toCountryId())) {
                        h.fail("one crossing from Aurelia into Borealis expected, got " + crossings);
                    }
                    if (!api.countriesAlong(dim, behind.getX(), behind.getZ(), ahead.getX(), ahead.getZ()).equals(List.of(AUR, BOR))) h.fail("countries along the line, in order");
                    if (!api.countriesAlong(dim, ahead.getX(), ahead.getZ(), behind.getX(), behind.getZ()).equals(List.of(BOR, AUR))) h.fail("and reversed");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aRealGateIsAControlPointAndClosingItIsAnAdvisoryWithEvents(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, net.minecraft.core.Direction.EAST, 1, null);
        claim(h, lane);
        var api = BorderLinkApi.of(h.getLevel().getServer());
        Events events = new Events();
        String[] id = {""};
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("gate not registered"); })
                .thenExecute(() -> {
                    id[0] = lane.reader().equipmentId().toString();
                    var r = TerritoryService.configureGate(lane.data, TerritoryGameTests.ADMIN, lane.reader().equipmentId(), Direction.DEPARTURE, BOR, "", LaneMode.ALL, 5L);
                    if (!r.ok()) h.fail("configure rejected " + r.failure() + " " + r.detail());
                })
                .thenExecute(() -> {
                    var cp = api.controlPoints(TerritoryGameTests.dim(h)).stream().filter(c -> c.id().equals(id[0])).findFirst().orElse(null);
                    if (cp == null) h.fail("the configured gate is a control point");
                    // the reader stands in Aurelia and the administrator set it to depart to Borealis: Aurelia checks people leaving
                    if (!AUR.equals(cp.locationCountryId()) || !AUR.equals(cp.originCountryId()) || !BOR.equals(cp.destinationCountryId()) || !AUR.equals(cp.authorityCountryId())) h.fail("wrong countries " + cp);
                    BlockPos abs = h.absolutePos(lane.readerRel);
                    if (cp.x() != abs.getX() || cp.y() != abs.getY() || cp.z() != abs.getZ()) h.fail("position " + cp + " vs " + abs);
                    if (!cp.active()) h.fail("a working gate is active");
                    if (!events.has(BorderLinkChangedEvent.Kind.CONTROL_POINT_ADDED, e -> id[0].equals(e.controlPointId()))) h.fail("CONTROL_POINT_ADDED was not posted");
                    if (api.advisories().stream().anyMatch(a -> a.controlPointId().equals(id[0]))) h.fail("an open gate is no advisory");
                })
                .thenExecute(() -> lane.data.bms().setOps(lane.reader().equipmentId(), BmsState.Ops.CLOSED, "tester", 1_700_000_000_000L))
                .thenExecute(() -> {
                    var adv = api.advisories().stream().filter(a -> a.controlPointId().equals(id[0])).findFirst().orElse(null);
                    if (adv == null || adv.kind() != ApiAdvisory.Kind.CROSSING_CLOSED) h.fail("a closed gate is a CROSSING_CLOSED advisory, got " + adv);
                    if (!adv.messageKey().equals("borderlink.advisory.crossing_closed") || adv.startedMillisUtc() != 1_700_000_000_000L) h.fail("key and start time " + adv);
                    if (adv.messageArgs().size() != 2) h.fail("two arguments: origin and destination names, got " + adv.messageArgs());
                    if (api.controlPoints(TerritoryGameTests.dim(h)).stream().filter(c -> c.id().equals(id[0])).anyMatch(c -> c.active())) h.fail("a closed gate is not active");
                    if (!events.has(BorderLinkChangedEvent.Kind.ADVISORY_STARTED, e -> e.controlPointId().equals(adv.id()))) h.fail("ADVISORY_STARTED was not posted");
                })
                .thenExecute(() -> lane.data.bms().setOps(lane.reader().equipmentId(), BmsState.Ops.NORMAL, "tester", 1_700_000_001_000L))
                .thenExecute(() -> {
                    if (api.advisories().stream().anyMatch(a -> a.controlPointId().equals(id[0]))) h.fail("reopening ends the advisory");
                    if (!events.has(BorderLinkChangedEvent.Kind.ADVISORY_ENDED, e -> e.controlPointId().startsWith(id[0]))) h.fail("ADVISORY_ENDED was not posted");
                    events.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void approvalsRequireEachCountrysAnswerBeforeAServiceMayEnter(GameTestHelper h) {
        var server = h.getLevel().getServer();
        var api = BorderLinkApi.of(server);
        BorderLinkData data = BorderLinkData.get(server);
        String service = "gametest-" + UUID.randomUUID();
        Events events = new Events();
        h.startSequence()
                .thenExecute(() -> {
                    var asked = api.requestApprovals(service, List.of(AUR, BOR, "borderlink_example:nowhere"), "Rail Co");
                    if (asked.changed() != 2 || asked.complete() || !asked.unknown().equals(List.of("borderlink_example:nowhere"))) h.fail("two real countries are asked and the unknown one is reported, got " + asked);
                    if (api.mayEnter(service, AUR) || api.isCleared(service, ROUTE)) h.fail("nothing is approved yet: no entry");
                    if (!events.has(BorderLinkChangedEvent.Kind.APPROVAL_REQUESTED, e -> service.equals(e.serviceId()) && AUR.equals(e.countryId()))) h.fail("APPROVAL_REQUESTED not posted");
                    var nobody = new TerritoryService.Actor(UUID.randomUUID(), "Steve", false);
                    if (ServiceApprovalService.decide(data, nobody, service, AUR, ServiceApprovals.State.APPROVED, "", 1L).ok()) h.fail("an ordinary player cannot answer");
                    if (!ServiceApprovalService.decide(data, TerritoryGameTests.ADMIN, service, AUR, ServiceApprovals.State.APPROVED, "welcome", 2L).ok()) h.fail("a global administrator can answer");
                    if (!api.mayEnter(service, AUR)) h.fail("Aurelia approved: may enter Aurelia");
                    if (api.mayEnter(service, BOR)) h.fail("Borealis has not approved: must not enter Borealis");
                    if (api.isCleared(service, ROUTE)) h.fail("not cleared until every country approved");
                    if (!events.has(BorderLinkChangedEvent.Kind.APPROVAL_APPROVED, e -> service.equals(e.serviceId()) && AUR.equals(e.countryId()))) h.fail("APPROVAL_APPROVED not posted");
                    ServiceApprovalService.decide(data, TerritoryGameTests.ADMIN, service, BOR, ServiceApprovals.State.APPROVED, "", 3L);
                    if (!api.isCleared(service, ROUTE)) h.fail("both approved: cleared");
                })
                .thenExecute(() -> {   // survives a save and a reload, exactly as the world file does
                    var reloaded = BorderLinkData.load(data.save(new CompoundTag()));
                    if (!reloaded.approvals().mayEnter(service, AUR) || !reloaded.approvals().mayEnter(service, BOR)) h.fail("approvals must survive a save and reload");
                })
                .thenExecute(() -> {
                    ServiceApprovalService.decide(data, TerritoryGameTests.ADMIN, service, BOR, ServiceApprovals.State.WITHDRAWN, "strike", 4L);
                    if (api.mayEnter(service, BOR) || api.isCleared(service, ROUTE)) h.fail("withdrawn: no entry, no longer cleared");
                    if (api.approvals(service).stream().filter(a -> a.countryId().equals(BOR)).noneMatch(a -> a.state() == ApiApproval.State.WITHDRAWN && a.reason().equals("strike"))) h.fail("the withdrawal and its note are listed");
                    if (!events.has(BorderLinkChangedEvent.Kind.APPROVAL_WITHDRAWN, e -> service.equals(e.serviceId()) && BOR.equals(e.countryId()))) h.fail("APPROVAL_WITHDRAWN not posted");
                    if (!api.forgetService(service) || !api.approvals(service).isEmpty()) h.fail("forgetting a service removes its approvals");
                    if (!events.has(BorderLinkChangedEvent.Kind.APPROVAL_REMOVED, e -> service.equals(e.serviceId()) && BOR.equals(e.countryId()))) h.fail("APPROVAL_REMOVED not posted");
                    events.close();
                })
                .thenSucceed();
    }
}
