package io.github.alexpitcher.borderlink;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.block.EquipmentShapes;
import io.github.alexpitcher.borderlink.client.KioskGeometry;
import io.github.alexpitcher.borderlink.client.ReaderGeometry;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The reader, decorative reader and kiosk hit/collision shapes turn with FACING exactly as the renderer turns the model,
 * contain the scan pad / screen / head they must be clickable on, and do not stick out past the visible hardware.
 */
class EquipmentShapesTest {

    private static JsonArray elements(String model) throws Exception {
        try (var in = EquipmentShapesTest.class.getResourceAsStream("/assets/borderlink/models/block/" + model + ".json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("elements");
        }
    }

    /** The renderer's turn: rotate about the block centre by -((yRot + 180) % 360) degrees about Y (YP: x' = x cos + z sin, z' = -x sin + z cos). */
    private static Vec3 turned(Vec3 northPoint, Direction facing) {
        double a = Math.toRadians(-((facing.toYRot() + 180) % 360));
        double x = northPoint.x - 0.5, z = northPoint.z - 0.5;
        return new Vec3(x * Math.cos(a) + z * Math.sin(a) + 0.5, northPoint.y, -x * Math.sin(a) + z * Math.cos(a) + 0.5);
    }

    private static Vec3 point(double x, double y, double z, Direction facing) {
        return turned(new Vec3(x / 16, y / 16, z / 16), facing);
    }

    private static boolean contains(VoxelShape s, Vec3 p) {
        for (AABB b : s.toAabbs()) if (b.inflate(1e-6).contains(p)) return true;
        return false;
    }

    private static VoxelShape shape(String which, Direction d) {
        return which.equals("kiosk") ? EquipmentShapes.kiosk(d) : EquipmentShapes.reader(d);
    }

    @Test
    void readerShapeFollowsFacingAndCoversPadAndHead() {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            VoxelShape s = EquipmentShapes.reader(d);
            // the scan pad (centre, just above the deck) and the middle of the tilted glass are clickable
            assertTrue(contains(s, point(8, 15.1, (ReaderGeometry.DECK_Z0 + ReaderGeometry.DECK_Z1) / 2, d)), "pad " + d);
            double tilt = Math.toRadians(ReaderGeometry.TILT);
            double dy = (ReaderGeometry.GLASS_Y0 + ReaderGeometry.GLASS_Y1) / 2 - ReaderGeometry.PIVOT_Y, dz = ReaderGeometry.GLASS_Z - ReaderGeometry.PIVOT_Z;
            double gy = ReaderGeometry.PIVOT_Y + dy * Math.cos(tilt) - dz * Math.sin(tilt);
            double gz = ReaderGeometry.PIVOT_Z + dy * Math.sin(tilt) + dz * Math.cos(tilt);
            assertTrue(contains(s, point(8, gy, gz - 0.2, d)), "glass centre " + d);
        }
    }

    @Test
    void shapesAreDistinctPerFacingAndTurnByQuarters() {
        var north = EquipmentShapes.reader(Direction.NORTH).bounds();
        var south = EquipmentShapes.reader(Direction.SOUTH).bounds();
        var east = EquipmentShapes.reader(Direction.EAST).bounds();
        var west = EquipmentShapes.reader(Direction.WEST).bounds();
        assertEquals(north.minZ, 1 - south.maxZ, 1e-9);           // 180 degrees mirrors depth about the centre
        assertEquals(north.maxZ, 1 - south.minZ, 1e-9);
        assertEquals(north.maxZ - north.minZ, east.maxX - east.minX, 1e-9); // 90 degrees swaps the footprint axes
        assertEquals(north.maxZ - north.minZ, west.maxX - west.minX, 1e-9);
        assertFalse(north.equals(south) && north.equals(east), "asymmetric shape must differ per facing");
        assertEquals(east.minX, 1 - west.maxX, 1e-9);
    }

