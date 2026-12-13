package io.github.alexpitcher.borderlink.core.gate;

/**
 * Turns the lane assembler's technical problem text into the kind of repair a builder can act on. The assembler's messages stay as
 * they are (logs, {@code /borderlink gate info}); this only classifies them, so the builder-facing wording lives in the language
 * files, one key per kind. Minecraft-free.
 */
public final class LaneAdvice {

    private LaneAdvice() {}

    /** The suffix of {@code borderlink.inspect.advice.<kind>}. */
    public enum Kind {
        OK("ok"), NO_DOOR("no_door"), NARROW_LINE("narrow_line"), INCOMPLETE_FAR_LINE("incomplete_far_line"), NO_FAR_DOOR("no_far_door"),
        TOO_SHORT("too_short"), OBSTRUCTED("obstructed"), NOT_LEVEL("not_level"), WIDE_PAIR("wide_pair"), AMBIGUOUS("ambiguous"),
        OWNED("owned"), CHUNK("chunk"), OTHER("other");

        public final String key;
        Kind(String key) { this.key = key; }
    }

    public static Kind classify(String problem) {
        if (problem == null || problem.isBlank()) return Kind.OK;
        String p = problem;
        if (p.startsWith("chunk not loaded")) return Kind.CHUNK;
        if (p.startsWith("no gate door beside the reader")) return Kind.NO_DOOR;
        if (p.contains("narrower than the configured width")) return Kind.NARROW_LINE;
        if (p.contains("is incomplete or narrower")) return Kind.INCOMPLETE_FAR_LINE;
        if (p.startsWith("no exit door within") || p.startsWith("no entry door within")) return Kind.NO_FAR_DOOR;
        if (p.startsWith("chamber needs at least one cell")) return Kind.TOO_SHORT;
        if (p.startsWith("chamber cell")) return Kind.OBSTRUCTED;
        if (p.startsWith("door not level")) return Kind.NOT_LEVEL;
        if (p.contains("wide gate door")) return Kind.WIDE_PAIR;
        if (p.startsWith("this reader could serve")) return Kind.AMBIGUOUS;
        if (p.startsWith("a door of this lane already belongs") || p.startsWith("its doors are in use")) return Kind.OWNED;
        return Kind.OTHER;
    }
}
