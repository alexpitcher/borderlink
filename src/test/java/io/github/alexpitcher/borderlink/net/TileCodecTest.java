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
}
