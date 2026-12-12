package io.github.alexpitcher.borderlink.client.dashboard.layer;

import io.github.alexpitcher.borderlink.compat.TransitSources;
import io.github.alexpitcher.borderlink.core.dashboard.MapView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The map's layer stack and which layers are on. The on/off choices outlive one dashboard visit (they are kept for the
 * session), so an admin who prefers the railway layers hidden does not have to hide them every time.
 */
public final class MapLayers {

    /** The editable overlays the map widget draws itself, but which are switched here along with the others. */
    public static final String TERRITORY = "territory";
    public static final String EQUIPMENT = "equipment";

    private static final Map<String, Boolean> CHOICES = new HashMap<>();

    private final List<MapLayer> layers = new ArrayList<>();
    private final List<Toggle> toggles = new ArrayList<>();
    private final TransitSources.Result transit;

    /** One row of the layer list. */
    public record Toggle(String id, String nameKey, int swatch, boolean available, String note) {}

    public MapLayers() {
        transit = TransitSources.detect();
        layers.add(new TerrainLayer());
        layers.add(new GridLayer());
        if (transit.ready()) {
            TransitLayers tl = new TransitLayers(transit.source().get());
            layers.addAll(tl.layers());
        }
        for (MapLayer l : layers) toggles.add(new Toggle(l.id(), l.nameKey(), l.swatch(), true, ""));
        toggles.add(new Toggle(TERRITORY, "borderlink.dash.layer.territory", 0xFF4FA3FF, true, ""));
        toggles.add(new Toggle(EQUIPMENT, "borderlink.dash.layer.equipment", 0xFFFFB020, true, ""));
    }

    public TransitSources.Result transit() { return transit; }

    public List<Toggle> toggles() {
        List<Toggle> out = new ArrayList<>(toggles.size());
        for (Toggle t : toggles) {
            String note = layers.stream().filter(l -> l.id().equals(t.id())).findFirst().map(MapLayer::note).orElse("");
            out.add(new Toggle(t.id(), t.nameKey(), t.swatch(), t.available(), note));
        }
        return out;
    }

    public boolean enabled(String id) {
        Boolean saved = CHOICES.get(id);
        if (saved != null) return saved;
        return layers.stream().filter(l -> l.id().equals(id)).findFirst().map(MapLayer::defaultOn).orElse(true);
    }

    public void set(String id, boolean on) { CHOICES.put(id, on); }

    public void toggle(String id) { set(id, !enabled(id)); }

    /** Draw every enabled layer, bottom first. */
    public void render(GuiGraphics g, MapView view, String dimension) {
        for (MapLayer l : layers) {
            if (!enabled(l.id())) continue;
            l.tick(view, dimension);
            l.render(g, view, dimension);
        }
    }

    public void close() { for (MapLayer l : layers) l.close(); }

    /** Test seam: forget remembered choices. */
    public static void resetChoices() { CHOICES.clear(); }
}
