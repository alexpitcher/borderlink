package io.github.alexpitcher.borderlink.net;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.*;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.PassportStatus;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class BmsCodecTest {

    static FriendlyByteBuf buf() { return new FriendlyByteBuf(Unpooled.buffer()); }

    static BorderEvent event(boolean legacy) {
        return new BorderEvent(UUID.randomUUID(), legacy ? null : UUID.randomUUID(), "j1", Clearance.DEPARTURE, Outcome.ABANDONED, "did_not_exit", UUID.randomUUID(), "Ünïcode",
                legacy ? null : UUID.randomUUID(), "FRA-1", "x:fr", "x:fr", "cp", "Gare du Nord", legacy ? null : UUID.randomUUID(), "x:fr", "x:uk",
                legacy ? BorderEvent.UNKNOWN_TIME : 1_700_000_000_000L, legacy).withDecision(legacy ? 0 : 7, legacy ? "" : "visa_free:group:union", legacy ? null : UUID.randomUUID(), legacy ? 0 : 1_700_999_000_000L);
    }

    static BmsRequest roundTrip(BmsRequest r) { var b = buf(); BmsCodec.writeRequest(b, r); var back = BmsCodec.readRequest(b); assertEquals(0, b.readableBytes(), "no trailing bytes"); return back; }

    static BmsResponse roundTrip(BmsResponse r) { var b = buf(); BmsCodec.writeResponse(b, r); var back = BmsCodec.readResponse(b); assertEquals(0, b.readableBytes()); return back; }

    @Test void everyRequestSurvivesTheWire() {
        var q = EventQuery.all(40, 25).withOutcomes(Set.of(Outcome.REFUSED, Outcome.ABANDONED)).withClearance(Clearance.ENTRY).withTime(5, 9)
                .withCountry("x:fr").withPlayer("ali").withPassport("FRA").withCheckpoint("Gare");
        UUID id = UUID.randomUUID();
        for (BmsRequest r : List.of(new BmsRequest.Overview(), new BmsRequest.Events(q), new BmsRequest.Visitors(EventQuery.all(0, 10)), new BmsRequest.Profiles("al", 3, 7),
                new BmsRequest.Profile(id), new BmsRequest.Checkpoints(100), new BmsRequest.FacilityOps(id, BmsState.Ops.MAINTENANCE), new BmsRequest.FacilityReset(id), new BmsRequest.Passports("x", 2, 0, 50), new BmsRequest.Revoke(id, "lost"), new BmsRequest.Checkpoints(),
                new BmsRequest.SetOps(id, BmsState.Ops.MAINTENANCE), new BmsRequest.Reset(id), new BmsRequest.Audit(5, 5), new BmsRequest.Export(q, 200),
                new BmsRequest.GetNotifications(), new BmsRequest.SetNotifications(Set.of(BmsState.NotifyKind.REFUSAL, BmsState.NotifyKind.GATE_STATE)),
                new BmsRequest.SetNotifications(Set.of()), new BmsRequest.Close(),
                new BmsRequest.Authorizations("al", 2, 10, 50), new BmsRequest.RevokeAuthorization(id, "fraud"), new BmsRequest.Alerts(0, 25))) {
            assertEquals(r, roundTrip(r));
        }
    }

    @Test void everyResponseSurvivesTheWire() {
        UUID id = UUID.randomUUID();
        var names = Map.of("x:fr", "France");
        var stats = new Stats(List.of(new Stats.Period(1, 1, 2, 3, 4, 5, 6, 7)), List.of(new Stats.Day(86_400_000L, 1, 2, 3)), 2, 9);
        for (BmsResponse r : List.of(
                new BmsResponse.Overview(new BmsResponse.Viewer(false, Set.of("x:fr")), 1_800_000_000_000L, stats, 1, 2, 3, 4, 5, 6, names),
                new BmsResponse.Events(new Page<>(List.of(event(false), event(true)), 77, 50), names),
                new BmsResponse.Visitors(new Page<>(List.of(event(false)), 1, 0), names),
                new BmsResponse.People(new Page<>(List.of(new BmsResponse.PersonRow(id, "Al", 3, 1, 99L)), 1, 0)),
                new BmsResponse.Passports(new Page<>(List.of(new BmsResponse.PassportRow(id, "FRA-1", id, "Al", "x:fr", PassportStatus.REVOKED, -3, "lost")), 1, 0), names),
                new BmsResponse.ProfileDetail(id, "Al", 1, 2, 3, 4, List.of(new BmsResponse.PassportRow(id, "S", id, "Al", "x:fr", PassportStatus.ACTIVE, 12, "")), List.of(event(false)), List.of(new BmsResponse.AuthRow(id, io.github.alexpitcher.borderlink.core.immigration.AuthKind.ETA, "x:fr", "x:uk", id, "Al", io.github.alexpitcher.borderlink.core.immigration.Authorization.Status.REVOKED, 1, 1, 5L, 99L, 30, "Op", "fraud")), List.of(new BmsResponse.AlertRow(id, "Al", "x:fr", 5L, 9L, "visa_free:group:union")), names),
                new BmsResponse.Authorizations(new Page<>(List.of(new BmsResponse.AuthRow(id, io.github.alexpitcher.borderlink.core.immigration.AuthKind.ETA, "x:fr", "x:uk", id, "Al", io.github.alexpitcher.borderlink.core.immigration.Authorization.Status.REVOKED, 1, 1, 5L, 99L, 30, "Op", "fraud")), 1, 0), names),
                new BmsResponse.Alerts(new Page<>(List.of(new BmsResponse.AlertRow(id, "Al", "x:fr", 5L, 9L, "visa_free:group:union")), 1, 0), names),
                new BmsResponse.Gates(List.of(new BmsResponse.GateRow(id, "Gate", "minecraft:overworld", 1, 2, 3, "x:fr", "x:fr", "x:uk", Clearance.DEPARTURE, BmsState.Ops.CLOSED, "Op", 5L, "UNLOADED", true, 1, 2, 3, id, "North Terminal", 4)), true, names, 120, 50),
                new BmsResponse.AuditPage(new Page<>(List.of(new BmsResponse.AuditRow(5L, "Op", "did a thing")), 1, 0)),
                new BmsResponse.ExportChunk("a,b\r\n", 200, 500, false, true),
                new BmsResponse.Notifications(Set.of(BmsState.NotifyKind.INTERRUPTED)),
                BmsResponse.Ack.ok("borderlink.bms.ok.reset", "Gate"), BmsResponse.Ack.fail("borderlink.bms.err.unauthorized"))) {
            assertEquals(r, roundTrip(r));
        }
    }

    @Test void hostileInputIsRejectedBeforeAnythingIsAllocated() {
        var b = buf(); b.writeByte(1); b.writeByte(0xFF); b.writeByte(0); b.writeLong(-1); b.writeLong(-1);
        for (int i = 0; i < 4; i++) b.writeUtf("");
        b.writeVarInt(0); b.writeVarInt(10);
        assertNotNull(BmsCodec.readRequest(b), "unknown outcome bits are ignored, not fatal");

        var bad = buf(); bad.writeByte(99);
        assertThrows(IllegalArgumentException.class, () -> BmsCodec.readRequest(bad));
        var hugeList = buf(); hugeList.writeByte(1); hugeList.writeVarInt(Integer.MAX_VALUE);   // an events page claiming 2 billion rows
        assertThrows(RuntimeException.class, () -> BmsCodec.readResponse(hugeList));
        var rows = buf(); rows.writeByte(1); rows.writeVarInt(5); rows.writeVarInt(0); rows.writeVarInt(100_000);
        assertThrows(IllegalArgumentException.class, () -> BmsCodec.readResponse(rows));
        var badEnum = buf(); badEnum.writeByte(8); badEnum.writeUUID(UUID.randomUUID()); badEnum.writeVarInt(42);
        assertThrows(IllegalArgumentException.class, () -> BmsCodec.readRequest(badEnum));
        var longText = buf(); longText.writeByte(3); longText.writeUtf("x".repeat(1000), 5000);
        assertThrows(RuntimeException.class, () -> BmsCodec.readRequest(longText), "a string over its bound is refused");
    }

    @Test void aRequestWindowIsClampedByTheQueryItself() {
        var b = buf(); BmsCodec.writeRequest(b, new BmsRequest.Events(EventQuery.all(-5, 999_999)));
        var back = (BmsRequest.Events) BmsCodec.readRequest(b);
        assertEquals(0, back.query().offset());
        assertEquals(EventQuery.MAX_LIMIT, back.query().limit());
    }
}
