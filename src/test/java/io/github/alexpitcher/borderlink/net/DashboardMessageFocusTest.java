package io.github.alexpitcher.borderlink.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The gate-reader shortcut rides on the dashboard OPEN message: the focus position must survive the wire. */
class DashboardMessageFocusTest {

    @Test
    void focusRoundTrips() {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        new DashboardMessage(DashboardMessage.Kind.OPEN, Optional.empty(), Optional.empty(), Optional.of(new BlockPos(-100, 63, -176))).write(b);
        DashboardMessage m = DashboardMessage.read(b);
        assertEquals(Optional.of(new BlockPos(-100, 63, -176)), m.focus());
        assertEquals(DashboardMessage.Kind.OPEN, m.kind());
    }

    @Test
    void noFocusRoundTrips() {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        new DashboardMessage(DashboardMessage.Kind.CLOSE, Optional.empty(), Optional.empty()).write(b);
        assertEquals(Optional.empty(), DashboardMessage.read(b).focus());
    }
}
