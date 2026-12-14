package io.github.alexpitcher.borderlink.client;

import io.github.alexpitcher.borderlink.client.officer.OfficerPath;
import io.github.alexpitcher.borderlink.client.officer.OfficerPath.Vec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OfficerPathTest {

    private static final Vec S = new Vec(2.0, 1.6, -3.0), C = new Vec(0.5, 0.93, 1.0), H = new Vec(-0.5, 0.97, 4.0);

    private static void assertAt(Vec want, Vec got) {
        assertEquals(want.x(), got.x(), 1e-9);
        assertEquals(want.y(), got.y(), 1e-9);
        assertEquals(want.z(), got.z(), 1e-9);
    }

    @Test
    void endsAndMiddleLandExactlyWhereTheyShould() {
        assertAt(S, OfficerPath.at(0, S, C, H));
        assertAt(C, OfficerPath.at(0.5, S, C, H));   // the arc is 0 at the end of a leg
        assertAt(H, OfficerPath.at(1, S, C, H));
    }

    @Test
    void progressIsMonotoneAlongEachLegAndLiftsInTheMiddle() {
        double px = S.x(), pz = S.z();
        for (int i = 1; i <= 100; i++) {   // leg 1 moves in -x and +z
            Vec v = OfficerPath.at(i / 200.0, S, C, H);
            assertTrue(v.x() <= px + 1e-12 && v.z() >= pz - 1e-12, "leg 1 must not move backwards at step " + i);
            px = v.x();
            pz = v.z();
        }
        for (int i = 101; i <= 200; i++) { // leg 2 moves in -x and +z
            Vec v = OfficerPath.at(i / 200.0, S, C, H);
            assertTrue(v.x() <= px + 1e-12 && v.z() >= pz - 1e-12, "leg 2 must not move backwards at step " + i);
            px = v.x();
            pz = v.z();
        }
        Vec mid = OfficerPath.at(0.25, S, C, H);
        double straightY = S.y() + (C.y() - S.y()) * OfficerPath.legProgress(0.25);
        assertEquals(straightY + OfficerPath.LIFT * Math.sin(Math.PI * OfficerPath.legProgress(0.25)), mid.y(), 1e-9);
    }

    @Test
    void finiteInsideAndClampedOutside() {
        for (int i = 0; i <= 1000; i++) {
            Vec v = OfficerPath.at(i / 1000.0, S, C, H);
            assertTrue(Double.isFinite(v.x()) && Double.isFinite(v.y()) && Double.isFinite(v.z()));
        }
        assertAt(S, OfficerPath.at(-5, S, C, H));
        assertAt(H, OfficerPath.at(7, S, C, H));
        assertAt(S, OfficerPath.at(Double.NaN, S, C, H));
        assertAt(H, OfficerPath.at(Double.POSITIVE_INFINITY, S, C, H));
    }
}
