package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.admin.LaneInspector;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Spec;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Country-scoped authority on direct interactions with real blocks: a country administrator may set up equipment only where their own
 * country governs the ground, an ordinary player nowhere, and neither needs operator rights. The pure rules are unit-tested; this
 * runs them against real players and blocks.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class ScopeGameTests {

    private static final int T = 200;
    private static final int Y = LaneRig.Y;
    private static final String HOME = "borderlink_example:borealis", OTHER = "borderlink_example:aurelia";

    /** The volume (and a margin) belongs to {@code country}; anything older there is cleared first (the local test world persists). */
    private static void govern(GameTestHelper h, TerminalRig t, String country) {
        BlockPos lo = h.absolutePos(new BlockPos(-2, 0, -2)), hi = h.absolutePos(new BlockPos(12, 10, 12));
        Rect rect = Rect.ofCorners(lo.getX(), lo.getZ(), hi.getX(), hi.getZ());
        String dim = EquipmentSync.dimensionOf(h.getLevel());
        List<Edit> edits = new ArrayList<>();
        for (var r : t.data.territory().map().regions()) if (r.dimension().equals(dim) && r.rect().overlaps(rect)) edits.add(new Edit.Remove(r.id()));
        edits.add(new Edit.Add(country, dim, rect));
        var res = TerritoryService.applyEdits(t.data, TerritoryGameTests.ADMIN, t.data.territory().map().revision(), edits, 1L);
        if (!res.ok()) h.fail("could not set the territory: " + res.failure() + " " + res.rejection() + " " + res.detail());
    }

    private static ServerPlayer adminOf(TerminalRig t, GameTestHelper h, String country) {
        ServerPlayer p = LaneRig.mockPlayer(h);
        if (country != null) t.data.territory().admins().add(country, p.getUUID(), p.getGameProfile().getName());
        return p;
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aCountryAdminActsOnlyWhereTheirCountryGovernsTheGround(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        govern(h, t, HOME);
        BlockPos spot = h.absolutePos(new BlockPos(5, Y, 5));
        ServerPlayer own = adminOf(t, h, HOME), foreign = adminOf(t, h, OTHER), nobody = adminOf(t, h, null);
        if (!Authorization.mayAdministerAt(own, h.getLevel(), spot)) h.fail("a country administrator may not act in their own country");
        if (Authorization.mayAdministerAt(foreign, h.getLevel(), spot)) h.fail("a country administrator can act in another country");
        if (Authorization.mayAdministerAt(nobody, h.getLevel(), spot)) h.fail("an ordinary player can act as an administrator");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void onlyTheRightAdminCanFlipAReaderWithoutOperatorRights(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        govern(h, t, HOME);
        BlockPos rel = new BlockPos(5, Y, 5);
        h.setBlock(rel, io.github.alexpitcher.borderlink.Blocks.GATE_READER.get().defaultBlockState().setValue(BlockGateReader.DOORS_LEFT, true));
        boolean start = h.getBlockState(rel).getValue(BlockGateReader.DOORS_LEFT);
        for (ServerPlayer p : List.of(adminOf(t, h, OTHER), adminOf(t, h, null))) {
            p.setShiftKeyDown(true);
            h.getBlockState(rel).use(h.getLevel(), p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(h.absolutePos(rel)), Direction.UP, h.absolutePos(rel), false));
            if (h.getBlockState(rel).getValue(BlockGateReader.DOORS_LEFT) != start) h.fail("a player without rights over this country flipped the reader");
        }
        ServerPlayer own = adminOf(t, h, HOME);
        own.setShiftKeyDown(true);
        h.getBlockState(rel).use(h.getLevel(), own, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(h.absolutePos(rel)), Direction.UP, h.absolutePos(rel), false));
        if (h.getBlockState(rel).getValue(BlockGateReader.DOORS_LEFT) == start) h.fail("the country's own administrator could not flip the reader (needs no operator rights)");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void theBuilderAndInspectorFollowTheSameCountryRules(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        govern(h, t, HOME);
        var b = CheckpointPrefab.place(h.getLevel(), h.absolutePos(new BlockPos(5, Y, 3)), Direction.SOUTH, Spec.DEFAULT, null);
        if (!b.placed()) h.fail("prefab refused: " + b.survey().issues());
        var foot = new java.util.HashSet<BlockPos>();
        b.survey().cells().forEach(c -> foot.add(c.pos()));
        var own = Authorization.actor(adminOf(t, h, HOME));
        var foreign = Authorization.actor(adminOf(t, h, OTHER));
        if (io.github.alexpitcher.borderlink.admin.PrefabService.authorize(t.data, own, EquipmentSync.dimensionOf(h.getLevel()), foot).isPresent()) h.fail("the country's own administrator was refused");
        if (io.github.alexpitcher.borderlink.admin.PrefabService.authorize(t.data, foreign, EquipmentSync.dimensionOf(h.getLevel()), foot).isEmpty()) h.fail("another country's administrator was allowed to build here");
        if (!LaneInspector.mayInspect(adminOf(t, h, HOME), b.reader())) h.fail("the country's own administrator may not inspect its lane");
        if (LaneInspector.mayInspect(adminOf(t, h, OTHER), b.reader())) h.fail("another country's administrator may inspect this lane");
        h.succeed();
    }
}
