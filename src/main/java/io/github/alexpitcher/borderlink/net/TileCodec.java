package io.github.alexpitcher.borderlink.net;

import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Wire format of a distant railway tile. Coordinates are sent as half-blocks in variable-length integers; every count is
 * capped on both sides, so a tile always fits one packet and a hostile or corrupt one cannot make the receiver allocate more
 * than the caps allow. When the sender's picture is bigger than the caps, it is cut (rails first) and flagged.
 */
public final class TileCodec {

    public static final int MAX_STATIONS = 400, MAX_ROUTES = 300, MAX_RAILS = 2500, MAX_SEGMENTS = 96, MAX_POINTS = 400, MAX_STOPS = 200;
    public static final int MAX_TOTAL_POINTS = 60_000, MAX_NAME = 160;

    /** A tile, and whether anything was left out to fit. */
    public record Tile(TransitMap map, boolean truncated) {}

    private TileCodec() {}

    public static void write(FriendlyByteBuf b, TransitMap m) {
        int budget = MAX_TOTAL_POINTS;
        boolean cut = m.stations().size() > MAX_STATIONS || m.routes().size() > MAX_ROUTES || m.rails().size() > MAX_RAILS;
        List<TransitMap.Station> stations = m.stations().subList(0, Math.min(MAX_STATIONS, m.stations().size()));
        b.writeBoolean(false);                      // placeholder for "truncated", fixed below via a second pass
        int flagIndex = b.writerIndex() - 1;
        b.writeVarInt(stations.size());
        for (TransitMap.Station s : stations) {
            b.writeVarLong(s.id());
            b.writeUtf(cap(s.name()), MAX_NAME);
            b.writeInt(s.colour());
            Rect r = s.bounds();
            b.writeVarInt(r.minX()); b.writeVarInt(r.minZ()); b.writeVarInt(r.maxX()); b.writeVarInt(r.maxZ());
        }
        List<TransitMap.Route> routes = new ArrayList<>();
        for (TransitMap.Route r : m.routes()) {
            if (routes.size() >= MAX_ROUTES) break;
            int pts = 0;
            for (var p : r.path()) pts += p.size();
            if (r.path().size() > MAX_SEGMENTS || r.stationIds().size() > MAX_STOPS || pts > budget) { cut = true; continue; }
            budget -= pts;
            routes.add(r);
        }
        b.writeVarInt(routes.size());
        for (TransitMap.Route r : routes) {
            b.writeVarLong(r.id());
            b.writeUtf(cap(r.name()), MAX_NAME);
            b.writeInt(r.colour());
            b.writeVarInt(r.stationIds().size());
            for (long id : r.stationIds()) b.writeVarLong(id);
            b.writeVarInt(r.path().size());
            for (int i = 0; i < r.path().size(); i++) {
                b.writeByte(r.accuracy().get(i).ordinal());
                line(b, r.path().get(i));
            }
        }
        List<TransitMap.Rail> rails = new ArrayList<>();
        for (TransitMap.Rail r : m.rails()) {
            if (rails.size() >= MAX_RAILS || r.line().size() > MAX_POINTS || r.line().size() > budget) { cut = true; continue; }
            budget -= r.line().size();
            rails.add(r);
        }
        b.writeVarInt(rails.size());
        for (TransitMap.Rail r : rails) { b.writeByte(r.kind().ordinal()); line(b, r.line()); }
        b.setBoolean(flagIndex, cut);
    }

    public static Tile read(FriendlyByteBuf b, String dimension) {
        boolean cut = b.readBoolean();
        int[] budget = {MAX_TOTAL_POINTS};
        int ns = count(b, MAX_STATIONS);
        List<TransitMap.Station> stations = new ArrayList<>();
        for (int i = 0; i < ns; i++) {
            long id = b.readVarLong();
            String name = b.readUtf(MAX_NAME);
            int colour = b.readInt();
            stations.add(new TransitMap.Station(id, name, colour & 0xFFFFFF, new Rect(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt()), dimension));
        }
        int nr = count(b, MAX_ROUTES);
        List<TransitMap.Route> routes = new ArrayList<>();
        for (int i = 0; i < nr; i++) {
            long id = b.readVarLong();
            String name = b.readUtf(MAX_NAME);
            int colour = b.readInt();
            int stops = count(b, MAX_STOPS);
            List<Long> ids = new ArrayList<>();
            for (int k = 0; k < stops; k++) ids.add(b.readVarLong());
            int segs = count(b, MAX_SEGMENTS);
            List<TransitMap.Polyline> path = new ArrayList<>();
            List<TransitMap.Accuracy> acc = new ArrayList<>();
            for (int k = 0; k < segs; k++) {
                acc.add(enumOf(TransitMap.Accuracy.values(), b.readByte()));
                path.add(readLine(b, budget));
            }
            routes.add(new TransitMap.Route(id, name, colour & 0xFFFFFF, path, acc, ids));
        }
        int nl = count(b, MAX_RAILS);
        List<TransitMap.Rail> rails = new ArrayList<>();
        for (int i = 0; i < nl; i++) rails.add(new TransitMap.Rail(enumOf(TransitMap.Kind.values(), b.readByte()), readLine(b, budget)));
        return new Tile(new TransitMap(0, stations, routes, rails), cut);
    }

    private static String cap(String s) { return s.length() <= MAX_NAME ? s : s.substring(0, MAX_NAME); }

    private static void line(FriendlyByteBuf b, TransitMap.Polyline p) {
        b.writeVarInt(p.size());
        int px = 0, pz = 0;
        for (int i = 0; i < p.size(); i++) {      // deltas in half-blocks: short for the common smooth track
            int x = (int) Math.round(p.x(i) * 2), z = (int) Math.round(p.z(i) * 2);
            b.writeVarInt(x - px); b.writeVarInt(z - pz);
            px = x; pz = z;
        }
    }

    private static TransitMap.Polyline readLine(FriendlyByteBuf b, int[] budget) {
        int n = count(b, MAX_POINTS);
        budget[0] -= n;
        if (budget[0] < 0) throw new IllegalArgumentException("tile has more points than allowed");
        double[] xs = new double[n], zs = new double[n];
        int px = 0, pz = 0;
        for (int i = 0; i < n; i++) {
            px += b.readVarInt(); pz += b.readVarInt();
            xs[i] = px / 2.0; zs[i] = pz / 2.0;
        }
        return new TransitMap.Polyline(xs, zs);
    }

    private static int count(FriendlyByteBuf b, int max) {
        int n = b.readVarInt();
        if (n < 0 || n > max) throw new IllegalArgumentException("count " + n + " exceeds " + max);
        return n;
    }

    private static <E> E enumOf(E[] all, int ordinal) {
        if (ordinal < 0 || ordinal >= all.length) throw new IllegalArgumentException("bad enum ordinal " + ordinal);
        return all[ordinal];
    }
}
