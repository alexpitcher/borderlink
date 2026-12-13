package io.github.alexpitcher.borderlink.core.gate;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.alexpitcher.borderlink.core.gate.LaneAdvice.Kind;
import org.junit.jupiter.api.Test;

class LaneAdviceTest {

    @Test
    void everyAssemblerMessageIsClassified() {
        assertEquals(Kind.OK, LaneAdvice.classify(""));
        assertEquals(Kind.OK, LaneAdvice.classify(null));
        assertEquals(Kind.CHUNK, LaneAdvice.classify("chunk not loaded"));
        assertEquals(Kind.NO_DOOR, LaneAdvice.classify("no gate door beside the reader facing the lane direction"));
        assertEquals(Kind.NARROW_LINE, LaneAdvice.classify("entry door line is narrower than the configured width 2"));
        assertEquals(Kind.NARROW_LINE, LaneAdvice.classify("exit door line is narrower than the configured width 2"));
        assertEquals(Kind.INCOMPLETE_FAR_LINE, LaneAdvice.classify("exit door line is incomplete or narrower than the entry line"));
        assertEquals(Kind.NO_FAR_DOOR, LaneAdvice.classify("no exit door within 6 cells"));
        assertEquals(Kind.NO_FAR_DOOR, LaneAdvice.classify("no entry door within 6 cells"));
        assertEquals(Kind.TOO_SHORT, LaneAdvice.classify("chamber needs at least one cell between the doors"));
        assertEquals(Kind.OBSTRUCTED, LaneAdvice.classify("chamber cell 1, 2, 3 is obstructed by Block{minecraft:stone}"));
        assertEquals(Kind.NOT_LEVEL, LaneAdvice.classify("door not level with the reader"));
        assertEquals(Kind.WIDE_PAIR, LaneAdvice.classify("a wide gate door is half of a pair: it needs a width-2 reader and both halves on the line"));
        assertEquals(Kind.WIDE_PAIR, LaneAdvice.classify("the two wide gate door halves do not form a matching pair"));
        assertEquals(Kind.AMBIGUOUS, LaneAdvice.classify("this reader could serve the lane ahead of it or the lane behind it: x"));
        assertEquals(Kind.OWNED, LaneAdvice.classify("a door of this lane already belongs to the lane controlled by the reader at 1, 2, 3 (each door ...)"));
        assertEquals(Kind.OWNED, LaneAdvice.classify("its doors are in use by another lane"));
        assertEquals(Kind.OTHER, LaneAdvice.classify("something nobody anticipated"));
    }

    @Test
    void everyKindHasAUniqueKey() {
        assertEquals(Kind.values().length, java.util.Arrays.stream(Kind.values()).map(k -> k.key).distinct().count());
    }
}
