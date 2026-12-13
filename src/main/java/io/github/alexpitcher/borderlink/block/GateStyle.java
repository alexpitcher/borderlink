package io.github.alexpitcher.borderlink.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * The physical build of a gate door cell. Every style is driven by the same {@link DoorPhase} and the same controller; the
 * style only decides what the cell looks like and which end-state collision matches it. Boxes are {@code {x0, z0, x1, z1}} in
 * 1/16 block for {@code FACING=NORTH}; they are rotated clockwise per facing exactly as the blockstate rotates the model, and
 * mirrored in the Blockbench source ({@code scripts/author/gate_variants.py}).
 *
 * <p>Closed (and while moving) every style is one 2 px bar across the whole cell, so cells of a lane are always contiguous.
 * Open, only the housings collide. A {@link #WIDE} cell has a housing on its outer side only: two cells together leave one
 * opening with no pier between them.
 */
public enum GateStyle {
    STANDARD("gate", 1.0, 15.0, new double[][]{{0, 2.5, 2, 15}}, new double[][]{{14, 2.5, 16, 15}}),
    COMPACT("gate_compact", 0.75, 15.25, new double[][]{{0, 4, 1.5, 15}}, new double[][]{{14.5, 4, 16, 15}}),
    PREMIUM("gate_premium", 1.2, 14.8, new double[][]{{0, 2, 2.4, 15.4}}, new double[][]{{13.6, 2, 16, 15.4}}),
    /** The integrated e-gate booth: a slim steel pier with a graphite cap and a status slit on its fronts; placed by the assembly item. */
    BOOTH("gate_booth", 1.0, 15.0, new double[][]{{0, 0.8, 2, 15.2}}, new double[][]{{14, 0.8, 16, 15.2}}),
    WIDE("gate_wide", 1.0, 15.0, new double[][]{{0, 2.5, 3.4, 15}}, new double[][]{{12.6, 2.5, 16, 15}});

    /** The leaf line: every style's glass closes on z = 8 (collision bar 7..9). */
    public static final double LEAF_Z = 8;
    /** Bi-fold joint of the wide gate's two-panel leaf, in cell coordinates. */
    public static final double WIDE_JOINT_X = 8;
    public static final double HEIGHT = 24;

    private static final double[][] BAR = {{0, 7, 16, 9}};

    private final String modelPrefix;
    private final double hingeLeftX, hingeRightX;
    private final double[][] leftHousing, rightHousing;
    private final VoxelShape[][] open = new VoxelShape[3][4];   // [part][facing 2D]
    private final VoxelShape[][] outline = new VoxelShape[3][4];
    private static final VoxelShape[] CLOSED = rotations(BAR);

    GateStyle(String modelPrefix, double hingeLeftX, double hingeRightX, double[][] left, double[][] right) {
        this.modelPrefix = modelPrefix;
        this.hingeLeftX = hingeLeftX;
        this.hingeRightX = hingeRightX;
        this.leftHousing = left;
        this.rightHousing = right;
    }

    /** Hinge x of the left (west, for NORTH) / right leaf, in 1/16 block, for the renderer. */
    public double hingeLeftX() { return hingeLeftX; }

    public double hingeRightX() { return hingeRightX; }

    public boolean paired() { return this == WIDE; }

    public String modelPrefix() { return modelPrefix; }

    /** The housing boxes that remain solid when the doors are open, for a cell of the given part. */
    public double[][] housings(DoorPart part) {
        if (part == DoorPart.LEFT) return leftHousing;
        if (part == DoorPart.RIGHT) return rightHousing;
        double[][] both = new double[leftHousing.length + rightHousing.length][];
        System.arraycopy(leftHousing, 0, both, 0, leftHousing.length);
        System.arraycopy(rightHousing, 0, both, leftHousing.length, rightHousing.length);
        return both;
    }

    public VoxelShape closedShape(Direction facing) {
        return CLOSED[facing.get2DDataValue()];
    }

    public VoxelShape openShape(DoorPart part, Direction facing) {
        return cached(open, part, facing, housings(part), false);
    }

    /** Selection outline: the leaf line plus the housings, so an open door can still be targeted and broken. */
    public VoxelShape outline(DoorPart part, Direction facing) {
        return cached(outline, part, facing, housings(part), true);
    }

    private static VoxelShape cached(VoxelShape[][] cache, DoorPart part, Direction facing, double[][] boxes, boolean withBar) {
        int p = part.ordinal(), f = facing.get2DDataValue();
        VoxelShape s = cache[p][f];
        if (s == null) {
            double[][] all = boxes;
            if (withBar) {
                all = new double[boxes.length + 1][];
                all[0] = BAR[0];
                System.arraycopy(boxes, 0, all, 1, boxes.length);
            }
            cache[p][f] = s = rotations(all)[f];
        }
        return s;
    }

    /** Collision for a phase, exposed so tests assert it per style, part and facing. */
    public VoxelShape collision(DoorPart part, Direction facing, boolean passable) {
        return passable ? openShape(part, facing) : closedShape(facing);
    }

    /** The clear opening of one cell in 1/16 block when open (unobstructed lateral width, for a lone cell). */
    public double clearWidth(DoorPart part) {
        double left = 0, right = 16;
        for (double[] b : leftHousing) left = Math.max(left, b[2]);
        for (double[] b : rightHousing) right = Math.min(right, b[0]);
        if (part == DoorPart.LEFT) right = 16;
        if (part == DoorPart.RIGHT) left = 0;
        return right - left;
    }

    /**
     * Where the restrained national accent stripe sits on the housing ({@code x0, x1, y0, y1, zFront, zBack}, left housing, in
     * 1/16 block; mirrored for the right). It is a flat, unlit colour on a graphite rib, never one of the status lamps.
     */
    public double[] accentStripe() {
        return switch (this) {
            case STANDARD -> new double[]{0.4, 1.6, 4, 18, 15.02, 2.48};
            case COMPACT -> new double[]{0.35, 1.15, 15, 20, 15.02, 3.98};
            case PREMIUM -> new double[]{0.7, 1.7, 5, 19, 15.62, 1.78};
            case WIDE -> new double[]{0.6, 2.0, 4, 18, 15.02, 2.48};
            case BOOTH -> new double[]{0.4, 1.6, 4, 10.5, 15.22, 0.78};
        };
    }

    /** Models the client renderer bakes as additional models for this style (leaves, indicators). */
    public List<String> rendererModels() {
        return switch (this) {
            case WIDE -> List.of("gate_wide_leaf_l_a", "gate_wide_leaf_l_b", "gate_wide_leaf_r_a", "gate_wide_leaf_r_b",
                    "gate_wide_l_indicator_open", "gate_wide_l_indicator_closed", "gate_wide_l_indicator_moving",
                    "gate_wide_r_indicator_open", "gate_wide_r_indicator_closed", "gate_wide_r_indicator_moving");
            case BOOTH -> List.of("gate_booth_leaf_l", "gate_booth_leaf_r");   // its status LED is drawn by the renderer (GateLed), not a baked model
            case STANDARD -> List.of("gate_leaf_l", "gate_leaf_r", "gate_indicator_open", "gate_indicator_closed", "gate_indicator_moving");
            default -> List.of(modelPrefix + "_leaf_l", modelPrefix + "_leaf_r", modelPrefix + "_indicator_open", modelPrefix + "_indicator_closed",
                    modelPrefix + "_indicator_moving");
        };
    }

    /** Rotate boxes authored for NORTH clockwise to each facing; index = {@link Direction#get2DDataValue} (S, W, N, E). */
    static VoxelShape[] rotations(double[][] boxes) {
        VoxelShape[] out = new VoxelShape[4];
        Direction[] order = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
        for (int i = 0; i < 4; i++) {
            int quarterTurns = switch (order[i]) { case NORTH -> 0; case EAST -> 1; case SOUTH -> 2; default -> 3; };
            VoxelShape shape = Shapes.empty();
            for (double[] b : boxes) {
                double x0 = b[0], z0 = b[1], x1 = b[2], z1 = b[3];
                for (int q = 0; q < quarterTurns; q++) { // (x,z) -> (16-z, x)
                    double nx0 = 16 - z1, nx1 = 16 - z0, nz0 = x0, nz1 = x1;
                    x0 = nx0; x1 = nx1; z0 = nz0; z1 = nz1;
                }
                shape = Shapes.or(shape, Block.box(x0, 0, z0, x1, HEIGHT, z1));
            }
            out[order[i].get2DDataValue()] = shape;
        }
        return out;
    }
}