    @Test
    void shapesStayInsideTheVisibleHardware() throws Exception {
        // every shape box lies within the model extents (tilted head included) of its own facing, plus a small margin; kiosk has no broad box
        for (String which : new String[] {"reader", "kiosk"}) {
            String model = which.equals("kiosk") ? "passport_kiosk" : "gate_reader";
            double pivY = which.equals("kiosk") ? KioskGeometry.PIVOT_Y : ReaderGeometry.PIVOT_Y;
            double pivZ = which.equals("kiosk") ? KioskGeometry.PIVOT_Z : ReaderGeometry.PIVOT_Z;
            double tilt = Math.toRadians(which.equals("kiosk") ? KioskGeometry.TILT : ReaderGeometry.TILT);
            double[] mn = {99, 99, 99}, mx = {-99, -99, -99};
            for (JsonElement el : elements(model)) {
                JsonObject e = el.getAsJsonObject();
                JsonArray f = e.getAsJsonArray("from"), t = e.getAsJsonArray("to");
                boolean rot = e.has("rotation");
                for (int i = 0; i < 8; i++) {
                    double x = (i & 1) == 0 ? f.get(0).getAsDouble() : t.get(0).getAsDouble();
                    double y = (i & 2) == 0 ? f.get(1).getAsDouble() : t.get(1).getAsDouble();
                    double z = (i & 4) == 0 ? f.get(2).getAsDouble() : t.get(2).getAsDouble();
                    if (rot) {
                        double dy = y - pivY, dz = z - pivZ;
                        y = pivY + dy * Math.cos(tilt) - dz * Math.sin(tilt);
                        z = pivZ + dy * Math.sin(tilt) + dz * Math.cos(tilt);
                    }
                    double[] p = {x, y, z};
                    for (int k = 0; k < 3; k++) { mn[k] = Math.min(mn[k], p[k]); mx[k] = Math.max(mx[k], p[k]); }
                }
            }
            for (Direction d : Direction.Plane.HORIZONTAL) {
                AABB b = shape(which, d).bounds();
                Vec3 a = point(mn[0], mn[1], mn[2], d), c = point(mx[0], mx[1], mx[2], d);
                double minX = Math.min(a.x, c.x) * 16, maxX = Math.max(a.x, c.x) * 16, minZ = Math.min(a.z, c.z) * 16, maxZ = Math.max(a.z, c.z) * 16;
                double m = 0.8;
                assertTrue(b.minX * 16 >= minX - m && b.maxX * 16 <= maxX + m, which + " x " + d);
                assertTrue(b.minZ * 16 >= minZ - m && b.maxZ * 16 <= maxZ + m, which + " z " + d);
                assertTrue(b.maxY * 16 <= mx[1] + m, which + " y " + d);
            }
        }
    }

    @Test
    void kioskShapeIsSlimmerThanAFullBlockAndCoversItsScreen() {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            VoxelShape s = EquipmentShapes.kiosk(d);
            double volume = 0;
            for (AABB b : s.toAabbs()) volume += (b.maxX - b.minX) * (b.maxY - b.minY) * (b.maxZ - b.minZ);
            assertTrue(volume < 0.45 * 26.0 / 16, "kiosk collision volume " + volume + " must be well below the old 14x26x14 box");
            double tilt = Math.toRadians(KioskGeometry.TILT);
            double dy = (KioskGeometry.SCREEN_Y0 + KioskGeometry.SCREEN_Y1) / 2 - KioskGeometry.PIVOT_Y, dz = KioskGeometry.SCREEN_Z - KioskGeometry.PIVOT_Z;
            double gy = KioskGeometry.PIVOT_Y + dy * Math.cos(tilt) - dz * Math.sin(tilt);
            double gz = KioskGeometry.PIVOT_Z + dy * Math.sin(tilt) + dz * Math.cos(tilt);
            assertTrue(contains(s, point(8, gy, gz - 0.2, d)), "screen " + d);
            assertTrue(contains(s, point(8, 5, 8, d)), "cabinet " + d);
            assertFalse(contains(s, point(2.5, 10, 4, d)), "corner beside the cabinet is open " + d);
        }
    }

    @Test
    void overheadShapeFollowsFacingStaysInItsBlockAndHasRods() {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            VoxelShape s = EquipmentShapes.overhead(d);
            AABB b = s.bounds();
            assertTrue(b.minX >= 0 && b.maxX <= 1 && b.minZ >= 0 && b.maxZ <= 1, "inside its own block " + d);
            assertTrue(b.minY * 16 >= 2.19 && b.maxY == 1.0, "underside 2.2 units up, rods reach the ceiling " + d);
            assertTrue(contains(s, point(8, 8, 8.2, d)), "body centre " + d);
            assertTrue(contains(s, point(4, 15, 8.1, d)) && contains(s, point(12, 15, 8.1, d)), "both rods " + d);
            assertFalse(contains(s, point(8, 15, 8.1, d)), "no solid between the rods " + d);
        }
        // the screen side faces the approach: thin in depth, 16 wide laterally (north: wide in x)
        AABB n = EquipmentShapes.overhead(Direction.NORTH).bounds(), e = EquipmentShapes.overhead(Direction.EAST).bounds();
        assertEquals(1.0, n.maxX - n.minX, 1e-9);
        assertEquals(1.0, e.maxZ - e.minZ, 1e-9);
        assertTrue(n.maxZ - n.minZ < 0.2 && e.maxX - e.minX < 0.2);
    }
}
