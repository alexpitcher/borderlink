package io.github.alexpitcher.borderlink.client.dashboard.layer;

import io.github.alexpitcher.borderlink.core.dashboard.TableMap;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.core.territory.Region;
import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TableOverlayTest {
    @Test
    void centreIsTheTableEvenAtNegativeCoordinates() {
        var view = TableMap.view(-345, 91);
        assertEquals(64, view.toScreenX(-344.5));
        assertEquals(64, view.toScreenY(91.5));
        assertEquals(256, view.toWorldX(128) - view.toWorldX(0));
    }

    @Test
    void onlyLocalGeometryAndRgbLeaveTheServer() {
        Rect wide = new Rect(-2000, 1, 3000, 100);
        var regions = List.of(new Region("private", "a", "here", wide),
                new Region("other", "b", "elsewhere", wide),
                new Region("far", "c", "here", new Rect(1000, 1, 2000, 100)));
        int[] areas = TableMap.clip(-20, 10, "here", regions, id -> {
            assertEquals("a", id);
            return 0xff123456;
        });
        assertArrayEquals(new int[]{-149, 1, 109, 100, 0x123456}, areas);
    }

    @Test
    void crossingRailStationAndMarkerAreVisibleInOrder() {
        var image = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB);
        var line = new TransitMap.Polyline(new double[]{-500, 500}, new double[]{1, 1});
        var station = new TransitMap.Station(1, "local", 0x128877, new Rect(30, -2, 34, 2), "here");
        var transit = new TransitMap(1, List.of(station), List.of(), List.of(new TransitMap.Rail(TransitMap.Kind.RAIL, line)));
        TableOverlay.paint(image, TableMap.view(0, 0), new int[]{-40, -40, 40, 40, 0x3366ff}, transit, "here");
        assertEquals(0xff3366ff, image.getRGB(43, 50));
        assertEquals(0xffff6861, image.getRGB(10, 64));
        assertEquals(0xff128877, image.getRGB(80, 64));
        assertEquals(0xffffffff, image.getRGB(64, 64));
    }
}
