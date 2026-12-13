package io.github.alexpitcher.borderlink.core.gate;

/**
 * The two decisions that keep one lane's equipment from ever being another lane's, written without any Minecraft types so they can
 * be tested exhaustively.
 *
 * <p><b>Which layout does a reader serve?</b> A reader stands beside a door line; the lane may extend ahead of it (entry-scan) or
 * behind it (chamber-scan). With a free-standing lane only one reading is possible. With lanes built one behind the other both can be:
 * a chamber-scan reader beside its exit door "sees" the next lane's entry door ahead. The reader must not guess:
 * <ol>
 *   <li>a reading whose doors are held by another live lane is not available;</li>
 *   <li>if exactly one reading remains, that is the lane;</li>
 *   <li>if both remain, the layout the reader already serves (remembered) wins;</li>
 *   <li>a reader created before layouts were remembered keeps the original entry-scan reading, so an installed gate is never reinterpreted;</li>
 *   <li>otherwise the reader is <em>ambiguous</em> and refuses admission, with a message that says how to resolve it.</li>
 * </ol>
 *
 * <p><b>May this lane use this door?</b> A door has at most one owner: the controller that claimed it. Ownership survives a controller's
 * transient faults (an obstructed chamber does not hand its doors to a neighbour) but not its removal, and a door whose recorded owner
 * does not actually reach it (a pasted copy, a replaced controller) is claimable again.
 */
public final class LaneResolution {

    private LaneResolution() {}

    public enum Kind { LAYOUT, AMBIGUOUS, BLOCKED, INVALID }

    /**
     * @param kind   LAYOUT: {@code layout} is the answer; AMBIGUOUS: both readings are possible; BLOCKED: a reading exists but its doors
     *               belong to other lanes; INVALID: no reading is a complete lane (the assembler's own problem applies)
     * @param layout the chosen layout when {@code kind == LAYOUT}
     */
    public record Choice(Kind kind, GateFlow layout) {}

    /**
     * @param entryValid   the entry-scan reading is a complete lane
     * @param chamberValid the chamber-scan reading is a complete lane
     * @param entryFree    none of the entry-scan reading's doors is held by another live lane
     * @param chamberFree  likewise for chamber-scan
     * @param remembered   the layout this reader served before (null: never resolved)
     * @param legacy       the reader was loaded from data written before layouts were remembered
     */
    public static Choice chooseLayout(boolean entryValid, boolean chamberValid, boolean entryFree, boolean chamberFree, GateFlow remembered, boolean legacy) {
        boolean entry = entryValid && entryFree, chamber = chamberValid && chamberFree;
        if (!entryValid && !chamberValid) return new Choice(Kind.INVALID, null);
        if (!entry && !chamber) return new Choice(Kind.BLOCKED, null);
        if (entry != chamber) return new Choice(Kind.LAYOUT, entry ? GateFlow.ENTRY_SCAN : GateFlow.CHAMBER_SCAN);
        if (remembered != null) return new Choice(Kind.LAYOUT, remembered);
        if (legacy) return new Choice(Kind.LAYOUT, GateFlow.ENTRY_SCAN);
        return new Choice(Kind.AMBIGUOUS, null);
    }

    /** What the recorded owner of a door amounts to, from the point of view of a lane that wants the door. */
    public enum Owner {
        /** Nobody has claimed it (never claimed, or released). */
        NONE,
        /** The asking controller already owns it. */
        ME,
        /** Another controller that exists and can reach this door owns it. */
        OTHER_LIVE,
        /** The recorded owner is gone, or does not reach this door (a pasted copy, a replaced controller): the record is stale. */
        STALE,
        /** The recorded owner is plausibly close by but cannot be inspected right now (chunk not loaded). */
        UNKNOWN
    }

    public enum Verdict { KEEP, CLAIM, REJECT, WAIT }

    public static Verdict verdict(Owner owner) {
        return switch (owner) {
            case ME -> Verdict.KEEP;
            case NONE, STALE -> Verdict.CLAIM;
            case OTHER_LIVE -> Verdict.REJECT;
            case UNKNOWN -> Verdict.WAIT;
        };
    }

    /** True when every door can be used now (kept or claimed). */
    public static boolean usable(java.util.Collection<Owner> owners) {
        for (Owner o : owners) {
            Verdict v = verdict(o);
            if (v == Verdict.REJECT || v == Verdict.WAIT) return false;
        }
        return true;
    }
}
