package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.AutoCheckpoints;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.model.CrossingRecord;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Automatic equipment registration on a real server level: gates are given jurisdiction from the territory map alone, with
 * no command, file or coordinate entry. Zones are laid out inside each test's own 11x11 footprint so parallel tests never
 * collide, and every edit goes through {@link TerritoryService} exactly as the dashboard will.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class TerritoryGameTests {

    private static final String AUR = "borderlink_example:aurelia";
    private static final String BOR = "borderlink_example:borealis";
    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final int T = 900;
    static final TerritoryService.Actor ADMIN = new TerritoryService.Actor(new UUID(1, 2), "test-admin", true);

    // ------------------------------------------------------------------ helpers

    /**
     * The local GameTest world persists between runs (CI's is fresh), so regions and equipment left at these coordinates by an
     * earlier run would collide with this one. Every test starts by forgetting everything inside its own footprint.
     */
    static LaneRig rig(GameTestHelper h, Direction dir, int width, String checkpoint) {
        var data = io.github.alexpitcher.borderlink.persist.BorderLinkData.get(h.getLevel().getServer());
        BlockPos lo = h.absolutePos(new BlockPos(0, 0, 0));
        BlockPos hi = h.absolutePos(new BlockPos(10, 10, 10));
        int x1 = Math.min(lo.getX(), hi.getX()), x2 = Math.max(lo.getX(), hi.getX()), z1 = Math.min(lo.getZ(), hi.getZ()), z2 = Math.max(lo.getZ(), hi.getZ());
        List<Edit> removals = new ArrayList<>();
        for (var r : data.territory().map().regions()) {
            if (r.dimension().equals(dim(h)) && r.rect().overlaps(new Rect(x1, z1, x2, z2))) removals.add(new Edit.Remove(r.id()));
        }
        if (!removals.isEmpty()) {
            var res = TerritoryService.applyEdits(data, ADMIN, data.territory().map().revision(), removals, 1L);
            if (!res.ok()) h.fail("could not clear leftovers: " + res.failure() + " " + res.rejection());
        }
        for (var e : List.copyOf(data.territory().equipment().all())) {
            if (e.dimension().equals(dim(h)) && e.x() >= x1 && e.x() <= x2 && e.z() >= z1 && e.z() <= z2) {
                data.territory().equipment().unregister(e.id());
                var defs = AutoCheckpoints.remove(data.definitions(), e.id());
                if (defs != data.definitions()) data.setDefinitions(defs);
            }
        }
        return new LaneRig(h, dir, width, checkpoint);
    }

    /** Zone covering lane columns a1..a2 (along travel) and l -3..3, in absolute coordinates. */
    static Rect zone(GameTestHelper h, LaneRig lane, int a1, int a2) {
        BlockPos p = h.absolutePos(lane.rel(a1, -3));
        BlockPos q = h.absolutePos(lane.rel(a2, 3));
        return Rect.ofCorners(p.getX(), p.getZ(), q.getX(), q.getZ());
    }

    static String dim(GameTestHelper h) { return EquipmentSync.dimensionOf(h.getLevel()); }

    private static void edit(GameTestHelper h, LaneRig lane, Edit... edits) {
        var r = TerritoryService.applyEdits(lane.data, ADMIN, lane.data.territory().map().revision(), List.of(edits), 1L);
        if (!r.ok()) h.fail("territory edit rejected: " + r.failure() + " " + r.rejection() + " " + r.detail() + " edits=" + List.of(edits) + " regions=" + lane.data.territory().map().regions());
    }

    /** Behind the gate = the country the traveller comes from; ahead = the one they enter. */
    private static void borderBetween(GameTestHelper h, LaneRig lane, String behind, String ahead) {
        edit(h, lane, new Edit.Add(behind, dim(h), zone(h, lane, -5, -1)), new Edit.Add(ahead, dim(h), zone(h, lane, 0, 5)));
    }

    private static List<String> regionIdsAround(GameTestHelper h, LaneRig lane) {
        List<String> ids = new ArrayList<>();
        BlockPos c = h.absolutePos(lane.rel(0, 0));
        for (var r : lane.data.territory().map().regions()) if (r.rect().contains(c.getX(), c.getZ()) || r.rect().contains(h.absolutePos(lane.rel(-4, 0)).getX(), h.absolutePos(lane.rel(-4, 0)).getZ())) ids.add(r.id());
        return ids;
    }

    private static CrossingRecord onlyCrossing(GameTestHelper h, LaneRig lane, ServerPlayer p) {
        var all = lane.data.crossings().forHolder(p.getUUID(), 1000);
        if (all.size() != 1) h.fail("expected exactly one crossing, found " + all.size());
        return all.get(0);
    }

    private static void walkThrough(GameTestHelper h, LaneRig lane, ServerPlayer p, net.minecraft.gametest.framework.GameTestSequence seq, Runnable beforeFinish) {
        seq.thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry should open; " + lane.dbg(p)); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit should open; " + lane.dbg(p)); })
                .thenExecute(() -> { if (beforeFinish != null) beforeFinish.run(); lane.moveTo(p, 3, 0); })
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail("crossing should be recorded; " + lane.dbg(p)); });
    }

    private static void waitBound(GameTestHelper h, LaneRig lane) {
        if (lane.reader().checkpointId().isEmpty()) h.fail("gate not bound yet");
    }

    // ------------------------------------------------------------------ a gate on a border works with no configuration

    private static void autoCrossing(GameTestHelper h, Direction dir, String behind, String ahead, String passport) {
        LaneRig lane = rig(h, dir, 1, null);
        ServerPlayer p = lane.player();
        lane.give(p, passport);
        lane.moveTo(p, -4, -1);
        var seq = h.startSequence()
                .thenExecute(() -> {
                    if (!lane.reader().checkpointId().isEmpty()) h.fail("a gate nobody set up must start unbound");
                    borderBetween(h, lane, behind, ahead);
                })
                .thenWaitUntil(() -> waitBound(h, lane))
                .thenExecute(() -> {
                    var r = lane.reader();
                    if (!r.autoBound()) h.fail("binding must be marked automatic");
                    if (!AutoCheckpoints.isAuto(r.checkpointId())) h.fail("unexpected checkpoint " + r.checkpointId());
                    var cp = lane.data.definitions().checkpoint(r.checkpointId()).orElseThrow();
                    if (!cp.fromCountryId().equals(behind) || !cp.toCountryId().equals(ahead)) h.fail("wrong jurisdiction " + cp.fromCountryId() + " -> " + cp.toCountryId());
                    if (r.equipmentId() == null || lane.data.territory().equipment().get(r.equipmentId()).isEmpty()) h.fail("gate must have a registered identity");
                });
        walkThrough(h, lane, p, seq, null);
        seq.thenExecute(() -> {
            CrossingRecord c = onlyCrossing(h, lane, p);
            if (!c.fromCountryId().equals(behind) || !c.toCountryId().equals(ahead)) h.fail("crossing recorded as " + c.fromCountryId() + " -> " + c.toCountryId());
            if (!c.checkpointId().equals(lane.reader().checkpointId())) h.fail("crossing recorded at " + c.checkpointId());
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T) public static void autoBindsEastAndCrosses(GameTestHelper h) { autoCrossing(h, Direction.EAST, AUR, BOR, "borealis"); }
    @GameTest(template = "empty", timeoutTicks = T) public static void autoBindsNorthOppositeWayAndCrosses(GameTestHelper h) { autoCrossing(h, Direction.NORTH, BOR, AUR, "borealis"); }
    @GameTest(template = "empty", timeoutTicks = T) public static void autoBindsWest(GameTestHelper h) { autoCrossing(h, Direction.WEST, AUR, BOR, "borealis"); }

    // ------------------------------------------------------------------ safe by default

    @GameTest(template = "empty", timeoutTicks = T)
    public static void gateInsideOneCountryStaysDisabled(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, -1);
        edit(h, lane, new Edit.Add(AUR, dim(h), zone(h, lane, -5, 5)));
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.data.territory().equipment().at(dim(h), h.absolutePos(lane.readerRel).getX(), h.absolutePos(lane.readerRel).getY(), h.absolutePos(lane.readerRel).getZ()).isEmpty()) h.fail("gate not registered"); })
                .thenIdle(20)
                .thenExecute(() -> { lane.tap(p); })
                .thenIdle(30)
                .thenExecute(() -> {
                    if (!lane.reader().checkpointId().isEmpty()) h.fail("a gate inside one country is not a border: " + lane.reader().checkpointId());
                    if (lane.entry() != DoorPhase.CLOSED) h.fail("unbound gate must keep its doors shut");
                    if (lane.crossingsOf(p) != 0) h.fail("no crossing may be recorded");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void gateOutsideAnyCountryStaysDisabled(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("gate not registered"); })
                .thenIdle(20)
                .thenExecute(() -> { if (!lane.reader().checkpointId().isEmpty()) h.fail("no territory, so no binding"); })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ the one case that asks

    @GameTest(template = "empty", timeoutTicks = T)
    public static void oneSidedGateNeedsDirectionThenResolves(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, -1);
        edit(h, lane, new Edit.Add(BOR, dim(h), zone(h, lane, 0, 5)));   // nothing behind the gate
        var seq = h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("not registered"); })
                .thenIdle(20)
                .thenExecute(() -> {
                    if (!lane.reader().checkpointId().isEmpty()) h.fail("must not guess the other side");
                    var r = TerritoryService.configureGate(lane.data, ADMIN, lane.reader().equipmentId(), io.github.alexpitcher.borderlink.core.territory.Direction.ARRIVAL, AUR, "",
                            io.github.alexpitcher.borderlink.core.territory.LaneMode.ALL, 2L);
                    if (!r.ok()) h.fail("configure rejected " + r.failure() + " " + r.detail());
                })
                .thenWaitUntil(() -> waitBound(h, lane));
        walkThrough(h, lane, p, seq, null);
        seq.thenExecute(() -> {
            CrossingRecord c = onlyCrossing(h, lane, p);
            if (!c.fromCountryId().equals(AUR) || !c.toCountryId().equals(BOR)) h.fail("crossing " + c.fromCountryId() + " -> " + c.toCountryId());
        }).thenSucceed();
    }

    // ------------------------------------------------------------------ a gate wholly inside one country: jurisdiction is inherited

    /**
     * The station stands entirely inside {@code home}; the admin only chooses the direction, the other country and (optionally)
     * who runs the checkpoint. No boundary runs through the building.
     */
    private static void insideOneCountry(GameTestHelper h, String home, io.github.alexpitcher.borderlink.core.territory.Direction dir, String foreign, String authority,
                                         String passport, boolean expectCrossing, io.github.alexpitcher.borderlink.core.model.Clearance expectClearance, String expectAuthority) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        lane.give(p, passport);
        lane.moveTo(p, -4, -1);
        edit(h, lane, new Edit.Add(home, dim(h), zone(h, lane, -5, 5)));     // the whole lane, both doors and the approaches
        var seq = h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("not registered"); })
                .thenIdle(10)
                .thenExecute(() -> {
                    if (!lane.reader().checkpointId().isEmpty()) h.fail("a gate nobody set up must stay closed");
                    var r = TerritoryService.configureGate(lane.data, ADMIN, lane.reader().equipmentId(), dir, foreign, authority,
                            io.github.alexpitcher.borderlink.core.territory.LaneMode.ALL, 2L);
                    if (!r.ok()) h.fail("configure rejected " + r.failure() + " " + r.detail());
                })
                .thenWaitUntil(() -> waitBound(h, lane))
                .thenExecute(() -> {
                    var cp = lane.data.definitions().checkpoint(lane.reader().checkpointId()).orElseThrow();
                    if (cp.clearance() != expectClearance) h.fail("clearance " + cp.clearance() + ", expected " + expectClearance);
                    if (!cp.authorityCountryId().equals(expectAuthority)) h.fail("authority " + cp.authorityCountryId() + ", expected " + expectAuthority);
                    boolean arrival = dir == io.github.alexpitcher.borderlink.core.territory.Direction.ARRIVAL;
                    if (!cp.fromCountryId().equals(arrival ? foreign : home) || !cp.toCountryId().equals(arrival ? home : foreign)) {
                        h.fail("journey " + cp.fromCountryId() + " -> " + cp.toCountryId());
                    }
                });
        if (expectCrossing) {
            walkThrough(h, lane, p, seq, null);
            seq.thenExecute(() -> {
                CrossingRecord c = onlyCrossing(h, lane, p);
                boolean arrival = dir == io.github.alexpitcher.borderlink.core.territory.Direction.ARRIVAL;
                if (!c.fromCountryId().equals(arrival ? foreign : home) || !c.toCountryId().equals(arrival ? home : foreign)) h.fail("crossing recorded as " + c.fromCountryId() + " -> " + c.toCountryId());
            }).thenSucceed();
        } else {
            seq.thenExecute(() -> lane.tap(p)).thenIdle(40).thenExecute(() -> {
                if (lane.crossingsOf(p) != 0) h.fail("the authority must have refused this passport");
                if (lane.entry() == DoorPhase.OPEN && lane.exit() == DoorPhase.OPEN) h.fail("a refused traveller must not be let through");
            }).thenSucceed();
        }
    }

    private static final io.github.alexpitcher.borderlink.core.territory.Direction ARRIVAL = io.github.alexpitcher.borderlink.core.territory.Direction.ARRIVAL;
    private static final io.github.alexpitcher.borderlink.core.territory.Direction DEPARTURE = io.github.alexpitcher.borderlink.core.territory.Direction.DEPARTURE;
    private static final io.github.alexpitcher.borderlink.core.model.Clearance ENTRY = io.github.alexpitcher.borderlink.core.model.Clearance.ENTRY;
    private static final io.github.alexpitcher.borderlink.core.model.Clearance DEPART = io.github.alexpitcher.borderlink.core.model.Clearance.DEPARTURE;

    /** An arrival checkpoint inside Aurelia: Aurelia's entry control, travellers from Borealis (visa-free under Aurelia's policy). */
    @GameTest(template = "empty", timeoutTicks = T)
    public static void arrivalGateInsideOneCountryAppliesThatCountrysEntryPolicy(GameTestHelper h) { insideOneCountry(h, AUR, ARRIVAL, BOR, "", "borealis", true, ENTRY, AUR); }

    /**
     * A departure checkpoint inside Aurelia: Aurelia clears its own national to leave. Borealis would refuse an Aurelian at
     * its own entry control (nationals only): that is Borealis's decision, taken at Borealis's gate, not here.
     */
    @GameTest(template = "empty", timeoutTicks = T)
    public static void departureGateInsideOneCountryClearsThemToLeaveWithoutApplyingTheDestinationsPolicy(GameTestHelper h) { insideOneCountry(h, AUR, DEPARTURE, BOR, "", "aurelia", true, DEPART, AUR); }

    /** Borealis officers posted in an Aurelian station: Borealis's nationals-only entry control applies on Aurelian soil. */
    @GameTest(template = "empty", timeoutTicks = T)
    public static void foreignControlledGateAppliesTheForeignAuthoritysPolicyOnLocalSoil(GameTestHelper h) { insideOneCountry(h, AUR, DEPARTURE, BOR, BOR, "aurelia", false, ENTRY, BOR); }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void foreignControlledGateLetsItsOwnNationalsThrough(GameTestHelper h) { insideOneCountry(h, AUR, DEPARTURE, BOR, BOR, "borealis", true, ENTRY, BOR); }

    // ------------------------------------------------------------------ edits move the border; nobody is hurt

    @GameTest(template = "empty", timeoutTicks = T)
    public static void editingTerritoryRebindsAnIdleGateWithoutCrossings(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        borderBetween(h, lane, AUR, BOR);
        String[] first = new String[1];
        h.startSequence()
                .thenWaitUntil(() -> waitBound(h, lane))
                .thenExecute(() -> {
                    first[0] = lane.reader().checkpointId();
                    for (String id : regionIdsAround(h, lane)) edit(h, lane, new Edit.Remove(id));
                })
                .thenWaitUntil(() -> { if (!lane.reader().checkpointId().isEmpty()) h.fail("gate should unbind when the border is gone"); })
                .thenExecute(() -> {
                    if (lane.data.definitions().checkpoint(first[0]).isPresent()) h.fail("generated checkpoint must be removed with the border");
                    borderBetween(h, lane, BOR, AUR);   // swapped
                })
                .thenWaitUntil(() -> waitBound(h, lane))
                .thenExecute(() -> {
                    var cp = lane.data.definitions().checkpoint(lane.reader().checkpointId()).orElseThrow();
                    if (!cp.fromCountryId().equals(BOR) || !cp.toCountryId().equals(AUR)) h.fail("did not follow the edit: " + cp.fromCountryId() + " -> " + cp.toCountryId());
                    if (lane.crossingsOf(p) != 0 || !lane.data.crossings().forHolder(p.getUUID(), 10).isEmpty()) h.fail("re-binding must not create crossings");
                    if (lane.entry() != DoorPhase.CLOSED || lane.exit() != DoorPhase.CLOSED) h.fail("doors must be untouched by a re-bind");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T + 300)
    public static void occupiedGateKeepsItsBindingUntilIdle(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, -1);
        borderBetween(h, lane, AUR, BOR);
        String[] bound = new String[1];
        var seq = h.startSequence()
                .thenWaitUntil(() -> waitBound(h, lane))
                .thenExecute(() -> bound[0] = lane.reader().checkpointId());
        walkThrough(h, lane, p, seq, () -> {
            // The passenger is inside the chamber right now: remove the border underneath them.
            if (lane.reader().phase() == GatePhase.IDLE) h.fail("test precondition: gate should be busy");
            for (String id : regionIdsAround(h, lane)) edit(h, lane, new Edit.Remove(id));
        });
        seq.thenExecute(() -> {
            CrossingRecord c = onlyCrossing(h, lane, p);
            if (!c.checkpointId().equals(bound[0]) || !c.fromCountryId().equals(AUR) || !c.toCountryId().equals(BOR)) h.fail("crossing must complete under the binding it was accepted under: " + c);
        }).thenWaitUntil(() -> { if (!lane.reader().checkpointId().isEmpty()) h.fail("after the lane is idle the gate should follow the edit; " + lane.dbg(p)); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void handBoundGateIsNeverRebound(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, BOR_TO_AUR);
        borderBetween(h, lane, AUR, BOR);   // the map says the opposite
        h.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    if (!lane.reader().checkpointId().equals(BOR_TO_AUR) || lane.reader().autoBound()) h.fail("manual binding must win, got " + lane.reader().checkpointId());
                    if (lane.data.definitions().checkpoints().keySet().stream().anyMatch(AutoCheckpoints::isAuto) && lane.reader().equipmentId() != null
                            && lane.data.definitions().checkpoint(AutoCheckpoints.idFor(lane.reader().equipmentId())).isPresent()) h.fail("no generated checkpoint for a hand-bound gate");
                    if (!lane.data.bms().handBoundCheckpoint(lane.reader().equipmentId()).equals(BOR_TO_AUR)) h.fail("the gate must report its hand binding to the BMS");
                    var admin = new io.github.alexpitcher.borderlink.admin.TerritoryService.Actor(java.util.UUID.randomUUID(), "Op", true);
                    var gates = (io.github.alexpitcher.borderlink.core.bms.BmsResponse.Gates) io.github.alexpitcher.borderlink.admin.BmsService.handle(lane.data, admin,
                            new io.github.alexpitcher.borderlink.core.bms.BmsRequest.Checkpoints(), new io.github.alexpitcher.borderlink.admin.BmsService.Env(System.currentTimeMillis(), h.getLevel().getGameTime(), e -> "IDLE"));
                    // The gate list holds at most Gates.MAX rows and the persistent test world accumulates gates across runs, so a full list proves
                    // nothing about this gate (this was the intermittent failure of this test). Paging lands with the facility work; until then
                    // a truncated list is not evidence either way.
                    if (!gates.truncated() && gates.gates().stream().noneMatch(g -> g.equipment().equals(lane.reader().equipmentId()))) h.fail("a hand-bound gate must be listed for monitoring: " + gates);
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ identity

    @GameTest(template = "empty", timeoutTicks = T)
    public static void copiedGateGetsItsOwnIdentity(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        BlockPos copyRel = new BlockPos(1, LaneRig.Y, 9);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("original not registered"); })
                .thenExecute(() -> {
                    h.setBlock(copyRel, Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, Direction.EAST));
                    var copy = (BlockEntityGateReader) h.getBlockEntity(copyRel);
                    copy.load(lane.reader().saveWithoutMetadata());       // what a structure/clone copy carries
                    if (!lane.reader().equipmentId().equals(copy.equipmentId())) h.fail("test precondition: the copy carries the original identity");
                })
                .thenWaitUntil(() -> {
                    var copy = (BlockEntityGateReader) h.getBlockEntity(copyRel);
                    if (copy.equipmentId().equals(lane.reader().equipmentId())) h.fail("copy still shares the original's identity");
                })
                .thenExecute(() -> {
                    var eq = lane.data.territory().equipment();
                    var orig = eq.get(lane.reader().equipmentId()).orElseThrow(() -> new AssertionError("original lost its entry"));
                    BlockPos a = h.absolutePos(lane.readerRel);
                    if (orig.x() != a.getX() || orig.z() != a.getZ()) h.fail("the original's registration must stay where it is");
                    var copyEq = eq.get(((BlockEntityGateReader) h.getBlockEntity(copyRel)).equipmentId()).orElseThrow(() -> new AssertionError("copy not registered"));
                    BlockPos b = h.absolutePos(copyRel);
                    if (copyEq.x() != b.getX() || copyEq.z() != b.getZ()) h.fail("copy registered at the wrong place");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void breakingAGateForgetsItAndItsGeneratedCheckpoint(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        borderBetween(h, lane, AUR, BOR);
        UUID[] id = new UUID[1];
        h.startSequence()
                .thenWaitUntil(() -> waitBound(h, lane))
                .thenExecute(() -> {
                    id[0] = lane.reader().equipmentId();
                    h.setBlock(lane.readerRel, net.minecraft.world.level.block.Blocks.AIR);
                })
                .thenExecute(() -> {
                    if (lane.data.territory().equipment().get(id[0]).isPresent()) h.fail("removed gate must be unregistered");
                    if (lane.data.definitions().checkpoint(AutoCheckpoints.idFor(id[0])).isPresent()) h.fail("its generated checkpoint must go too");
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ geometry, country and copy changes

    private static String regionOf(GameTestHelper h, LaneRig lane, String country) {
        int along = country.equals(AUR) ? -4 : 3;
        BlockPos at = h.absolutePos(lane.rel(along, 0));
        return lane.data.territory().map().regions().stream().filter(r -> r.countryId().equals(country) && r.dimension().equals(dim(h))
                && r.rect().contains(at.getX(), at.getZ()))
                .map(r -> r.id()).findFirst().orElseThrow(() -> new AssertionError("no region for " + country));
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void reshapingARegionMovesTheBorderUnderAnIdleGate(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        borderBetween(h, lane, AUR, BOR);
        String[] first = new String[1];
        h.startSequence()
                .thenWaitUntil(() -> waitBound(h, lane))
                .thenExecute(() -> {
                    first[0] = lane.reader().checkpointId();
                    // Aurelia grows over the whole lane: the gate now stands inside one country only.
                    edit(h, lane, new Edit.Remove(regionOf(h, lane, BOR)), new Edit.Reshape(regionOf(h, lane, AUR), zone(h, lane, -5, 5)));
                })
                .thenWaitUntil(() -> { if (!lane.reader().checkpointId().isEmpty()) h.fail("a gate inside one country must not keep its border checkpoint: " + lane.reader().checkpointId()); })
                .thenExecute(() -> {
                    if (lane.data.definitions().checkpoint(first[0]).isPresent()) h.fail("the stale generated checkpoint must be removed");
                    if (lane.reader().phase() != GatePhase.IDLE) h.fail("a re-bind must leave the gate idle");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void deletingACountryDetachesAnIdleGateAndRemovesItsGeneratedCheckpoint(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        borderBetween(h, lane, AUR, BOR);
        String[] first = new String[1];
        h.startSequence()
                .thenWaitUntil(() -> waitBound(h, lane))
                .thenExecute(() -> {
                    first[0] = lane.reader().checkpointId();
                    if (TerritoryService.removalBlock(lane.data, BOR).isPresent()) return;   // a persistent local world may hold passports: then deletion is correctly refused
                    var r = TerritoryService.removeCountry(lane.data, ADMIN, BOR, 7L);
                    if (!r.ok()) h.fail("removal rejected: " + r.failure() + " " + r.detail());
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    if (TerritoryService.removalBlock(lane.data, BOR).isPresent()) return;
                    if (lane.data.definitions().country(BOR).isPresent()) h.fail("country should be gone");
                    if (!lane.reader().checkpointId().isEmpty()) h.fail("the gate must let go of a deleted country's checkpoint: " + lane.reader().checkpointId());
                    if (lane.data.definitions().checkpoint(first[0]).isPresent()) h.fail("generated checkpoint of the deleted country must be removed");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T + 300)
    public static void copyingAnOccupiedGateNeverDuplicatesItsTransactionOrCrossing(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, -1);
        borderBetween(h, lane, AUR, BOR);
        BlockPos copyRel = new BlockPos(1, LaneRig.Y, 9);
        var seq = h.startSequence().thenWaitUntil(() -> waitBound(h, lane));
        walkThrough(h, lane, p, seq, () -> {
            if (lane.reader().phase() == GatePhase.IDLE) h.fail("test precondition: gate should be busy");
            h.setBlock(copyRel, Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.FACING, Direction.EAST));
            ((BlockEntityGateReader) h.getBlockEntity(copyRel)).load(lane.reader().saveWithoutMetadata());   // a clone taken mid-passage
        });
        seq.thenIdle(10).thenExecute(() -> {
            onlyCrossing(h, lane, p);   // exactly one crossing in total: the copy must not replay the transaction
            var copy = (BlockEntityGateReader) h.getBlockEntity(copyRel);
            if (copy.equipmentId().equals(lane.reader().equipmentId())) h.fail("the copy must have its own identity");
            if (copy.phase() != GatePhase.IDLE && copy.phase() != GatePhase.OUT_OF_SERVICE) h.fail("the copy must come up safe, not mid-transaction: " + copy.phase());
        }).thenSucceed();
    }

    // ------------------------------------------------------------------ kiosks

    @GameTest(template = "empty", timeoutTicks = T)
    public static void kioskTakesTheCountryItStandsIn(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        BlockPos kioskRel = new BlockPos(2, LaneRig.Y, 2);
        BlockPos handRel = new BlockPos(2, LaneRig.Y, 8);
        edit(h, lane, new Edit.Add(AUR, dim(h), zone(h, lane, -5, 5)));
        h.setBlock(kioskRel, Blocks.PASSPORT_KIOSK.get());
        h.setBlock(handRel, Blocks.PASSPORT_KIOSK.get());
        h.startSequence()
                .thenExecute(() -> {
                    var k = (BlockEntityPassportKiosk) h.getBlockEntity(kioskRel);
                    if (!k.effectiveCountryId(h.getLevel()).equals(AUR)) h.fail("kiosk should inherit " + AUR + ", got '" + k.effectiveCountryId(h.getLevel()) + "'");
                    var hand = (BlockEntityPassportKiosk) h.getBlockEntity(handRel);
                    hand.bind(BOR);
                    if (!hand.effectiveCountryId(h.getLevel()).equals(BOR)) h.fail("a hand binding must win over the zone");
                    if (k.equipmentId() == null) h.fail("kiosk must have an identity");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void kioskOutsideAnyCountryIsDisabled(GameTestHelper h) {
        LaneRig lane = rig(h, Direction.EAST, 1, null);
        BlockPos kioskRel = new BlockPos(2, LaneRig.Y, 2);
        h.setBlock(kioskRel, Blocks.PASSPORT_KIOSK.get());
        h.startSequence()
                .thenExecute(() -> {
                    var k = (BlockEntityPassportKiosk) h.getBlockEntity(kioskRel);
                    if (!k.effectiveCountryId(h.getLevel()).isEmpty()) h.fail("an unassigned kiosk must not issue for any country");
                })
                .thenSucceed();
    }
}
