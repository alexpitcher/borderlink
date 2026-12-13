package io.github.alexpitcher.borderlink.block;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * Outline and collision shapes of the oriented equipment (reader, decorative reader, kiosk). Each is authored once for
 * {@code FACING=NORTH}, exactly like its model, and turned with the same rule the renderers use (the model is rotated
 * about Y by {@code -((facing.toYRot() + 180) % 360)}), so the click target always sits on the visible hardware.
 */
public final class EquipmentShapes {

    private EquipmentShapes() {}

    /** Reader pedestal: the column and scan deck, then the tilted head (extents of the reader model, see ReaderGeometry). */
    private static final VoxelShape READER_NORTH = Shapes.or(
            box(3.8, 0, 4.4, 12.2, 15.3, 14.5),
            box(1.9, 15, 3.7, 14.1, 23.6, 9.4));

    /** Kiosk: plinth, cabinet and the tilted screen head; no broad invisible pedestal box. */
    private static final VoxelShape KIOSK_NORTH = Shapes.or(
            box(2, 0, 3, 14, 1, 13),
            box(4, 0, 5, 12, 15.5, 12.3),
            box(2, 15, 5.4, 14, 25.9, 11.5));

    private static VoxelShape box(double x0, double y0, double z0, double x1, double y1, double z1) {
        return Shapes.box(x0 / 16, y0 / 16, z0 / 16, x1 / 16, y1 / 16, z1 / 16); // 1/16-block units, like Block.box (no registry needed)
    }

    /**
     * Overhead sign: the part inside its own block (the body is 30 wide, so half a block of it hangs over each neighbouring column and
     * is purely visual, like a banner: Minecraft can only target the block a ray passes through) plus the rods up to the ceiling.
     */
    private static final VoxelShape OVERHEAD_NORTH = Shapes.or(
            box(0, 2.2, 7.3, 16, 14, 9.15),
            box(3.6, 14, 7.9, 4.4, 16, 8.4),
            box(11.6, 14, 7.9, 12.4, 16, 8.4));

    private static final Map<Direction, VoxelShape> OVERHEAD = turnAll(OVERHEAD_NORTH);
    /** The one-column panel (14 wide) lies wholly inside its own block. */
    private static final Map<Direction, VoxelShape> OVERHEAD_1 = turnAll(Shapes.or(
            box(1, 2.2, 7.3, 15, 14, 9.15),
            box(3.6, 14, 7.9, 4.4, 16, 8.4),
            box(11.6, 14, 7.9, 12.4, 16, 8.4)));

    public static VoxelShape overhead(Direction facing) { return OVERHEAD.get(facing); }

    /** The overhead sign's shape for a panel of {@code span} columns; wider panels hang over neighbours (visual only), so the in-block part is the same. */
    public static VoxelShape overhead(Direction facing, int span) { return span == 1 ? OVERHEAD_1.get(facing) : OVERHEAD.get(facing); }

    private static final Map<Direction, VoxelShape> READER = turnAll(READER_NORTH);
    private static final Map<Direction, VoxelShape> KIOSK = turnAll(KIOSK_NORTH);

    public static VoxelShape reader(Direction facing) { return READER.get(facing); }

    public static VoxelShape kiosk(Direction facing) { return KIOSK.get(facing); }

    /** The north-authored reader shape (for tests). */
    public static VoxelShape readerNorth() { return READER_NORTH; }

    /**
     * The booth console, authored for FACING=NORTH with the lane on the west side (x = 0): a tall housing at the back, the lower body under the scan
     * deck and the thin display head, all against the lane-facing edge (see scripts/author/booth.py). The east-side lane mirrors it.
     */
    private static final VoxelShape BOOTH_NORTH_LEFT = Shapes.or(
            box(0, 0, 0.8, 12.4, 24, 4.8),
            box(0, 0, 4.8, 11, 15.3, 14.6),
            box(0, 15, 4.8, 12.2, 23.6, 9.4));
    private static final VoxelShape BOOTH_NORTH_RIGHT = mirrorX(BOOTH_NORTH_LEFT);
    private static final Map<Direction, VoxelShape> BOOTH_LEFT = turnAll(BOOTH_NORTH_LEFT);
    private static final Map<Direction, VoxelShape> BOOTH_RIGHT = turnAll(BOOTH_NORTH_RIGHT);

    /** The booth console's shape; {@code doorsLeft} says the lane is on the reader's left (west for NORTH). */
    public static VoxelShape readerBooth(Direction facing, boolean doorsLeft) { return (doorsLeft ? BOOTH_LEFT : BOOTH_RIGHT).get(facing); }

    public static VoxelShape readerBoothNorth(boolean doorsLeft) { return doorsLeft ? BOOTH_NORTH_LEFT : BOOTH_NORTH_RIGHT; }

    private static VoxelShape mirrorX(VoxelShape s) {
        VoxelShape out = Shapes.empty();
        for (AABB b : s.toAabbs()) out = Shapes.or(out, Shapes.box(1 - b.maxX, b.minY, b.minZ, 1 - b.minX, b.maxY, b.maxZ));
        return out.optimize();
    }

    private static Map<Direction, VoxelShape> turnAll(VoxelShape north) {
        Map<Direction, VoxelShape> m = new EnumMap<>(Direction.class);
        for (Direction d : Direction.Plane.HORIZONTAL) m.put(d, turn(north, d));
        return m;
    }

    /** {@code north} (authored for FACING=NORTH) turned to face {@code facing}. */
    public static VoxelShape turn(VoxelShape north, Direction facing) {
        int quarters = switch (facing) { // quarter turns of the renderer's Y rotation: NORTH 0, WEST +90, SOUTH 180, EAST -90
            case WEST -> 1;
            case SOUTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
        VoxelShape out = Shapes.empty();
        for (AABB b : north.toAabbs()) {
            double x0 = b.minX - 0.5, x1 = b.maxX - 0.5, z0 = b.minZ - 0.5, z1 = b.maxZ - 0.5;
            for (int i = 0; i < quarters; i++) { // YP +90 about the block centre: x' = z, z' = -x
                double nx0 = z0, nx1 = z1, nz0 = -x1, nz1 = -x0;
                x0 = nx0; x1 = nx1; z0 = nz0; z1 = nz1;
            }
            out = Shapes.or(out, Shapes.box(x0 + 0.5, b.minY, z0 + 0.5, x1 + 0.5, b.maxY, z1 + 0.5));
        }
        return out.optimize();
    }
}
