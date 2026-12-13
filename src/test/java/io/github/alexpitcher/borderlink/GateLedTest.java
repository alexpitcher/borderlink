package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.block.EquipmentShapes;
import io.github.alexpitcher.borderlink.block.GateLed;
import io.github.alexpitcher.borderlink.client.ReaderGeometry;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The booth's status LED colours and the lane-edge console shape. */
class GateLedTest {
    @Test
    void doorPhaseGivesGreenAmberRedWhenNothingElseApplies() {
        assertEquals(GateLed.GREEN, GateLed.colour(GateLed.AUTO, DoorPhase.OPEN).rgb());
        assertEquals(GateLed.RED, GateLed.colour(GateLed.AUTO, DoorPhase.CLOSED).rgb());
        assertEquals(GateLed.AMBER, GateLed.colour(GateLed.AUTO, DoorPhase.OPENING).rgb());
        assertEquals(GateLed.AMBER, GateLed.colour(GateLed.AUTO, DoorPhase.CLOSING).rgb());
        assertFalse(GateLed.colour(GateLed.AUTO, DoorPhase.OPEN).pulse());
    }

    @Test
    void passportCheckPulsesAmberWhateverTheDoorDoes() {
        assertEquals(GateLed.PROCESSING, GateLed.mode("borderlink.status.checking", "CHECKING"));
        for (DoorPhase p : DoorPhase.values()) {
            var c = GateLed.colour(GateLed.PROCESSING, p);
            assertEquals(GateLed.AMBER, c.rgb());
            assertTrue(c.pulse());
        }
    }

    @Test
    void refusalsAndUnavailabilityAreRedBusyIsAmber() {
        assertEquals(GateLed.REFUSED, GateLed.mode("borderlink.denial.expired", "IDLE"));
        assertEquals(GateLed.REFUSED, GateLed.mode("borderlink.status.out_of_service", "OUT_OF_SERVICE"));
        assertEquals(GateLed.REFUSED, GateLed.mode("borderlink.status.ready", "EMERGENCY"));
        assertEquals(GateLed.BUSY, GateLed.mode("borderlink.status.one_at_a_time", "IDLE"));
        assertEquals(GateLed.AUTO, GateLed.mode("borderlink.status.ready", "IDLE"));
        assertEquals(GateLed.RED, GateLed.colour(GateLed.REFUSED, DoorPhase.OPEN).rgb());
        assertEquals(GateLed.AMBER, GateLed.colour(GateLed.BUSY, DoorPhase.CLOSED).rgb());
    }

    @Test
    void pulseStaysGentle() {
        for (long t = 0; t < 4000; t += 37) {
            float k = GateLed.pulse(t);
            assertTrue(k >= 0.44F && k <= 1.0F, "pulse " + k);
        }
    }

    @Test
    void boothConsoleSitsOnTheLaneEdgeAndMirrors() {
        var left = EquipmentShapes.readerBoothNorth(true).bounds();
        var right = EquipmentShapes.readerBoothNorth(false).bounds();
        assertEquals(0.0, left.minX, 1e-9, "flush with the lane edge");
        assertEquals(1.0, right.maxX, 1e-9, "mirrored: the lane is on the other side");
        assertEquals(left.maxX - left.minX, right.maxX - right.minX, 1e-9);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            var s = EquipmentShapes.readerBooth(d, true).bounds();
            assertTrue(s.minX >= 0 && s.maxX <= 1 && s.minZ >= 0 && s.maxZ <= 1, "inside its own block " + d);
        }
        // the shifted display and deck still sit inside the shape
        assertTrue(ReaderGeometry.BOOTH_DX < 0 && ReaderGeometry.GLASS_X0 + ReaderGeometry.BOOTH_DX >= 0, "the display stays inside the block");
    }
}
