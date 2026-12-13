package io.github.alexpitcher.borderlink.client.dashboard.layer;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.compat.TransitSource;
import io.github.alexpitcher.borderlink.core.dashboard.MapView;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap.Polyline;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The railway layers: stations, route lines and rail geometry, drawn from whatever {@link TransitSource} the installation
 * has. They share one cached {@link TransitMap} (refreshed at most twice a second) and are switched independently.
 */
final class TransitLayers {

    private static final long REFRESH_MILLIS = 500;

    private final TransitSource source;
    private TransitMap map = TransitMap.EMPTY;
    private long lastRead, mergedRevision = -1, mergedTiles = -1;
    private TransitMap nearby = TransitMap.EMPTY;

    TransitLayers(TransitSource source) { this.source = source; }

    private void refresh(MapView view, String dimension) {
        long now = System.currentTimeMillis();
        DistantTiles.update(view, dimension, now);
        if (now - lastRead < REFRESH_MILLIS && mergedTiles == DistantTiles.version()) return;
        lastRead = now;
        nearby = source.read(dimension);
        // the railway mod streams only the area around the player; tiles from the server fill in the rest of the map
        if (nearby.revision() != mergedRevision || mergedTiles != DistantTiles.version()) {
            mergedRevision = nearby.revision();
            mergedTiles = DistantTiles.version();
            var tiles = DistantTiles.tiles();
            map = tiles.isEmpty() ? nearby : io.github.alexpitcher.borderlink.core.dashboard.TransitMerge.merge(nearby, tiles, mergedRevision * 1_000_000L + mergedTiles);
        }
    }

    List<MapLayer> layers() {
        return List.of(new Rails(), new Routes(), new Stations());
    }

    private abstract class Base implements MapLayer {
        @Override public boolean defaultOn() { return true; }
        @Override public void tick(MapView view, String dimension) { refresh(view, dimension); }
    }

    private static boolean visible(MapView v, Rect r, int marginBlocks) {
        double x0 = v.toScreenX(r.minX() - marginBlocks), x1 = v.toScreenX(r.maxX() + 1 + marginBlocks);
        double y0 = v.toScreenY(r.minZ() - marginBlocks), y1 = v.toScreenY(r.maxZ() + 1 + marginBlocks);
        return x1 >= v.viewX() && x0 <= v.viewX() + v.viewWidth() && y1 >= v.viewY() && y0 <= v.viewY() + v.viewHeight();
    }

    private static void draw(Lines lines, MapView v, Polyline p, float width, int argb) {
        for (int i = 0; i + 1 < p.size(); i++) {
            lines.segment(v.toScreenX(p.x(i)), v.toScreenY(p.z(i)), v.toScreenX(p.x(i + 1)), v.toScreenY(p.z(i + 1)), width, argb);
        }
    }

    /** Exact segments are solid; inferred ones dashed; straight stand-ins dotted: the line says how sure the map is. */
    private static void draw(Lines lines, MapView v, Polyline p, float width, int argb, TransitMap.Accuracy how) {
        if (how == TransitMap.Accuracy.EXACT) { draw(lines, v, p, width, argb); return; }
        double dash = how == TransitMap.Accuracy.INFERRED ? 9 : 3, gap = how == TransitMap.Accuracy.INFERRED ? 4 : 4, carry = 0;
        boolean on = true;
        for (int i = 0; i + 1 < p.size(); i++) {
            double x1 = v.toScreenX(p.x(i)), y1 = v.toScreenY(p.z(i)), x2 = v.toScreenX(p.x(i + 1)), y2 = v.toScreenY(p.z(i + 1));
            double len = Math.hypot(x2 - x1, y2 - y1);
            double pos = 0;
            while (pos < len) {
                double run = Math.min(len - pos, (on ? dash : gap) - carry);
                if (on) lines.segment(x1 + (x2 - x1) * pos / len, y1 + (y2 - y1) * pos / len, x1 + (x2 - x1) * (pos + run) / len, y1 + (y2 - y1) * (pos + run) / len, width, argb);
                pos += run;
                carry += run;
                if (carry >= (on ? dash : gap) - 1e-6) { on = !on; carry = 0; }
            }
        }
    }

    // ------------------------------------------------------------------ rails

    private final class Rails extends Base {
        @Override public String id() { return "mtr_rails"; }
        @Override public String nameKey() { return "borderlink.dash.layer.mtr_rails"; }
        @Override public int swatch() { return 0xFF9AA3AD; }
        @Override public boolean defaultOn() { return false; }
        @Override public String note() { return map.rails().isEmpty() ? "" : Integer.toString(map.rails().size()); }

