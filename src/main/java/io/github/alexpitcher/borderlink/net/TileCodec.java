package io.github.alexpitcher.borderlink.net;

import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import java.util.ArrayList;
import java.util.List;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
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

    /**
     * Hard limit on the encoded tile. Forge 1.20.1 sends a clientbound custom payload as ONE packet and vanilla refuses a payload
     * over 1 MiB ({@code ClientboundCustomPayloadPacket.MAX_PAYLOAD_SIZE = 1048576}); the rest of the message (cell, status, dimension
     * name, channel header) is far below {@link #ENVELOPE_RESERVE}. Items that would not fit are left out and the tile is flagged.
     */
    public static final int MAX_BYTES = 1_048_576 - 8192, ENVELOPE_RESERVE = 8192;

    public static void write(FriendlyByteBuf b, TransitMap m) {
        int[] budget = {MAX_TOTAL_POINTS};
        boolean[] cut = {m.stations().size() > MAX_STATIONS || m.routes().size() > MAX_ROUTES || m.rails().size() > MAX_RAILS};
        int[] used = {1 + 3 * 5};                   // flag + the three section counts at their widest
        List<ByteBuf> stations = new ArrayList<>(), routes = new ArrayList<>(), rails = new ArrayList<>();
        try {
            for (TransitMap.Station s : m.stations()) {
                if (stations.size() >= MAX_STATIONS) break;
                ByteBuf x = Unpooled.buffer(64);
                FriendlyByteBuf f = new FriendlyByteBuf(x);
                f.writeVarLong(s.id());
                f.writeUtf(cap(s.name()), MAX_NAME);
                f.writeInt(s.colour());
                Rect r = s.bounds();
                f.writeVarInt(r.minX()); f.writeVarInt(r.minZ()); f.writeVarInt(r.maxX()); f.writeVarInt(r.maxZ());
                if (!admit(x, used, stations, cut)) break;
            }
            for (TransitMap.Route r : m.routes()) {
                if (routes.size() >= MAX_ROUTES) break;
                if (r.path().size() > MAX_SEGMENTS || r.stationIds().size() > MAX_STOPS) { cut[0] = true; continue; }
                // every polyline is fitted to MAX_POINTS (the reader's bound) BEFORE it is counted or written
                List<TransitMap.Polyline> fitted = new ArrayList<>();
                int pts = 0;
                for (TransitMap.Polyline p : r.path()) {
                    TransitMap.Polyline q = fit(p, cut);
                    fitted.add(q);
                    pts += q.size();
                }
                if (pts > budget[0]) { cut[0] = true; continue; }
                ByteBuf x = Unpooled.buffer(256);
                FriendlyByteBuf f = new FriendlyByteBuf(x);
                f.writeVarLong(r.id());
                f.writeUtf(cap(r.name()), MAX_NAME);
                f.writeInt(r.colour());
                f.writeVarInt(r.stationIds().size());
                for (long id : r.stationIds()) f.writeVarLong(id);
                f.writeVarInt(fitted.size());
                for (int i = 0; i < fitted.size(); i++) {
                    f.writeByte(r.accuracy().get(i).ordinal());
                    line(f, fitted.get(i));
                }
                if (!admit(x, used, routes, cut)) continue;
                budget[0] -= pts;
            }
            for (TransitMap.Rail r : m.rails()) {
                if (rails.size() >= MAX_RAILS) break;
                TransitMap.Polyline q = fit(r.line(), cut);
                if (q.size() > budget[0]) { cut[0] = true; continue; }
                ByteBuf x = Unpooled.buffer(32);
                FriendlyByteBuf f = new FriendlyByteBuf(x);
                f.writeByte(r.kind().ordinal());
                line(f, q);
                if (!admit(x, used, rails, cut)) continue;
                budget[0] -= q.size();
            }
            b.writeBoolean(cut[0]);
            section(b, stations);
            section(b, routes);
            section(b, rails);
        } finally {
            for (List<ByteBuf> l : List.of(stations, routes, rails)) for (ByteBuf x : l) x.release();
        }
    }

    /** Keep the item if the tile stays within {@link #MAX_BYTES}; otherwise release it and mark the tile partial. */
    private static boolean admit(ByteBuf item, int[] used, List<ByteBuf> into, boolean[] cut) {
        if (used[0] + item.readableBytes() > MAX_BYTES - ENVELOPE_RESERVE) { item.release(); cut[0] = true; return false; }
        used[0] += item.readableBytes();
        into.add(item);
        return true;
    }

    private static void section(FriendlyByteBuf b, List<ByteBuf> items) {
        b.writeVarInt(items.size());
        for (ByteBuf x : items) b.writeBytes(x, x.readerIndex(), x.readableBytes());
    }

    /**
     * A polyline the reader will accept: at most {@link #MAX_POINTS} points, keeping the first and last point and an even sample
     * of the rest (the shape is simplified, never extended). Marks the tile partial when it had to.
     */
    static TransitMap.Polyline fit(TransitMap.Polyline p, boolean[] cut) {
        int n = p.size();
        if (n <= MAX_POINTS) return p;
        cut[0] = true;
        double[] xs = new double[MAX_POINTS], zs = new double[MAX_POINTS];
        for (int i = 0; i < MAX_POINTS; i++) {
            int src = (int) Math.round(i * (n - 1) / (double) (MAX_POINTS - 1));
            xs[i] = p.x(src);
            zs[i] = p.z(src);
        }
        return new TransitMap.Polyline(xs, zs);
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
