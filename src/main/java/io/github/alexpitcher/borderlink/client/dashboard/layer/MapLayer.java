package io.github.alexpitcher.borderlink.client.dashboard.layer;

import io.github.alexpitcher.borderlink.core.dashboard.MapView;
import net.minecraft.client.gui.GuiGraphics;

/**
 * One independently switchable thing drawn under the editable territory: terrain, the coordinate grid, a railway network.
 * Layers draw into the map's viewport using the shared {@link MapView}; they never take part in editing.
 */
public interface MapLayer {

    /** Stable id used for the saved on/off choice and in tests ("terrain", "mtr_routes"). */
    String id();

    /** Translation key for the layer's name in the layer list. */
    String nameKey();

    /** The swatch shown beside the name. */
    int swatch();

    /** Whether the layer is on the first time the dashboard opens. */
    boolean defaultOn();

    /** Draw into the current viewport (a scissor is already set). */
    void render(GuiGraphics g, MapView view, String dimension);

    /** Called every frame while the layer is on, before {@link #render}; keep it cheap. */
    default void tick(MapView view, String dimension) {}

    /** The screen closed: free anything held (textures). */
    default void close() {}

    /** A short status for the layer list ("3 stations", "zoom in to see terrain"), or empty. */
    default String note() { return ""; }
}
