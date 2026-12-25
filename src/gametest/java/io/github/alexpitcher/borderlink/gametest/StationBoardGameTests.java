package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.Items;
import io.github.alexpitcher.borderlink.block.BlockEntityStationBoard;
import io.github.alexpitcher.borderlink.block.BlockStationBoard;
import io.github.alexpitcher.borderlink.block.BoardFeed;
import io.github.alexpitcher.borderlink.compat.TimetableSource;
import io.github.alexpitcher.borderlink.core.board.BoardContent;
import io.github.alexpitcher.borderlink.core.board.BoardSpeech;
import io.github.alexpitcher.borderlink.core.board.BoardStyle;
import io.github.alexpitcher.borderlink.net.BoardMessages;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** The placeable station boards: placement and removal as one thing, live rows from a timetable source, saved settings. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class StationBoardGameTests {

    private static final BlockPos WALL = new BlockPos(3, 2, 4);

    private static void expect(GameTestHelper h, boolean ok, String msg) { if (!ok) h.fail(msg); }

    /** A clean wall whose north side is free. */
    private static ServerPlayer wall(GameTestHelper h) {
        for (int x = -3; x <= 9; x++) for (int y = 2; y <= 6; y++) {
            h.setBlock(new BlockPos(x, y, 4), net.minecraft.world.level.block.Blocks.STONE);
            for (int z = 2; z <= 3; z++) h.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR);
        }
        return LaneRig.mockPlayer(h);
    }

    private static void place(GameTestHelper h, ServerPlayer p, BoardStyle s) {
        BlockPos at = h.absolutePos(WALL);
        ItemStack stack = new ItemStack(Items.STATION_BOARDS.get(s).get());
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false)));
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    private static int cells(GameTestHelper h, BoardStyle s) {
        int n = 0;
        for (int x = -6; x <= 12; x++) for (int y = 1; y <= 8; y++) if (h.getBlockState(new BlockPos(x, y, 3)).is(Blocks.STATION_BOARDS.get(s).get())) n++;
        return n;
    }

    private static BlockEntityStationBoard board(GameTestHelper h) {
        BlockPos clicked = h.absolutePos(WALL.north());
        BlockState st = h.getLevel().getBlockState(clicked);
        return (BlockEntityStationBoard) h.getLevel().getBlockEntity(BlockStationBoard.origin(clicked, st));
    }

    @GameTest(template = "empty")
    public static void everyBoardIsPlacedWholeAndBreaksAsOneItem(GameTestHelper h) {
        ServerPlayer p = wall(h);
        for (BoardStyle s : BoardStyle.values()) {
            place(h, p, s);
            expect(h, cells(h, s) == s.blocksWide * s.blocksHigh, s.id() + " placed " + cells(h, s) + " cells");
            expect(h, board(h) != null && board(h).style() == s, s.id() + " has no working cell");
            BlockPos cell = h.absolutePos(WALL.north());
            AABB outline = h.getLevel().getBlockState(cell).getShape(h.getLevel(), cell).bounds().move(cell);
            BlockPos first = board(h).getBlockPos(), last = first.relative(BlockStationBoard.across(Direction.NORTH), s.blocksWide - 1).above(s.blocksHigh - 1);
            expect(h, outline.minX == Math.min(first.getX(), last.getX()) && outline.maxX == Math.max(first.getX(), last.getX()) + 1 && outline.minY == first.getY() && outline.maxY == last.getY() + 1,
                    s.id() + " outline " + outline);
            expect(h, h.getLevel().getBlockState(cell).getCollisionShape(h.getLevel(), cell).bounds().getXsize() == 1, s.id() + ": a cell's own slab is one block wide");
            h.getLevel().destroyBlock(h.absolutePos(WALL.north()), true);
            expect(h, cells(h, s) == 0, s.id() + " left " + cells(h, s) + " cells behind");
            List<ItemEntity> drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(WALL)).inflate(9), e -> e.getItem().is(Items.STATION_BOARDS.get(s).get()));
            expect(h, drops.size() == 1 && drops.get(0).getItem().getCount() == 1, s.id() + " dropped " + drops.size());
            drops.forEach(ItemEntity::discard);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aBoardMovesAsideOrIsRefusedButNeverReplacesBlocks(GameTestHelper h) {
        ServerPlayer p = wall(h);
        BlockPos beside = WALL.north().west();
        h.setBlock(beside, net.minecraft.world.level.block.Blocks.GOLD_BLOCK);
        place(h, p, BoardStyle.UK_LED);
        expect(h, cells(h, BoardStyle.UK_LED) == 8, "it should fit on the other side of the block: " + cells(h, BoardStyle.UK_LED));
        h.assertBlockPresent(net.minecraft.world.level.block.Blocks.GOLD_BLOCK, beside);
        h.getLevel().destroyBlock(h.absolutePos(WALL.north()), false);
        h.setBlock(WALL.north().east(), net.minecraft.world.level.block.Blocks.GOLD_BLOCK);
        place(h, p, BoardStyle.UK_LED);
        expect(h, cells(h, BoardStyle.UK_LED) == 0, "one free column is not enough");
        h.setBlock(beside, net.minecraft.world.level.block.Blocks.AIR);
        h.setBlock(WALL.north().east(), net.minecraft.world.level.block.Blocks.AIR);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMirroredBoardStillFindsItsOwnCells(GameTestHelper h) {
        BlockState st = Blocks.STATION_BOARDS.get(BoardStyle.UK_LED).get().defaultBlockState();
        for (Direction f : Direction.Plane.HORIZONTAL) for (Mirror m : Mirror.values()) {
            BlockPos o = new BlockPos(0, 0, 0), want = null;
            for (int col = 0; col < 4; col++) {
                BlockPos p = o.relative(BlockStationBoard.across(f), col);
                BlockPos moved = m == Mirror.LEFT_RIGHT ? new BlockPos(p.getX(), 0, -p.getZ()) : m == Mirror.FRONT_BACK ? new BlockPos(-p.getX(), 0, p.getZ()) : p;
                BlockPos origin = BlockStationBoard.origin(moved, st.setValue(BlockStationBoard.FACING, f).setValue(BlockStationBoard.COL, col).mirror(m));
                if (want == null) want = origin;
                expect(h, want.equals(origin), f + " " + m + " column " + col);
            }
        }
        h.succeed();
    }

    private static class Source implements TimetableSource {
        final long now = System.currentTimeMillis();
        final int x, z;
        List<Raw> rows = List.of();

        Source(BlockPos p) { x = p.getX(); z = p.getZ(); }

        Raw train(long in, long late) { return new Raw(1, 5, now + in + late, now + in + late + 20_000, late, true, false, "Gamma", "Line", "7", 0x123456); }

        @Override
        public void fetchAround(ServerLevel level, int cx, int cz, int radius, int per, Consumer<Fetched> done) {
            done.accept(new Fetched(List.of(new Platform(1, "4", "Central", x, z, 9, 0), new Platform(2, "5", "Central", x + 9, z, 9, 0)), rows, System.currentTimeMillis(), per,
                    Map.of(5L, List.of(new Stop(1, "Central"), new Stop(3, "Beta"), new Stop(4, "Gamma")))));
        }

        @Override
        public void fetchPlatforms(ServerLevel level, Collection<Long> ids, int per, Consumer<Fetched> done) { throw new AssertionError("boards never use this"); }
    }

    /** Alone in its batch: it replaces the timetable source for the whole server while it runs. */
    @GameTest(template = "empty", batch = "station_board_source")
    public static void aBoardShowsItsPlatformSavesItsSettingsAndSendsBothToClients(GameTestHelper h) {
        ServerPlayer p = wall(h);
        place(h, p, BoardStyle.SNCF_PLATFORM);
        BlockEntityStationBoard b = board(h);
        Source src = new Source(b.getBlockPos());
        src.rows = List.of(src.train(120_000, 0));
        try {
            BoardFeed.replaceSource(src);
            b.refresh(h.getLevel());
            expect(h, b.content().state() == BoardContent.State.OK && b.content().rows().size() == 1, "content " + b.content());
            expect(h, b.content().platform().equals("4") && b.content().rows().get(0).stops().equals(List.of("Beta", "Gamma")), "content " + b.content());

            BlockEntityStationBoard client = new BlockEntityStationBoard(b.getBlockPos(), b.getBlockState());
            client.handleUpdateTag(b.getUpdateTag());
            expect(h, client.content().equals(b.content()), "clients see " + client.content());

            CompoundTag t = new CompoundTag();
            t.putLong("platform", 2);
            t.putBoolean("speech", true);
            t.putInt("volume", 900);
            t.putInt("quiet", 7);
            ListTag says = new ListTag();
            says.add(StringTag.valueOf("DELAYED"));
            says.add(StringTag.valueOf("SELF_DESTRUCT"));
            t.put("says", says);
            Vec3 at = b.getBlockPos().getCenter();
            p.moveTo(at.x + 60, at.y, at.z);
            expect(h, !BoardMessages.save(p, new BoardMessages.Save(b.getBlockPos(), t)), "too far away to change it");
            p.moveTo(at.x, at.y, at.z - 2);
            expect(h, BoardMessages.save(p, new BoardMessages.Save(b.getBlockPos(), t)), "a builder beside it may");
            expect(h, b.content().platform().equals("5") && b.content().rows().isEmpty(), "platform 5 has no trains: " + b.content());

            BlockEntityStationBoard reloaded = new BlockEntityStationBoard(b.getBlockPos(), b.getBlockState());
            reloaded.load(b.saveWithoutMetadata());
            expect(h, reloaded.platform() == 2 && reloaded.speech().equals(new BoardSpeech.Settings(true, java.util.Set.of(BoardSpeech.Kind.DELAYED), 100, 7)), "saved " + reloaded.speech());
        } finally {
            BoardFeed.replaceSource(null);
        }
        h.succeed();
    }

    /** RailwayLink is not installed here, so its documented JSON events are fed in by hand; the real mod is exercised by the client showcase. */
    @GameTest(template = "empty", batch = "station_board_confirmed")
    public static void confirmedHoldsAndCancellationsAreShownAndRequestsAreNot(GameTestHelper h) {
        ServerPlayer p = wall(h);
        place(h, p, BoardStyle.UK_LED);
        BlockEntityStationBoard b = board(h);
        Source src = new Source(b.getBlockPos()) {
            @Override
            public void calls(net.minecraft.server.MinecraftServer server, String dimension, long siding, int index, Consumer<List<Raw>> done) {
                done.accept(siding == -7 && index == 3 ? List.of(new Raw(1, 5, now + 60_000, now + 80_000, 0, false, false, "Gamma", "Line", "7", 0x123456)) : List.of());
            }
        };
        src.rows = List.of(src.train(300_000, 0));
        var server = h.getLevel().getServer();
        try {
            io.github.alexpitcher.borderlink.compat.RailwayLinkEvents.clear();
            BoardFeed.replaceSource(src);
            b.refresh(h.getLevel());
            expect(h, b.content().rows().size() == 1, "one running train " + b.content());
            event(server, "DEPARTURE_HELD", "REQUESTED");
            b.refresh(h.getLevel());
            expect(h, b.content().rows().size() == 1, "a request is not shown " + b.content());
            event(server, "DEPARTURE_HELD", "CONFIRMED");
            b.refresh(h.getLevel());
            var held = b.content().rows();
            expect(h, held.size() == 2 && held.get(0).held() && !held.get(0).cancelled() && held.get(0).platform().equals("4") && !held.get(1).held(), "held " + held);
            BlockEntityStationBoard client = new BlockEntityStationBoard(b.getBlockPos(), b.getBlockState());
            client.handleUpdateTag(b.getUpdateTag());
            expect(h, client.content().equals(b.content()), "clients see " + client.content());
            event(server, "DEPARTURE_RELEASED", "CONFIRMED");
            src.rows = List.of(src.train(60_000, 45_000), src.train(300_000, 0));
            b.refresh(h.getLevel());
            expect(h, b.content().rows().size() == 2 && b.content().rows().get(0).held(), "it may not vanish before the next answer of the timetable " + b.content());
            BoardFeed.replaceSource(src);                                              // that answer (they are shared for two seconds)
            b.refresh(h.getLevel());
            expect(h, b.content().rows().size() == 2 && !b.content().rows().get(0).held() && b.content().rows().get(0).delayed(15_000), "released " + b.content());
            src.rows = List.of(src.train(300_000, 0));
            BoardFeed.replaceSource(src);
            event(server, "DEPARTURE_CANCELLED", "CONFIRMED");
            b.refresh(h.getLevel());
            expect(h, b.content().rows().size() == 2 && b.content().rows().get(0).cancelled(), "cancelled " + b.content());
        } finally {
            BoardFeed.replaceSource(null);
            io.github.alexpitcher.borderlink.compat.RailwayLinkEvents.clear();
        }
        h.succeed();
    }

    private static void event(net.minecraft.server.MinecraftServer s, String type, String status) {
        io.github.alexpitcher.borderlink.compat.RailwayLinkEvents.accept(s, "{\"schema\":1,\"sequence\":1,\"time\":1,\"type\":\"" + type + "\",\"status\":\"" + status
                + "\",\"dimension\":\"minecraft/overworld\",\"subject\":\"depot:1a\",\"sidingId\":-7,\"departureIndex\":3}");
    }
}
