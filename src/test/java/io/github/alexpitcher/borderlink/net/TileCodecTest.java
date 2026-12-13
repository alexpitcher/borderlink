package io.github.alexpitcher.borderlink.net;

import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap.*;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TileCodecTest {

    static Polyline line(int n, double x0) {
        double[] xs = new double[n], zs = new double[n];
        for (int i = 0; i < n; i++) { xs[i] = x0 + i * 4.5; zs[i] = -3000.5 + (i % 3) * 0.5; }
        return new Polyline(xs, zs);
    }

    static TransitMap sample() {
        var route = new Route(9_000_000_000L, "Paris Nord|Paris North", 0xE5484D, List.of(line(5, 3000.5), line(3, 3100.5)), List.of(Accuracy.EXACT, Accuracy.APPROXIMATE), List.of(1L, 2L, 3L));
        return new TransitMap(4, List.of(new Station(1, "Berlin Hbf|Berlin Central", 0xF5A524, new Rect(-3300, -40, -3250, 20), "minecraft:overworld")), List.of(route),
                List.of(new Rail(Kind.RAIL, line(8, 3000.5)), new Rail(Kind.PLATFORM, line(2, -3300.5)), new Rail(Kind.SIDING, line(4, 10.5))));
    }

    static FriendlyByteBuf buf() { return new FriendlyByteBuf(Unpooled.buffer()); }

    @Test void aTileSurvivesTheWireWithHalfBlockPrecision() {
        var b = buf();
        TileCodec.write(b, sample());
        var back = TileCodec.read(b, "minecraft:overworld");
        assertFalse(back.truncated());
        assertEquals(0, b.readableBytes(), "everything written was read");
        var m = back.map();
        assertEquals(1, m.stations().size());
        assertEquals("Berlin Hbf|Berlin Central", m.stations().get(0).name());
        assertEquals(new Rect(-3300, -40, -3250, 20), m.stations().get(0).bounds());
        assertEquals("minecraft:overworld", m.stations().get(0).dimension());
        var r = m.routes().get(0);
        assertEquals(9_000_000_000L, r.id());
        assertEquals(List.of(Accuracy.EXACT, Accuracy.APPROXIMATE), r.accuracy());
        assertEquals(List.of(1L, 2L, 3L), r.stationIds());
        assertEquals(3000.5, r.path().get(0).x(0));
        assertEquals(3000.5 + 4 * 4.5, r.path().get(0).x(4));
        assertEquals(List.of(Kind.RAIL, Kind.PLATFORM, Kind.SIDING), m.rails().stream().map(Rail::kind).toList());
        assertEquals(-3000.5, m.rails().get(0).line().z(0));
    }

    @Test void aBiggerPictureThanTheCapsIsCutAndFlaggedNotSentWhole() {
        var rails = new ArrayList<Rail>();
        for (int i = 0; i < TileCodec.MAX_RAILS + 50; i++) rails.add(new Rail(Kind.RAIL, line(2, i * 10.0)));
        var b = buf();
        TileCodec.write(b, new TransitMap(1, List.of(), List.of(), rails));
        var back = TileCodec.read(b, "d");
        assertTrue(back.truncated());
        assertEquals(TileCodec.MAX_RAILS, back.map().rails().size());
        assertTrue(b.writerIndex() < 900_000, "fits one packet");
    }

    @Test void aTileCannotMakeTheReaderAllocateMoreThanTheCapsAllow() {
        var b = buf();
        b.writeBoolean(false);
        b.writeVarInt(TileCodec.MAX_STATIONS + 1);
        assertThrows(IllegalArgumentException.class, () -> TileCodec.read(b, "d"));
        var c = buf();
        c.writeBoolean(false); c.writeVarInt(0); c.writeVarInt(0);
        c.writeVarInt(1); c.writeByte(0); c.writeVarInt(TileCodec.MAX_POINTS + 1);
        assertThrows(IllegalArgumentException.class, () -> TileCodec.read(c, "d"));
        var d = buf();
        d.writeBoolean(false); d.writeVarInt(0); d.writeVarInt(0);
        d.writeVarInt(1); d.writeByte(99); d.writeVarInt(0);
        assertThrows(IllegalArgumentException.class, () -> TileCodec.read(d, "d"), "an unknown rail kind");
    }

    @Test void aLongNameIsShortenedInsteadOfBreakingThePacket() {
        var s = new Station(1, "x".repeat(1000), 1, new Rect(0, 0, 1, 1), "d");
        var b = buf();
        TileCodec.write(b, new TransitMap(1, List.of(s), List.of(), List.of()));
        assertEquals(TileCodec.MAX_NAME, TileCodec.read(b, "d").map().stations().get(0).name().length());
    }

    @Test void messagesRoundTripIncludingTheStatusOnlyForm() {
        var ok = buf();
        new BorderLinkNet.TileMessage(3, -2, 0, "minecraft:overworld", new TileCodec.Tile(sample(), false)).write(ok);
        var m = BorderLinkNet.TileMessage.read(ok);
        assertEquals(3, m.cx()); assertEquals(-2, m.cz()); assertEquals(1, m.tile().map().routes().size());
        var no = buf();
        new BorderLinkNet.TileMessage(0, 0, 3, "minecraft:overworld", null).write(no);
        var n = BorderLinkNet.TileMessage.read(no);
        assertEquals(3, n.status()); assertNull(n.tile());
        var req = buf();
        new BorderLinkNet.TileRequestMessage(-7, 12).write(req);
        assertEquals(new BorderLinkNet.TileRequestMessage(-7, 12), BorderLinkNet.TileRequestMessage.read(req));
    }

    // ---------------------------------------------------------------- review fixes: symmetric bounds and the byte budget

    @Test void aRouteSegmentOverTheReadersPointLimitIsFittedNotRejected() {
        for (int n : new int[]{TileCodec.MAX_POINTS, TileCodec.MAX_POINTS + 1, 5000}) {
            var route = new Route(7, "Long", 0x112233, List.of(line(n, 0.5), line(3, 9000.5)), List.of(Accuracy.EXACT, Accuracy.INFERRED), List.of(1L, 2L));
            var b = buf();
            TileCodec.write(b, new TransitMap(1, List.of(), List.of(route), List.of()));
            var back = TileCodec.read(b, "d");                      // used to throw "count 401 exceeds 400" for n > 400
            assertEquals(n > TileCodec.MAX_POINTS, back.truncated(), "flagged exactly when a line was simplified, n=" + n);
            assertEquals(1, back.map().routes().size(), "the route is kept, n=" + n);
            var seg = back.map().routes().get(0).path().get(0);
            assertEquals(Math.min(n, TileCodec.MAX_POINTS), seg.size());
            assertEquals(0.5, seg.x(0), "first point kept");
            assertEquals(0.5 + (n - 1) * 4.5, seg.x(seg.size() - 1), "last point kept");
            assertEquals(3, back.map().routes().get(0).path().get(1).size(), "short segments untouched");
            assertEquals(List.of(Accuracy.EXACT, Accuracy.INFERRED), back.map().routes().get(0).accuracy());
        }
    }

    @Test void aRailOverTheLimitIsFittedToo() {
        var b = buf();
        TileCodec.write(b, new TransitMap(1, List.of(), List.of(), List.of(new Rail(Kind.RAIL, line(1234, 0.5)))));
        var back = TileCodec.read(b, "d");
        assertTrue(back.truncated());
        assertEquals(TileCodec.MAX_POINTS, back.map().rails().get(0).line().size());
    }

    /** The biggest picture the per-count caps allow, with the widest names, ids and coordinates. */
    static TransitMap worstCase() {
        String wide = "漢".repeat(TileCodec.MAX_NAME);                  // 3 bytes per character
        List<Station> st = new ArrayList<>();
        for (int i = 0; i < TileCodec.MAX_STATIONS; i++) {
            st.add(new Station(Long.MIN_VALUE + i, wide, 0xFFFFFF, new Rect(-29_999_000, -29_999_000, 29_999_000, 29_999_000), "d"));
        }
        List<Long> stops = new ArrayList<>();
        for (int i = 0; i < TileCodec.MAX_STOPS; i++) stops.add(-1L - i);          // negative: 10-byte varlongs
        List<Route> rt = new ArrayList<>();
        for (int i = 0; i < TileCodec.MAX_ROUTES; i++) {
            List<Polyline> path = new ArrayList<>();
            List<Accuracy> acc = new ArrayList<>();
            for (int k = 0; k < 4; k++) { path.add(zigzag(50)); acc.add(Accuracy.APPROXIMATE); }
            rt.add(new Route(Long.MIN_VALUE + i, wide, 0xFFFFFF, path, acc, stops));
        }
        List<Rail> ra = new ArrayList<>();
        for (int i = 0; i < TileCodec.MAX_RAILS; i++) ra.add(new Rail(Kind.RAIL, zigzag(30)));
        return new TransitMap(1, st, rt, ra);
    }

    /** Alternates between the far corners of the world: every delta needs the widest variable-length integer. */
    static Polyline zigzag(int n) {
        double[] xs = new double[n], zs = new double[n];
        for (int i = 0; i < n; i++) { xs[i] = (i % 2 == 0) ? 29_999_000.5 : -29_999_000.5; zs[i] = (i % 2 == 0) ? -29_999_000.5 : 29_999_000.5; }
        return new Polyline(xs, zs);
    }

    @Test void theWorstCaseTileNeverExceedsTheTransportLimitAndStillDecodes() {
        var msg = new BorderLinkNet.TileMessage(-32768, 32767, 0, "minecraft:overworld", new TileCodec.Tile(worstCase(), false));
        var b = buf();
        msg.write(b);
        // Forge 1.20.1 / vanilla: one clientbound custom payload, MAX_PAYLOAD_SIZE = 1 MiB; the channel header is a few dozen bytes
        assertTrue(b.writerIndex() <= TileCodec.MAX_BYTES, "encoded size " + b.writerIndex() + " must be within " + TileCodec.MAX_BYTES);
        assertTrue(b.writerIndex() + 4096 < 1_048_576, "and the whole payload stays under the vanilla 1 MiB limit with room for the channel header");
        var back = BorderLinkNet.TileMessage.read(b);
        assertTrue(back.tile().truncated(), "this picture is far over budget, so it must be flagged partial");
        assertEquals(0, b.readableBytes());
        assertFalse(back.tile().map().stations().isEmpty());
        assertTrue(back.tile().map().stations().size() <= TileCodec.MAX_STATIONS);
    }

    @Test void whatIsLeftOutForSizeIsAlwaysFlagged() {
        var b = buf();
        TileCodec.write(b, worstCase());
        var back = TileCodec.read(b, "d");
        int drawn = back.map().stations().size() + back.map().routes().size() + back.map().rails().size();
        assertTrue(drawn < TileCodec.MAX_STATIONS + TileCodec.MAX_ROUTES + TileCodec.MAX_RAILS);
        assertTrue(back.truncated());
    }
}
