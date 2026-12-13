package io.github.alexpitcher.borderlink.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The loaded gate controllers (server side), so an overhead display can find the lanes below it without scanning the world. It is a
 * cache of what is physically placed: nothing is persisted, and a controller is listed exactly while it is loaded.
 */
public final class ReaderIndex {

    private static final Set<BlockEntityGateReader> LOADED = ConcurrentHashMap.newKeySet();

    private ReaderIndex() {}

    static void add(BlockEntityGateReader r) { LOADED.add(r); }

    static void remove(BlockEntityGateReader r) { LOADED.remove(r); }

    /** Loaded controllers of {@code level} within {@code radius} blocks (horizontal) of {@code pos}. */
    public static List<BlockEntityGateReader> near(Level level, BlockPos pos, int radius) {
        List<BlockEntityGateReader> out = new ArrayList<>();
        for (BlockEntityGateReader r : LOADED) {
            if (r.getLevel() != level || r.isRemoved()) continue;
            BlockPos p = r.getBlockPos();
            if (Math.abs(p.getX() - pos.getX()) <= radius && Math.abs(p.getZ() - pos.getZ()) <= radius && Math.abs(p.getY() - pos.getY()) <= 12) out.add(r);
        }
        return out;
    }

    /** The loaded controller of {@code level} with this equipment id, or null (never loaded, unloaded, or removed). */
    public static BlockEntityGateReader find(Level level, java.util.UUID equipmentId) {
        if (equipmentId == null) return null;
        for (BlockEntityGateReader r : LOADED) if (r.getLevel() == level && !r.isRemoved() && equipmentId.equals(r.equipmentId())) return r;
        return null;
    }

    public static int size() { return LOADED.size(); }
}
