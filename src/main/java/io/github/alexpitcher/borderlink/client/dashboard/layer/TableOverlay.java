package io.github.alexpitcher.borderlink.client.dashboard.layer;

import static io.github.alexpitcher.borderlink.core.dashboard.TableMap.SIZE;

import io.github.alexpitcher.borderlink.core.dashboard.MapView;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/** Only public geography. Java2D clips lines and fills to the cached raster, including rails crossing both edges. */
final class TableOverlay {
    private TableOverlay() {}

    static void paint(BufferedImage pixels, MapView view, int[] areas, TransitMap transit, String dimension) {
        Graphics2D g = pixels.createGraphics();
        try {
            g.setColor(new Color(0x4908182b, true));
            g.fillRect(0, 0, SIZE, SIZE);
            g.setColor(new Color(0x35dbfaff, true));
            for (int i = 0; i < SIZE; i++) {
                if (Math.floorMod(view.blockX(i), 32) < 2) g.drawLine(i, 0, i, SIZE);
                if (Math.floorMod(view.blockZ(i), 32) < 2) g.drawLine(0, i, SIZE, i);
            }
            for (int i = 0; i + 4 < areas.length; i += 5) {
                int x = (int) Math.floor(view.toScreenX(areas[i]));
                int z = (int) Math.floor(view.toScreenY(areas[i + 1]));
                int w = (int) Math.ceil(view.toScreenX(areas[i + 2] + 1)) - x;
                int h = (int) Math.ceil(view.toScreenY(areas[i + 3] + 1)) - z;
                g.setColor(new Color(0x66000000 | areas[i + 4], true));
                g.fillRect(x, z, w, h);
                g.setColor(new Color(areas[i + 4]));
                g.drawRect(x, z, w - 1, h - 1);
            }
            for (var rail : transit.rails()) {
                var line = rail.line();
                g.setColor(rail.kind() == TransitMap.Kind.PLATFORM ? Color.WHITE : new Color(0xff6861));
                for (int i = 1; i < line.size(); i++) {
                    g.drawLine((int) Math.floor(view.toScreenX(line.x(i - 1))), (int) Math.floor(view.toScreenY(line.z(i - 1))),
                            (int) Math.floor(view.toScreenX(line.x(i))), (int) Math.floor(view.toScreenY(line.z(i))));
                }
            }
            for (var station : transit.stations()) {
                if (!dimension.equals(station.dimension())) continue;
                var r = station.bounds();
                int x = (int) Math.floor(view.toScreenX((r.minX() + r.maxX() + 1) / 2.0));
                int z = (int) Math.floor(view.toScreenY((r.minZ() + r.maxZ() + 1) / 2.0));
                g.setColor(Color.WHITE);
                g.fillRect(x - 2, z - 2, 5, 5);
                g.setColor(new Color(station.colour()));
                g.fillRect(x - 1, z - 1, 3, 3);
            }
            g.setColor(new Color(0x45c7dc));
            g.drawRect(0, 0, SIZE - 1, SIZE - 1);
            int c = SIZE / 2;
            g.setColor(new Color(0x081827));
            g.fillRect(c - 4, c - 2, 8, 4);
            g.fillRect(c - 2, c - 4, 4, 8);
            g.setColor(Color.WHITE);
            g.fillRect(c - 3, c - 1, 6, 2);
            g.fillRect(c - 1, c - 3, 2, 6);
        } finally {
            g.dispose();
        }
    }
}
