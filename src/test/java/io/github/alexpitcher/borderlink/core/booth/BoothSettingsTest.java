package io.github.alexpitcher.borderlink.core.booth;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.net.DashboardCodec;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

/** A booth's administrator settings: what is accepted, what an inspection length does to the timings, and that they cross the wire intact. */
class BoothSettingsTest {

    @Test
    void validSettingsPassAndEveryFieldIsChecked() {
        assertNull(BoothSettings.DEFAULT.problem());
        assertNull(new BoothSettings("b2", "Arrivals", false, 8, BoothSettings.APPEARANCES - 1).problem());
        assertEquals("B2", new BoothSettings("b2", "", true, 0, 0).cleanLabel());
        assertNotNull(new BoothSettings("ABCD", "", true, 0, 0).problem(), "a booth number is at most three characters");
        assertNotNull(new BoothSettings("A-1", "", true, 0, 0).problem());
        assertNotNull(new BoothSettings("", "x".repeat(BoothSettings.MAX_TITLE + 1), true, 0, 0).problem());
        assertNotNull(new BoothSettings("", "bad\ntitle", true, 0, 0).problem(), "no control characters on a sign");
        assertNotNull(new BoothSettings("", "", true, BoothSettings.MAX_INSPECT_SECONDS + 1, 0).problem());
        assertNotNull(new BoothSettings("", "", true, -1, 0).problem());
        assertNotNull(new BoothSettings("", "", true, 0, BoothSettings.APPEARANCES).problem());
        for (int s : BoothSettings.INSPECT_CHOICES) assertNull(new BoothSettings("", "", true, s, 0).problem(), "every choice the screen offers is valid: " + s);
    }

    @Test
    void anInspectionLengthReplacesOnlyTheInspection() {
        BoothTimings server = BoothTimings.defaults();
        assertSame(server, BoothSettings.DEFAULT.timings(server), "0 keeps the server's default");
        BoothTimings t = new BoothSettings("", "", true, 5, 0).timings(server);
        assertEquals(100, t.inspectTicks());
        assertEquals(server.handoverTicks(), t.handoverTicks());
        assertEquals(server.stampTicks(), t.stampTicks());
        assertEquals(server.giveBackTicks(), t.giveBackTicks());
    }

    @Test
    void aBoothRequestRoundTripsWithAndWithoutTheGateSetup() {
        UUID id = UUID.randomUUID();
        BoothSettings s = new BoothSettings("7", "Contrôle", false, 12, 3);
        for (Request.ConfigureGate gate : new Request.ConfigureGate[]{null, new Request.ConfigureGate(id, Direction.ARRIVAL, "a:uk", "", LaneMode.NATIONALS)}) {
            FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
            DashboardCodec.writeRequest(b, new Request.ConfigureBooth(id, gate, s));
            assertEquals(new Request.ConfigureBooth(id, gate, s), DashboardCodec.readRequest(b));
        }
    }
}
