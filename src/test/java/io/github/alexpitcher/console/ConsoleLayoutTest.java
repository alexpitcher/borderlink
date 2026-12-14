package io.github.alexpitcher.console;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class ConsoleLayoutTest {
    @Test void focusCentreMatchesTheAngledSurfaceAndEscapeRestoresLook() {
        var layout = new ConsoleLayout(new BlockPos(0, 5, 0), Direction.WEST);
        Vec3 eye = layout.world(new Vec3(24,21.6,29.5));
        var focus = new ConsoleFocus();
        for (int i=0; i<3; i++) {
            var aim = layout.world(ConsoleLayout.SURFACES.get(i).point(.5,.5)).subtract(eye);
            focus.begin(i,10);
            focus.aim(13,90,9,aim);
            assertNull(focus.cursor(layout,eye,400,225,800,450));
            focus.aim(17,90,9,aim);
            assertTrue(focus.zoom(70,16.0/9) < 70);
            var hit = focus.cursor(layout,eye,400,225,800,450);
            assertNotNull(hit);
            assertEquals(.5,hit.x(),.002);
            assertEquals(.5,hit.y(),.002);
            focus.exit(20);
            focus.aim(27,90,9,aim);
            assertEquals(-1,focus.index());
            assertEquals(90,focus.yaw(),.01);
            assertEquals(9,focus.pitch(),.01);
            assertEquals(70,focus.zoom(70,16.0/9),.01);
        }
    }

    @Test void eachRotatedCellResolvesOneAnchorAndSightlinesReachAllFiveControls() {
        for (Direction f : Direction.Plane.HORIZONTAL) {
            var layout = new ConsoleLayout(new BlockPos(-16,74,41), f);
            var cells = new HashSet<BlockPos>();
            for (var p : ConsoleLayout.Part.values()) {
                assertTrue(cells.add(layout.at(p)));
                assertEquals(layout.anchor(), p.offset(layout.at(p), f, -1));
            }
            var eye = layout.world(new Vec3(24,21.6,29.5));
            for (int i = 0; i < ConsoleLayout.SURFACES.size(); i++) {
                var face = ConsoleLayout.SURFACES.get(i);
                for (double x : new double[]{.02,.45,.95}) {
                    Vec3 target = layout.world(face.point(x,.8));
                    assertEquals(i, layout.target(eye,target.subtract(eye)));
                    Vec3 start = layout.local(eye);
                    var hit = face.hit(start, layout.local(target).subtract(start));
                    assertEquals(x, hit.x(), .001);
                    assertEquals(.8, hit.y(), .001);
                    assertNull(face.hit(start, start.subtract(layout.local(target))));
                }
            }
        }
    }
}
