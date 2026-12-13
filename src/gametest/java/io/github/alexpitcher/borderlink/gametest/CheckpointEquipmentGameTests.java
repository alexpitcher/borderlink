package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockCheckpointDisplay;
import io.github.alexpitcher.borderlink.block.BlockConnecting;
import io.github.alexpitcher.borderlink.block.BlockEntityCheckpointDisplay;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.gate.OverheadState;
import io.github.alexpitcher.borderlink.gametest.LaneRig.DoorKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Overhead indicators (state sync, linking, copying) and the connected/decorative equipment of issue #9. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class CheckpointEquipmentGameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final int T = 900;

    private static BlockPos displayPos(LaneRig lane) { return lane.rel(-1, 0).above(4); }

    private static BlockEntityCheckpointDisplay display(GameTestHelper h, BlockPos rel) {
        return (BlockEntityCheckpointDisplay) h.getBlockEntity(rel);
    }

    private static BlockPos place(GameTestHelper h, LaneRig lane, BlockPos at, Direction travel) {
        h.setBlock(at, Blocks.CHECKPOINT_DISPLAY.get().defaultBlockState().setValue(BlockCheckpointDisplay.FACING, travel));
        return at;
    }

    private static void refresh(GameTestHelper h, BlockPos rel) {
        var be = display(h, rel);
        be.refresh(h.getLevel(), h.absolutePos(rel), h.getBlockState(rel).getValue(BlockCheckpointDisplay.FACING));
    }

    private static void linkedFollowsController(GameTestHelper h, Direction f, DoorKind kind) {
        LaneRig lane = new LaneRig(h, f, 2, BOR_TO_AUR, kind);
        BlockPos at = place(h, lane, displayPos(lane), f);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().equipmentId() == null) h.fail("gate not registered yet"); })
                .thenExecute(() -> refresh(h, at))
                .thenExecute(() -> { int want = BlockEntityCheckpointDisplay.spanForLane(lane.reader().getBlockState().getValue(io.github.alexpitcher.borderlink.block.BlockGateReader.WIDTH)), got = h.getBlockState(at).getValue(BlockCheckpointDisplay.SPAN);
                    if (got != want) h.fail("a linked sign fits its lane: want " + want + " columns, got " + got); })
                .thenExecute(() -> { if (display(h, at).state() != OverheadState.AVAILABLE) h.fail("idle lane reads available, got " + display(h, at).state()); })
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { refresh(h, at); if (display(h, at).state() != OverheadState.IN_USE) h.fail("a lane processing someone reads in use, got " + display(h, at).state() + " " + lane.dbg(p)); })
                .thenExecute(() -> lane.data.bms().setOps(lane.reader().equipmentId(), BmsState.Ops.CLOSED, "tester", System.currentTimeMillis()))
                .thenWaitUntil(() -> { refresh(h, at); if (display(h, at).state() != OverheadState.CLOSED && display(h, at).state() != OverheadState.IN_USE) h.fail("remote closure shows closed once the lane resets, got " + display(h, at).state()); })
                .thenIdle(80)
                .thenExecute(() -> { refresh(h, at); if (display(h, at).state() != OverheadState.CLOSED) h.fail("a remotely closed lane reads closed, got " + display(h, at).state() + " " + lane.dbg(p)); })
                .thenExecute(() -> lane.data.bms().setOps(lane.reader().equipmentId(), BmsState.Ops.NORMAL, "tester", System.currentTimeMillis()))
                .thenWaitUntil(() -> { refresh(h, at); if (display(h, at).state() != OverheadState.AVAILABLE) h.fail("reopened lane reads available again, got " + display(h, at).state()); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T) public static void overheadNorth(GameTestHelper h) { linkedFollowsController(h, Direction.NORTH, DoorKind.STANDARD); }
    @GameTest(template = "empty", timeoutTicks = T) public static void overheadEast(GameTestHelper h) { linkedFollowsController(h, Direction.EAST, DoorKind.STANDARD); }
    @GameTest(template = "empty", timeoutTicks = T) public static void overheadSouthWide(GameTestHelper h) { linkedFollowsController(h, Direction.SOUTH, DoorKind.WIDE); }
    @GameTest(template = "empty", timeoutTicks = T) public static void overheadWestPremium(GameTestHelper h) { linkedFollowsController(h, Direction.WEST, DoorKind.PREMIUM); }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void overheadEmergency(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.SOUTH, 1, BOR_TO_AUR);
        BlockPos at = place(h, lane, displayPos(lane), Direction.SOUTH);
        BlockPos power = lane.readerRel.relative(lane.facing.getOpposite()).atY(LaneRig.Y);
        h.startSequence()
                .thenExecute(() -> h.setBlock(power, net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> { refresh(h, at); if (display(h, at).state() != OverheadState.EMERGENCY) h.fail("emergency reads emergency, got " + display(h, at).state()); })
                .thenExecute(() -> h.setBlock(power, net.minecraft.world.level.block.Blocks.AIR))
                .thenWaitUntil(() -> { refresh(h, at); if (display(h, at).state() != OverheadState.AVAILABLE) h.fail("after the emergency the lane reads available, got " + display(h, at).state()); })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void overheadWithoutLaneIsUnlinked(GameTestHelper h) {
        LaneRig.clearTestVolume(h);
        BlockPos at = new BlockPos(5, LaneRig.Y + 4, 5);
        h.setBlock(at, Blocks.CHECKPOINT_DISPLAY.get().defaultBlockState());
        refresh(h, at);
        if (display(h, at).state() != OverheadState.UNLINKED) h.fail("a display with no lane below is unlinked, got " + display(h, at).state());
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void overheadWrongWayAndBetweenLanesNeverBind(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.SOUTH, 2, BOR_TO_AUR);
        BlockPos wrong = place(h, lane, displayPos(lane), Direction.NORTH); // screen faces away from the approach
        refresh(h, wrong);
        if (display(h, wrong).state() != OverheadState.NO_ENTRY) h.fail("a display facing the exit side says no entry, got " + display(h, wrong).state());
        // one block beside the lane: not above it, so unlinked rather than adopting the neighbour
        BlockPos beside = lane.rel(-1, -1).above(4);
        place(h, lane, beside, Direction.SOUTH);
        refresh(h, beside);
        if (display(h, beside).state() != OverheadState.UNLINKED) h.fail("a display beside the lane must not bind to it, got " + display(h, beside).state());
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void overheadBreakingTheReaderUnlinksIt(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        BlockPos at = place(h, lane, displayPos(lane), Direction.EAST);
        refresh(h, at);
        if (display(h, at).state() != OverheadState.AVAILABLE) h.fail("linked and idle, got " + display(h, at).state());
        h.setBlock(lane.readerRel, net.minecraft.world.level.block.Blocks.AIR);
        refresh(h, at);
        if (display(h, at).state() != OverheadState.UNLINKED) h.fail("without its reader the display is unlinked, got " + display(h, at).state());
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void overheadSyncTagHoldsOnlyPublicState(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.NORTH, 1, BOR_TO_AUR);
        BlockPos at = place(h, lane, displayPos(lane), Direction.NORTH);
        refresh(h, at);
        var tag = display(h, at).getUpdateTag();
        for (String k : tag.getAllKeys()) if (!k.equals("state") && !k.equals("look") && !k.equals("cat") && !k.equals("cat_look") && !k.equals("lane") && !k.equals("x") && !k.equals("y") && !k.equals("z") && !k.equals("id")) h.fail("unexpected key synced to clients: " + k);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void overheadShowsConfiguredCategoryAndOnlyAUniqueLaneLabel(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, "borderlink_example:aurelia_citizens_only");
        BlockPos at = place(h, lane, displayPos(lane), Direction.EAST);
        h.startSequence()
                .thenWaitUntil(() -> { if (lane.reader().lane() == null) h.fail("lane valid first: " + lane.dbg()); })
                .thenExecute(() -> {
                    refresh(h, at);
                    var info = display(h, at).info();
                    if (info.category() != io.github.alexpitcher.borderlink.core.gate.OverheadInfo.Category.COUNTRY || info.eligible() == null) h.fail("a one-nationality lane shows its country: " + info);
                    if (!info.lane().isEmpty()) h.fail("no number without a configured label: " + info);
                    if (lane.reader().setLaneLabel("too long") || lane.reader().setLaneLabel("§")) h.fail("invalid labels are refused");
                    if (!lane.reader().setLaneLabel("b2")) h.fail("a short label is accepted");
                    refresh(h, at);
                    if (!display(h, at).info().lane().equals("B2")) h.fail("the label shows, normalised: " + display(h, at).info());
                    var tag = display(h, at).getUpdateTag();
                    if (!"B2".equals(tag.getString("lane")) || !"COUNTRY".equals(tag.getString("cat"))) h.fail("public DTO synced: " + tag);
                    // survives save and load of the reader
                    var saved = lane.reader().saveWithFullMetadata();
                    if (!"B2".equals(saved.getString("lane_label"))) h.fail("label persisted: " + saved);
                    // a copy of the reader (same checkpoint, same label) makes the number ambiguous: the sign withholds it
                    BlockPos copy = lane.rel(-1, 5);
                    h.setBlock(copy, Blocks.GATE_READER.get().defaultBlockState());
                    var other = (io.github.alexpitcher.borderlink.block.BlockEntityGateReader) h.getBlockEntity(copy);
                    other.bind("borderlink_example:aurelia_citizens_only");
                    other.setLaneLabel("B2");
                    refresh(h, at);
                    if (!display(h, at).info().lane().isEmpty()) h.fail("a duplicated label must not be shown: " + display(h, at).info());
                    other.setLaneLabel("B3");
                    refresh(h, at);
                    if (!display(h, at).info().lane().equals("B2")) h.fail("unique again once the copy is relabelled: " + display(h, at).info());
                    // an all-passports lane reads as such
                    lane.reader().bind(BOR_TO_AUR);
                    refresh(h, at);
                    if (display(h, at).info().category() != io.github.alexpitcher.borderlink.core.gate.OverheadInfo.Category.ALL) h.fail("an unrestricted lane is 'all passports': " + display(h, at).info());
                    // unlinking clears everything: a stale display never shows another lane's category
                    h.setBlock(lane.readerRel, net.minecraft.world.level.block.Blocks.AIR);
                    refresh(h, at);
                    var gone = display(h, at).info();
                    if (gone.category() != io.github.alexpitcher.borderlink.core.gate.OverheadInfo.Category.NONE || !gone.lane().isEmpty()) h.fail("unlinked display shows nothing: " + gone);
                })
                .thenSucceed();
    }

    // ---- connected barriers and decoration

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void queuePostsConnectAndReleaseAndRotate(GameTestHelper h) {
        BlockPos a = new BlockPos(3, LaneRig.Y, 3), b = a.east(), c = a.south();
        for (int x = 2; x <= 5; x++) for (int z = 2; z <= 5; z++) h.setBlock(new BlockPos(x, LaneRig.Y, z), net.minecraft.world.level.block.Blocks.AIR);
        h.setBlock(a, Blocks.QUEUE_POST.get());
        h.setBlock(b, Blocks.QUEUE_POST.get());
        h.setBlock(c, Blocks.GLASS_PARTITION.get());
        BlockState sa = h.getBlockState(a);
        if (!sa.getValue(BlockConnecting.EAST)) h.fail("post connects to its neighbouring post");
        if (!sa.getValue(BlockConnecting.SOUTH)) h.fail("a post joins a glass partition (barrier pieces form one run)");
        if (sa.getValue(BlockConnecting.WEST) || sa.getValue(BlockConnecting.NORTH)) h.fail("no phantom connections to air");
        h.setBlock(a.north(), Blocks.FLOOR.get("arrow").get());
        if (h.getBlockState(a).getValue(BlockConnecting.NORTH)) h.fail("a floor decal is not a barrier and must not connect");
        h.setBlock(b, net.minecraft.world.level.block.Blocks.AIR);
        if (h.getBlockState(a).getValue(BlockConnecting.EAST)) h.fail("connection is released when the neighbour is removed");
        BlockState rotated = sa.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90);
        if (!rotated.getValue(BlockConnecting.SOUTH)) h.fail("rotation turns the east arm to the south");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void decorationsAreNotEquipmentAndRecordNothing(GameTestHelper h) {
        LaneRig.clearTestVolume(h);
        var data = io.github.alexpitcher.borderlink.persist.BorderLinkData.get(h.getLevel().getServer());
        int before = data.territory().equipment().size();
        BlockPos r = new BlockPos(4, LaneRig.Y, 4);
        h.setBlock(r, Blocks.DECOR_READER.get());
        h.setBlock(r.east(), Blocks.FLOOR.get("arrow").get());
        h.setBlock(r.west(), Blocks.QUEUE_POST.get());
        if (h.getBlockEntity(r) != null) h.fail("the decorative reader has no block entity: nothing to register or record");
        if (data.territory().equipment().size() != before) h.fail("decoration must never register as equipment");
        h.succeed();
    }

    // ---- decorative flags

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void flagFollowsTerritoryAndRegistersNothing(GameTestHelper h) {
        LaneRig.clearTestVolume(h);
        var data = io.github.alexpitcher.borderlink.persist.BorderLinkData.get(h.getLevel().getServer());
        var defs = new java.util.HashMap<>(data.definitions().countries());
        defs.putAll(io.github.alexpitcher.borderlink.data.ExampleData.load().definitions().countries());
        data.setDefinitions(new io.github.alexpitcher.borderlink.core.model.Definitions(defs, new java.util.HashMap<>(data.definitions().checkpoints())));
        String dim = io.github.alexpitcher.borderlink.admin.EquipmentSync.dimensionOf(h.getLevel());
        BlockPos lo = h.absolutePos(new BlockPos(1, 0, 1)), hi = h.absolutePos(new BlockPos(8, 0, 8));
        var rect = io.github.alexpitcher.borderlink.core.territory.Rect.ofCorners(lo.getX(), lo.getZ(), hi.getX(), hi.getZ());
        var stale = new java.util.ArrayList<io.github.alexpitcher.borderlink.core.territory.Edit>();
        for (var r : data.territory().map().regions()) if (r.dimension().equals(dim) && r.rect().overlaps(rect)) stale.add(new io.github.alexpitcher.borderlink.core.territory.Edit.Remove(r.id()));
        var actor = new io.github.alexpitcher.borderlink.admin.TerritoryService.Actor(new java.util.UUID(1, 2), "test-admin", true);
        if (!stale.isEmpty()) io.github.alexpitcher.borderlink.admin.TerritoryService.applyEdits(data, actor, data.territory().map().revision(), stale, 1L);
        int equipmentBefore = data.territory().equipment().size();
        BlockPos pole = new BlockPos(4, LaneRig.Y, 4), wall = new BlockPos(5, LaneRig.Y, 4);
        h.setBlock(pole.below(), net.minecraft.world.level.block.Blocks.STONE);
        h.setBlock(pole, Blocks.FLAG_POLE.get());
        h.setBlock(wall.below(), net.minecraft.world.level.block.Blocks.STONE);
        h.setBlock(wall.relative(Direction.SOUTH, -1), net.minecraft.world.level.block.Blocks.STONE);
        var level = h.getLevel();
        var be = (io.github.alexpitcher.borderlink.block.BlockEntityDecorFlag) h.getBlockEntity(pole);
        be.refresh(level.getLevel());
        if (be.look() != null) h.fail("outside every country the flag is neutral, got " + be.look());
        var res = io.github.alexpitcher.borderlink.admin.TerritoryService.applyEdits(data, actor, data.territory().map().revision(),
                java.util.List.of(new io.github.alexpitcher.borderlink.core.territory.Edit.Add("borderlink_example:aurelia", dim, rect)), 1L);
        if (!res.ok()) h.fail("could not draw the territory: " + res.failure() + " " + res.rejection());
        be.refresh(level.getLevel());
        if (be.look() == null || !be.look().code().equals(data.definitions().country("borderlink_example:aurelia").orElseThrow().code())) h.fail("inside Aurelia the flag is Aurelia's, got " + be.look());
        if (data.territory().equipment().size() != equipmentBefore) h.fail("a decorative flag must not register as equipment");
        var tag = be.getUpdateTag();
        if (!tag.contains("look")) h.fail("the look is synchronised to clients");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void readerBroadcastsRefusalOnlyAsNotCleared(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, "borderlink_example:aurelia_citizens_only");
        ServerPlayer p = lane.player();
        lane.give(p, "borealis"); // not a citizen: refused with the country named in the arguments
        lane.moveTo(p, -4, 0);
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (!lane.reader().displayKey().startsWith("borderlink.denial.")) h.fail("server keeps the real refusal, got " + lane.reader().displayKey()); })
                .thenExecute(() -> {
                    var tag = lane.reader().getUpdateTag();
                    if (!tag.getString("status").equals("borderlink.denial.generic")) h.fail("broadcast status must be generic, was " + tag.getString("status"));
                    if (!tag.getList("args", 8).isEmpty()) h.fail("broadcast must carry no refusal arguments: " + tag.get("args"));
                    if (tag.toString().toLowerCase().contains("borealis") && !tag.contains("look")) h.fail("no country detail outside the look: " + tag);
                })
                .thenSucceed();
    }
}
