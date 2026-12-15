package io.github.alexpitcher.borderlink.net;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.*;
import io.github.alexpitcher.borderlink.core.dashboard.Reply;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.core.territory.Region;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class DashboardCodecTest {

    private static FriendlyByteBuf buf() { return new FriendlyByteBuf(Unpooled.buffer()); }

    private static Country sample(String id) {
        return new Country(id, "Sample", "Sampler", "SMP", 45, false, new EntryPolicy(EntryPolicy.Mode.AGREEMENTS, Set.of("a:uk", "a:de"), false, 14),
                0x112233, List.of("fr", "en"), new Flag(Flag.Pattern.CROSS, List.of(0xFFFFFF, 0xFF0000, 0x0000FF)));
    }

    @Test
    void everyRequestSurvivesTheWire() {
        UUID id = UUID.randomUUID();
        List<Request> all = List.of(new Request.Refresh(),
                new Request.ApplyEdits(42, List.of(new Edit.Add("a:b", "minecraft:overworld", new Rect(-5, -6, 7, 8)), new Edit.Reshape("r3", new Rect(0, 0, 9, 9)), new Edit.Remove("r9"))),
                new Request.AddCountry("borderlink:france"), new Request.RemoveCountry("borderlink:france"),
                new Request.SaveCountry("", sample("a:new")), new Request.SaveCountry("a:fr", sample("a:fr")),
                new Request.AddAdmin("a:fr", id), new Request.RemoveAdmin("a:fr", id),
                new Request.ConfigureGate(id, Direction.DEPARTURE, "a:uk", "a:uk", LaneMode.FOREIGNERS),
                new Request.ClearGateChoice(id), new Request.SetPassportsAcrossDimensions(true), new Request.SetPassportsAcrossDimensions(false), new Request.Close());
        for (Request r : all) {
            FriendlyByteBuf b = buf();
            DashboardCodec.writeRequest(b, r);
            assertEquals(r, DashboardCodec.readRequest(b));
            assertEquals(0, b.readableBytes(), "nothing left over for " + r);
        }
    }

    @Test
    void aSnapshotSurvivesTheWire() {
        var flag = new Flag(Flag.Pattern.VERTICAL, List.of(0x0055A4, 0xFFFFFF, 0xEF4135));
        UUID admin = UUID.randomUUID();
        var snap = new DashboardSnapshot(9, "minecraft:overworld", -12, 34, new Viewer(false, Set.of("a:fr")),
                List.of(new CountryInfo(new Country("a:fr", "France", "French", "FRA", 30, true, EntryPolicy.open(), 0x112233, List.of("fr", "en"), flag),
                        2, 3, 4, false, "passports", List.of(new PlayerInfo(admin, "Marie")))),
                List.of(new PresetInfo(sample("a:uk"), "datapack", true)),
                List.of(new Region("r1", "a:fr", "minecraft:overworld", new Rect(0, 0, 9, 9))),
                List.of(new EquipmentInfo(UUID.randomUUID(), "borderlink:gate", "minecraft:overworld", 1, 2, 3, Status.CROSSING, "a:fr", "a:fr", "a:uk", "a:fr",
                        Clearance.ENTRY, new GateSetting(Direction.ARRIVAL, "a:uk", "", LaneMode.ALL), true)),
                true, List.of(new PlayerInfo(admin, "Marie")), List.of(new AuditInfo(1_765_000_000_000L, "Admin", "claimed r1")), true);
        FriendlyByteBuf b = buf();
        DashboardCodec.writeSnapshot(b, snap);
        assertEquals(snap, DashboardCodec.readSnapshot(b));
        assertEquals(0, b.readableBytes());
    }

    @Test
    void aReplySurvivesTheWire() {
        FriendlyByteBuf b = buf();
        DashboardCodec.writeReply(b, Reply.fail("borderlink.dash.err.bad_size", "3x3 at 1,2"));
        assertEquals(Reply.fail("borderlink.dash.err.bad_size", "3x3 at 1,2"), DashboardCodec.readReply(b));
    }

    @Test
    void hostileCountsAreRefusedBeforeAnythingIsAllocated() {
        FriendlyByteBuf b = buf();
        b.writeByte(1); b.writeLong(0); b.writeVarInt(Integer.MAX_VALUE);
        assertThrows(IllegalArgumentException.class, () -> DashboardCodec.readRequest(b));

        FriendlyByteBuf c = buf();
        c.writeByte(1); c.writeLong(0); c.writeVarInt(65);   // one more than a batch may hold
        assertThrows(IllegalArgumentException.class, () -> DashboardCodec.readRequest(c));

        FriendlyByteBuf d = buf();
        d.writeLong(0); d.writeUtf("x"); d.writeInt(0); d.writeInt(0); d.writeBoolean(false); d.writeVarInt(-1);
        assertThrows(IllegalArgumentException.class, () -> DashboardCodec.readSnapshot(d));
    }

    @Test
    void malformedValuesAreRefused() {
        FriendlyByteBuf b = buf();
        b.writeByte(99);
        assertThrows(IllegalArgumentException.class, () -> DashboardCodec.readRequest(b));

        FriendlyByteBuf e = buf();   // an un-normalised rectangle must not reach the Rect constructor's unchecked path
        e.writeByte(1); e.writeLong(0); e.writeVarInt(1); e.writeByte(1); e.writeUtf("r1");
        e.writeInt(10); e.writeInt(0); e.writeInt(0); e.writeInt(5);
        assertThrows(IllegalArgumentException.class, () -> DashboardCodec.readRequest(e));

        FriendlyByteBuf f = buf();   // overlong strings are refused by the bounded readUtf
        f.writeByte(2); f.writeUtf("x".repeat(500), 1000);
        assertThrows(RuntimeException.class, () -> DashboardCodec.readRequest(f));
    }
}
