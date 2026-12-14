package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.admin.DashboardSessions;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * The dashboard's server side against a real server: the rules the network handler enforces on every request. The mock
 * player has no client, so what is verified here is the effect on the world's data, not the packets (those are covered by the
 * codec tests, and the screen by the real-client screenshots).
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class DashboardGameTests {

    private static final String AUR = "borderlink_example:aurelia";
    private static final String BOR = "borderlink_example:borealis";
    private static final int T = 600;

    private static final BlockPos TABLE = new BlockPos(1, LaneRig.Y, 9);

    private static void makeAdmin(GameTestHelper h, ServerPlayer p) {
        // The GameTest server has operator level 0 by default, so add the entry with an explicit level.
        h.getLevel().getServer().getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(p.getGameProfile(), 4, false));
        var srv = h.getLevel().getServer();
        if (!Authorization.isAdmin(p)) h.fail("test precondition: operator should be an administrator; isOp=" + srv.getPlayerList().isOp(p.getGameProfile())
                + " profilePerm=" + srv.getProfilePermissions(p.getGameProfile()) + " level=" + io.github.alexpitcher.borderlink.config.BorderLinkConfig.adminPermissionLevel()
                + " playerPerm2=" + p.hasPermissions(2) + " opLevelCfg=" + srv.getOperatorUserPermissionLevel() + " dedicated=" + srv.isDedicatedServer());
    }

    private static void unmakeAdmin(GameTestHelper h, ServerPlayer p) {
        h.getLevel().getServer().getPlayerList().getOps().remove(p.getGameProfile());
    }

    private static Request.ApplyEdits claim(LaneRig lane, GameTestHelper h, String country, int a1, int a2) {
        return new Request.ApplyEdits(lane.data.territory().map().revision(), List.of(new Edit.Add(country, TerritoryGameTests.dim(h), TerritoryGameTests.zone(h, lane, a1, a2))));
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aPlayerWhoIsNotAnAdminCannotOpenOrChangeAnything(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        h.setBlock(TABLE, Blocks.COUNTRY_ADMIN.get());
        h.startSequence().thenExecute(() -> {
            if (Authorization.isAdmin(p)) h.fail("a mock survival player must not be an administrator");
            DashboardSessions.open(p, h.absolutePos(TABLE));
            if (DashboardSessions.isOpen(p.getUUID())) h.fail("a non-admin must not get a session");
            long rev = lane.data.territory().map().revision();
            DashboardSessions.handle(p, claim(lane, h, AUR, -5, -1));
            if (lane.data.territory().map().revision() != rev) h.fail("a request without a session must change nothing");
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void anAdminCanEditThroughTheSessionAndEveryEditIsAudited(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        h.setBlock(TABLE, Blocks.COUNTRY_ADMIN.get());
        h.startSequence().thenExecute(() -> {
            makeAdmin(h, p);
            DashboardSessions.open(p, h.absolutePos(TABLE));
            if (!DashboardSessions.isOpen(p.getUUID())) h.fail("an admin should get a session");
            DashboardSessions.handle(p, claim(lane, h, AUR, -5, -1));
            boolean there = lane.data.territory().map().regions().stream().anyMatch(r -> r.countryId().equals(AUR)
                    && r.rect().equals(TerritoryGameTests.zone(h, lane, -5, -1)));
            if (!there) h.fail("the admin's zone should exist");
            // Other tests write to the same shared log in parallel, so look for this admin's own (unique) name.
            var mine = lane.data.territory().audit().all().stream().filter(a -> a.actorName().equals(p.getGameProfile().getName()) && a.actor().equals(p.getUUID())).toList();
            if (mine.size() != 1 || !mine.get(0).summary().contains("claimed")) h.fail("the edit must be audited exactly once under the admin's name and id: " + mine);
            DashboardSessions.handle(p, new Request.Close());
            if (DashboardSessions.isOpen(p.getUUID())) h.fail("Close ends the session");
            unmakeAdmin(h, p);
        }).thenIdle(45).thenExecute(() -> {
            // A closed session still leaves a public map. Other GameTests may own nearby regions.
            var table = h.getLevel().getBlockEntity(h.absolutePos(TABLE));
            if (table == null) throw new AssertionError("missing table entity");
            var tag = table.getUpdateTag();
            if (!tag.getAllKeys().equals(java.util.Set.of("areas"))) h.fail("unexpected public fields: " + tag);
            int[] areas = tag.getIntArray("areas");
            var r = TerritoryGameTests.zone(h, lane, -5, -1);
            boolean found = false;
            for (int i = 0; i + 4 < areas.length; i += 5) {
                if (areas[i] == r.minX() && areas[i + 1] == r.minZ() && areas[i + 2] == r.maxX()
                        && areas[i + 3] == r.maxZ() && areas[i + 4] == lane.data.definitions().countries().get(AUR).colour()) found = true;
            }
            if (!found) h.fail("the public tabletop did not reflect the saved zone");
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void losingAdminRightsEndsTheSessionAndChangesNothing(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        h.setBlock(TABLE, Blocks.COUNTRY_ADMIN.get());
        h.startSequence().thenExecute(() -> {
            makeAdmin(h, p);
            DashboardSessions.open(p, h.absolutePos(TABLE));
            unmakeAdmin(h, p);                       // demoted while the screen is open
            long rev = lane.data.territory().map().revision();
            DashboardSessions.handle(p, claim(lane, h, AUR, -5, -1));
            if (lane.data.territory().map().revision() != rev) h.fail("a demoted admin must not change anything");
            if (DashboardSessions.isOpen(p.getUUID())) h.fail("the session should have ended");
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void walkingAwayFromTheTableEndsTheSession(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        h.setBlock(TABLE, Blocks.COUNTRY_ADMIN.get());
        h.startSequence().thenExecute(() -> {
            makeAdmin(h, p);
            DashboardSessions.open(p, h.absolutePos(TABLE));
            p.moveTo(p.getX() + 200, p.getY(), p.getZ());
            long rev = lane.data.territory().map().revision();
            DashboardSessions.handle(p, claim(lane, h, AUR, -5, -1));
            if (lane.data.territory().map().revision() != rev) h.fail("a request from far away must be refused");
            if (DashboardSessions.isOpen(p.getUUID())) h.fail("the session should have ended");
            unmakeAdmin(h, p);
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void removingTheTableEndsTheSession(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        h.setBlock(TABLE, Blocks.COUNTRY_ADMIN.get());
        h.startSequence().thenExecute(() -> {
            makeAdmin(h, p);
            DashboardSessions.open(p, h.absolutePos(TABLE));
            h.setBlock(TABLE, net.minecraft.world.level.block.Blocks.AIR);
            long rev = lane.data.territory().map().revision();
            DashboardSessions.handle(p, claim(lane, h, AUR, -5, -1));
            if (lane.data.territory().map().revision() != rev) h.fail("with the table gone, nothing may change");
            if (DashboardSessions.isOpen(p.getUUID())) h.fail("the session should have ended");
            unmakeAdmin(h, p);
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aFloodOfRequestsIsRateLimited(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        h.setBlock(TABLE, Blocks.COUNTRY_ADMIN.get());
        h.startSequence().thenExecute(() -> {
            makeAdmin(h, p);
            DashboardSessions.open(p, h.absolutePos(TABLE));
            int regionsBefore = lane.data.territory().map().regions().size();
            for (int i = 0; i < 60; i++) {   // 60 distinct valid zones inside this test's footprint, in one tick
                var rect = io.github.alexpitcher.borderlink.core.territory.Rect.ofCorners(h.absolutePos(new BlockPos(0, 0, 0)).getX() + (i % 10), h.absolutePos(new BlockPos(0, 0, 0)).getZ() + (i / 10) * 3,
                        h.absolutePos(new BlockPos(0, 0, 0)).getX() + (i % 10) + 1, h.absolutePos(new BlockPos(0, 0, 0)).getZ() + (i / 10) * 3 + 1);
                DashboardSessions.handle(p, new Request.ApplyEdits(lane.data.territory().map().revision(),
                        List.of(new Edit.Add(AUR, TerritoryGameTests.dim(h), rect))));
            }
            int added = lane.data.territory().map().regions().size() - regionsBefore;
            if (added <= 0 || added > 20) h.fail("at most 20 requests per second may succeed, " + added + " did");
            unmakeAdmin(h, p);
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void machinesWhoseBlockIsGoneAreForgottenWhenTheDashboardOpens(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        BlockPos ghost = h.absolutePos(new BlockPos(9, LaneRig.Y, 1));
        var eq = lane.data.territory().equipment().register(null, BuiltinEquipmentTypes.KIOSK, TerritoryGameTests.dim(h), ghost.getX(), ghost.getY(), ghost.getZ(), UUID::randomUUID);
        h.startSequence().thenExecute(() -> {
            if (lane.data.territory().equipment().get(eq.id()).isEmpty()) h.fail("test precondition");
            var snap = DashboardSessions.snapshotFor(p);
            if (snap.equipment().stream().anyMatch(e -> e.id().equals(eq.id()))) h.fail("a record with no block must not be listed");
            if (lane.data.territory().equipment().get(eq.id()).isPresent()) h.fail("and it must be forgotten");
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aRealMachineIsListedAndKept(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, null);
        ServerPlayer p = lane.player();
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("gate not registered yet"); })
                .thenExecute(() -> {
                    var snap = DashboardSessions.snapshotFor(p);
                    var id = lane.reader().equipmentId();
                    if (snap.equipment().stream().noneMatch(e -> e.id().equals(id))) h.fail("a standing gate must be listed");
                    if (BorderLinkServices.presets().all().isEmpty()) h.fail("the bundled presets should be loaded");
                    if (snap.presets().size() != BorderLinkServices.presets().all().size()) h.fail("the snapshot should offer every preset");
                })
                .thenSucceed();
    }
}