        @Override
        public void render(GuiGraphics g, MapView view, String dimension) {
            Lines lines = new Lines(g);
            float w = (float) Math.max(1.0, Math.min(3.0, view.scale() * 1.2));
            for (TransitMap.Rail r : map.rails()) {
                if (!visible(view, r.line().bounds(), 2)) continue;
                int colour = switch (r.kind()) { case PLATFORM -> 0xDDE8EDF2; case SIDING -> 0x88B08A5A; default -> 0xAA9AA3AD; };
                draw(lines, view, r.line(), r.kind() == TransitMap.Kind.PLATFORM ? w + 1 : w, colour);
            }
            lines.end();
        }
    }

    // ------------------------------------------------------------------ routes

    private final class Routes extends Base {
        @Override public String id() { return "mtr_routes"; }
        @Override public String nameKey() { return "borderlink.dash.layer.mtr_routes"; }
        @Override public int swatch() { return 0xFFE5484D; }
        @Override public String note() { return map.routes().isEmpty() ? "" : Integer.toString(map.routes().size()); }

        @Override
        public void render(GuiGraphics g, MapView view, String dimension) {
            Lines lines = new Lines(g);
            float w = (float) Math.max(2.0, Math.min(5.0, view.scale() * 2.5));
            for (TransitMap.Route r : map.routes()) {
                for (int i = 0; i < r.path().size(); i++) {
                    Polyline p = r.path().get(i);
                    if (!visible(view, p.bounds(), 2)) continue;
                    draw(lines, view, p, w + 2, 0xAA000000, r.accuracy().get(i));          // casing so lines read over any terrain
                }
            }
            for (TransitMap.Route r : map.routes()) {
                int colour = 0xFF000000 | r.colour();
                for (int i = 0; i < r.path().size(); i++) {
                    Polyline p = r.path().get(i);
                    if (!visible(view, p.bounds(), 2)) continue;
                    draw(lines, view, p, w, colour, r.accuracy().get(i));
                }
            }
            lines.end();
        }
    }

    // ------------------------------------------------------------------ stations

    private final class Stations extends Base {
        @Override public String id() { return "mtr_stations"; }
        @Override public String nameKey() { return "borderlink.dash.layer.mtr_stations"; }
        @Override public int swatch() { return 0xFFFFFFFF; }
        @Override public String note() {
            String n = map.stations().isEmpty() ? "" : Integer.toString(map.stations().size());
            if (DistantTiles.tooWide() && !DistantTiles.unavailable()) n += (n.isEmpty() ? "" : " · ") + net.minecraft.client.resources.language.I18n.get("borderlink.dash.layer.zoom_for_distant");
            if (DistantTiles.partial() && !DistantTiles.unavailable()) n += (n.isEmpty() ? "" : " · ") + net.minecraft.client.resources.language.I18n.get("borderlink.dash.layer.partial_distant");
            return n;
        }

        @Override
        public void render(GuiGraphics g, MapView view, String dimension) {
            Font font = Minecraft.getInstance().font;
            for (TransitMap.Station s : map.stations()) {
                Rect b = s.bounds();
                if (!visible(view, b, 0)) continue;
                int x0 = (int) Math.round(view.toScreenX(b.minX())), y0 = (int) Math.round(view.toScreenY(b.minZ()));
                int x1 = Math.max(x0 + 3, (int) Math.round(view.toScreenX(b.maxX() + 1.0))), y1 = Math.max(y0 + 3, (int) Math.round(view.toScreenY(b.maxZ() + 1.0)));
                int colour = 0xFF000000 | s.colour();
                g.fill(x0, y0, x1, y1, 0x7F000000 | s.colour());          // MTR draws stations as 50% tinted areas
                g.renderOutline(x0, y0, x1 - x0, y1 - y0, colour);
                String label = s.shortName();
                int tw = font.width(label);
                if (view.scale() >= 0.18 && !label.isEmpty()) {
                    int tx = (x0 + x1 - tw) / 2, ty = y0 - 10;
                    if (ty < view.viewY() + 1) ty = y1 + 2;
                    g.fill(tx - 2, ty - 1, tx + tw + 2, ty + 9, 0xB0000000);
                    g.drawString(font, label, tx, ty, Palette.TEXT, false);
                }
            }
        }
    }
}
