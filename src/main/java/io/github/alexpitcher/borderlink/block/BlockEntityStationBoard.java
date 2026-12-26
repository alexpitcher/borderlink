package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.board.BoardContent;
import io.github.alexpitcher.borderlink.core.board.BoardRow;
import io.github.alexpitcher.borderlink.core.board.BoardRules;
import io.github.alexpitcher.borderlink.core.board.BoardSpeech;
import io.github.alexpitcher.borderlink.core.board.BoardStyle;
import io.github.alexpitcher.borderlink.net.BoardMessages;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * The working half of a station board, in its lower left cell. The server finds the nearest station, reads its trains from the timetable source and sends
 * clients only what the board shows, and only when that changes. It never writes to the railway. Saved: the installer's choices, nothing about trains.
 */
public final class BlockEntityStationBoard extends BlockEntity {

    private static final int REFRESH_TICKS = 20;
    /** Boards work while someone could see or hear them. */
    private static final double ACTIVE = 160;

    private static final Map<String, BoardSpeech.Station> SPOKEN = new HashMap<>();

    private BoardContent content = BoardContent.WAITING;
    /** The source's clock minus this computer's. */
    private long offset;
    private long platform;                                   // the installer's choice, 0 = the nearest
    private BoardSpeech.Settings speech = BoardSpeech.Settings.DEFAULT;

    public BlockEntityStationBoard(BlockPos pos, BlockState state) { super(BlockEntityTypes.STATION_BOARD.get(), pos, state); }

    public BoardStyle style() { return getBlockState().getBlock() instanceof BlockStationBoard b ? b.style() : BoardStyle.UK_LED; }

    public Direction facing() { return getBlockState().getBlock() instanceof BlockStationBoard ? getBlockState().getValue(BlockStationBoard.FACING) : Direction.NORTH; }

    public BoardContent content() { return content; }

    public long now() { return System.currentTimeMillis() + offset; }

    public long platform() { return platform; }

    public BoardSpeech.Settings speech() { return speech; }

    // ------------------------------------------------------------------------------------------ server

    public static void serverTick(Level level, BlockPos pos, BlockState state, BlockEntityStationBoard be) {
        if (level.getGameTime() % REFRESH_TICKS != Math.floorMod(pos.asLong(), REFRESH_TICKS)) return;        // spread boards over the ticks
        for (var p : level.players()) if (p.distanceToSqr(pos.getX(), pos.getY(), pos.getZ()) < ACTIVE * ACTIVE) { be.refresh((ServerLevel) level); return; }
    }

