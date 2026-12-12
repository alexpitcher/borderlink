package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.territory.Rect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DragTest {

    @Test
    void drawingCoversBothCornerBlocksInAnyDirection() {
        Drag d = Drag.draw(10, 20);
        assertEquals(new Rect(10, 20, 14, 23), d.rectAt(14, 23));
        assertEquals(new Rect(6, 20, 10, 25), d.rectAt(6, 25));       // dragged up-and-left of start: still normalised
        assertEquals(new Rect(10, 20, 10, 20), d.rectAt(10, 20));     // a click is one block
    }

    @Test
    void movingKeepsSizeAndFollowsTheCursorOffset() {
        Rect r = new Rect(0, 0, 9, 4);
        Drag d = Drag.move(r, 3, 2);
        assertEquals(new Rect(10, -5, 19, -1), d.rectAt(13, -3));
        assertEquals(r, d.rectAt(3, 2));
    }

    @Test
    void resizingAnEdgeMovesOnlyThatEdge() {
        Rect r = new Rect(0, 0, 9, 9);
        assertEquals(new Rect(0, 0, 14, 9), Drag.resize(r, Handle.E).rectAt(14, 500));
        assertEquals(new Rect(-3, 0, 9, 9), Drag.resize(r, Handle.W).rectAt(-3, 500));
        assertEquals(new Rect(0, -4, 9, 9), Drag.resize(r, Handle.N).rectAt(500, -4));
        assertEquals(new Rect(0, 0, 9, 12), Drag.resize(r, Handle.S).rectAt(500, 12));
    }

    @Test
    void resizingACornerMovesBothItsEdges() {
        Rect r = new Rect(0, 0, 9, 9);
        assertEquals(new Rect(-2, -3, 9, 9), Drag.resize(r, Handle.NW).rectAt(-2, -3));
        assertEquals(new Rect(0, -3, 12, 9), Drag.resize(r, Handle.NE).rectAt(12, -3));
        assertEquals(new Rect(-2, 0, 9, 11), Drag.resize(r, Handle.SW).rectAt(-2, 11));
        assertEquals(new Rect(0, 0, 12, 11), Drag.resize(r, Handle.SE).rectAt(12, 11));
    }

    @Test
    void draggingAnEdgePastTheOppositeOneFlipsInsteadOfBreaking() {
        Rect r = new Rect(0, 0, 9, 9);
        assertEquals(new Rect(9, 0, 20, 9), Drag.resize(r, Handle.W).rectAt(20, 3));
        assertEquals(new Rect(-5, -5, 0, 0), Drag.resize(r, Handle.SE).rectAt(-5, -5));
    }

    @Test
    void resizeRequiresAnEdgeOrCorner() {
        assertThrows(IllegalArgumentException.class, () -> Drag.resize(new Rect(0, 0, 3, 3), Handle.BODY));
        assertThrows(IllegalArgumentException.class, () -> Drag.resize(new Rect(0, 0, 3, 3), Handle.NONE));
    }

    // ------------------------------------------------------------------ hit testing

    private static MapView view() {
        MapView v = new MapView();
        v.setViewport(0, 0, 400, 400);
        v.centreOn(50, 50);
        v.setScale(2);       // block (0,0) top-left is at pixel (100,100); a 100x100 rect is 200 px square
        return v;
    }

    @Test
    void hitTestFindsBodyEdgesAndCorners() {
        MapView v = view();
        Rect r = new Rect(0, 0, 99, 99);   // pixels 100..300 on both axes
        assertEquals(Handle.BODY, Drag.hit(v, r, 200, 200, 6));
        assertEquals(Handle.W, Drag.hit(v, r, 100, 200, 6));
        assertEquals(Handle.E, Drag.hit(v, r, 301, 200, 6));
        assertEquals(Handle.N, Drag.hit(v, r, 200, 98, 6));
        assertEquals(Handle.S, Drag.hit(v, r, 200, 303, 6));
        assertEquals(Handle.NW, Drag.hit(v, r, 101, 101, 6));
        assertEquals(Handle.NE, Drag.hit(v, r, 299, 102, 6));
        assertEquals(Handle.SW, Drag.hit(v, r, 97, 297, 6));
        assertEquals(Handle.SE, Drag.hit(v, r, 304, 304, 6));
        assertEquals(Handle.NONE, Drag.hit(v, r, 50, 50, 6));
        assertEquals(Handle.NONE, Drag.hit(v, r, 320, 200, 6));
    }

    @Test
    void aTinyRectangleStillHasABodyToGrab() {
        MapView v = view();
        Rect tiny = new Rect(0, 0, 3, 3);              // 8 px square at this zoom
        assertEquals(Handle.BODY, Drag.hit(v, tiny, 104, 104, 6));
    }
}
