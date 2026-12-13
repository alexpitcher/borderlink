package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.core.territory.Region;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;

/** North up. Two blocks per pixel, with the table at the centre of the viewport. */
public final class TableMap {
    public static final int SIZE = 128;

    private TableMap() {}

    public static MapView view(int x, int z) {
        MapView view = new MapView();
        view.setViewport(0, 0, SIZE, SIZE);
        view.centreOn(x + 0.5, z + 0.5);
        view.setScale(0.5);
        return view;
    }

    /** Inclusive X/Z bounds and RGB only. One sentinel block outside keeps clipped edges off screen. */
    public static int[] clip(int x, int z, String dimension, Iterable<Region> regions, ToIntFunction<String> colour) {
        Rect box = new Rect(x - SIZE, z - SIZE, x + SIZE, z + SIZE);
        var result = IntStream.builder();
        for (Region region : regions) {
            Rect r = region.rect();
            if (!dimension.equals(region.dimension()) || !box.overlaps(r)) continue;
            result.add(Math.max(box.minX() - 1, r.minX())).add(Math.max(box.minZ() - 1, r.minZ()))
                    .add(Math.min(box.maxX() + 1, r.maxX())).add(Math.min(box.maxZ() + 1, r.maxZ()))
                    .add(colour.applyAsInt(region.countryId()) & 0xffffff);
        }
        return result.build().toArray();
    }
}