    /** Read the timetable now (the tick does this every second; tests call it directly). */
    public void refresh(ServerLevel level) {
        BoardFeed.Answer a = BoardFeed.look(level, worldPosition);
        BoardContent next;
        String station = "";
        if (a == null) next = BoardFeed.available() ? BoardContent.WAITING : BoardContent.of(BoardContent.State.NO_LIVE_DATA);
        else {
            offset = a.data().currentTime() - a.at();
            int stale = BorderLinkConfig.staleAfterSeconds();
            List<BoardRules.Plat> all = plats(a);
            BoardRules.Plat near = nearest(all);
            if (stale > 0 && System.currentTimeMillis() - a.at() > Math.max(stale, 15) * 1000L) next = BoardContent.of(BoardContent.State.NO_LIVE_DATA);
            else if (near == null) next = BoardContent.of(BoardContent.State.NO_STATION);
            else {
                station = level.dimension().location() + "/" + (near.stationId() != 0 ? near.stationId() : near.id());
                List<BoardRules.Plat> serve = style().onePlatform ? List.of(near) : BoardRules.stationOf(all, near);
                List<BoardRules.Train> trains = new ArrayList<>();
                for (var r : a.data().rows()) trains.add(io.github.alexpitcher.borderlink.compat.RailwayLinkEvents.train(r));
                Map<Long, List<BoardRules.Stop>> routes = new HashMap<>();
                a.data().routes().forEach((id, stops) -> routes.put(id, stops.stream().map(s -> new BoardRules.Stop(s.platformId(), s.station())).toList()));
                var cancelled = BorderLinkData.get(level.getServer()).cancellations().displayed(now());
                next = new BoardContent(BoardContent.State.OK, near.station(), style().onePlatform ? near.name() : "", BorderLinkConfig.delayThresholdSeconds() * 1000L,
                        BoardRules.rows(style(), serve, trains, routes, cancelled,
                                io.github.alexpitcher.borderlink.compat.RailwayLinkEvents.confirmed(serve, now(), BorderLinkData.get(level.getServer()).cancellations().holdMs()), now()));
            }
        }
        if (!next.equals(content)) {
            content = next;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
        if (content.state() == BoardContent.State.OK) speak(level, station);
    }

    private static List<BoardRules.Plat> plats(BoardFeed.Answer a) {
        return a.data().platforms().stream().map(p -> new BoardRules.Plat(p.id(), p.name(), p.station(), p.stationId(), p.x(), p.y(), p.z())).toList();
    }

    /** The chosen platform while it exists, else the nearest one. */
    private BoardRules.Plat nearest(List<BoardRules.Plat> all) {
        if (style().onePlatform && platform != 0) for (var p : all) if (p.id() == platform) return p;
        return BoardRules.nearest(all, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ());
    }

    private void speak(ServerLevel level, String station) {
        SPOKEN.values().removeIf(s -> Math.abs(now() - s.touched()) > 60 * 60_000);
        var line = BoardSpeech.next(style(), content, speech, SPOKEN.computeIfAbsent(station, k -> new BoardSpeech.Station()), now());
        if (line != null) BoardMessages.speak(level, this, line);
    }

    /** Forget what has been said (server stopped, tests). */
    public static void forgetSpoken() { SPOKEN.clear(); }

    /** The middle of the board, where its voice comes from. */
    public net.minecraft.world.phys.Vec3 centre() {
        Direction across = BlockStationBoard.across(facing());
        double w = (style().blocksWide - 1) / 2.0;
        return net.minecraft.world.phys.Vec3.atCenterOf(worldPosition).add(across.getStepX() * w, (style().blocksHigh - 1) / 2.0, across.getStepZ() * w);
    }

    public void openSettings(ServerPlayer player) {
        CompoundTag t = new CompoundTag();
        writeSettings(t);
        ListTag names = new ListTag();
        BoardFeed.Answer a = BoardFeed.look(player.serverLevel(), worldPosition);
        if (a != null && style().onePlatform) {
            List<BoardRules.Plat> all = plats(a);
            BoardRules.Plat near = nearest(all);
            if (near != null) for (BoardRules.Plat p : BoardRules.stationOf(all, near)) {
                CompoundTag n = new CompoundTag();
                n.putLong("id", p.id());
                n.putString("name", p.name());
                names.add(n);
            }
        }
        t.put("platforms", names);
        BoardMessages.open(player, worldPosition, t);
    }

    /** An installer's saved choices; the caller has checked the player. Values are clamped, unknown kinds ignored. */
    public void applySettings(CompoundTag t) {
        readSettings(t);
        setChanged();
        if (level instanceof ServerLevel sl) refresh(sl);
    }

    // ------------------------------------------------------------------------------------------ saving and synchronising

    private void writeSettings(CompoundTag t) {
        t.putLong("platform", platform);
        t.putBoolean("speech", speech.on());
        t.putInt("volume", speech.volume());
        t.putInt("quiet", speech.quietMinutes());
        ListTag k = new ListTag();
        for (BoardSpeech.Kind x : BoardSpeech.Kind.values()) if (speech.kinds().contains(x)) k.add(StringTag.valueOf(x.name()));
        t.put("says", k);
    }

    private void readSettings(CompoundTag t) {
        platform = t.getLong("platform");
        if (!t.contains("says", Tag.TAG_LIST)) { speech = BoardSpeech.Settings.DEFAULT; return; }
        EnumSet<BoardSpeech.Kind> kinds = EnumSet.noneOf(BoardSpeech.Kind.class);
        ListTag k = t.getList("says", Tag.TAG_STRING);
        for (BoardSpeech.Kind x : BoardSpeech.Kind.values()) if (k.contains(StringTag.valueOf(x.name()))) kinds.add(x);
        speech = new BoardSpeech.Settings(t.getBoolean("speech"), kinds, t.getInt("volume"), t.getInt("quiet"));
    }

    @Override
    protected void saveAdditional(CompoundTag t) { super.saveAdditional(t); writeSettings(t); }

    @Override
    public void load(CompoundTag t) { super.load(t); readSettings(t); }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        t.putInt("state", content.state().ordinal());
        t.putLong("now", now());
        t.putString("station", content.station());
        t.putString("track", content.platform());
        t.putLong("delay", content.delayMs());
        ListTag rows = new ListTag();
        for (BoardRow r : content.rows()) {
            CompoundTag n = new CompoundTag();
            n.putLongArray("t", new long[] {r.scheduled(), r.expected(), r.arrival(), r.departure()});
            n.putBoolean("live", r.realtime());
            n.putBoolean("off", r.cancelled());
            n.putBoolean("held", r.held());
            n.putString("to", r.place());
            n.putString("no", r.number());
            n.putString("line", r.route());
            n.putInt("col", r.colour());
            n.putString("pl", r.platform());
            ListTag stops = new ListTag();
            for (String s : r.stops()) stops.add(StringTag.valueOf(s));
            n.put("via", stops);
            rows.add(n);
        }
        t.put("rows", rows);
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) { if (pkt.getTag() != null) handleUpdateTag(pkt.getTag()); }

    @Override
    public void handleUpdateTag(CompoundTag t) {
        offset = t.getLong("now") - System.currentTimeMillis();
        List<BoardRow> rows = new ArrayList<>();
        for (Tag x : t.getList("rows", Tag.TAG_COMPOUND)) {
            CompoundTag n = (CompoundTag) x;
            long[] w = n.getLongArray("t");
            if (w.length != 4) continue;
            List<String> stops = new ArrayList<>();
            for (Tag s : n.getList("via", Tag.TAG_STRING)) stops.add(s.getAsString());
            rows.add(new BoardRow(w[0], w[1], w[2], w[3], n.getBoolean("live"), n.getBoolean("off"), n.getString("to"), n.getString("no"), n.getString("line"), n.getInt("col"), n.getString("pl"), stops, n.getBoolean("held")));
        }
        var states = BoardContent.State.values();
        content = new BoardContent(states[Math.floorMod(t.getInt("state"), states.length)], t.getString("station"), t.getString("track"), t.getLong("delay"), rows);
    }

    @Override
    public AABB getRenderBoundingBox() {
        Direction a = BlockStationBoard.across(facing());
        int w = style().blocksWide - 1;
        return new AABB(worldPosition).minmax(new AABB(worldPosition.relative(a, w).above(style().blocksHigh - 1))).inflate(0.1);
    }
}
