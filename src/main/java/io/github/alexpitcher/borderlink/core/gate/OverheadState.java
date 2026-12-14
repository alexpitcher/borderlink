package io.github.alexpitcher.borderlink.core.gate;

/**
 * What a lane's overhead indicator shows the public. It is derived only from the controller's real phase and status key, and it is
 * deliberately coarse: whether the lane is free, in use, closed or faulty. It never says why a passenger was refused, and it
 * invents nothing (no queue length, no waiting time).
 */
public enum OverheadState {
    /** Idle and ready for the next passenger: green arrow. */
    AVAILABLE,
    /** Someone is being admitted, checked, cleared or sent back; the lane resets by itself: processing symbol. */
    IN_USE,
    /** Closed by an administrator (or maintenance): red cross. */
    CLOSED,
    /** The controller is out of service for a technical reason (broken or obstructed lane, missing definitions): fault symbol. */
    FAULT,
    /** Emergency override: both doors open, free passage. */
    EMERGENCY,
    /** No controller lane lies below this display. Installer-facing, never silently bound to a neighbour. */
    UNLINKED,
    /** More than one controller lane lies below this display, or it faces the wrong way: refuses to guess. */
    AMBIGUOUS,
    /** The display hangs facing the exit side of a lane (its screen looks back along the direction of travel): it tells anyone walking the lane backwards: no entry. */
    NO_ENTRY;

    /** True for the two states that mean "this display is not connected to a lane", which always read as unavailable. */
    public boolean unavailable() { return this == UNLINKED || this == AMBIGUOUS; }

    /** The public state for a controller phase and status key ({@code borderlink.status.*}); unknown values read as a fault, never as available. */
    public static OverheadState of(GatePhase phase, String statusKey) {
        if (phase == null) return FAULT;
        return switch (phase) {
            case IDLE -> AVAILABLE;
            case ADMITTING, SECURING, AWAITING_PASSPORT, PROCESSING, OPENING_EXIT, EXIT_OPEN, OPENING_RETURN, RETURN_OPEN, RESETTING -> IN_USE;
            case EMERGENCY -> EMERGENCY;
            case OUT_OF_SERVICE -> Status.CLOSED_BY_ADMIN.equals(statusKey) || Status.CLOSED_BY_SCHEDULE.equals(statusKey) || Status.MAINTENANCE.equals(statusKey) || Status.UNSTAFFED.equals(statusKey) ? CLOSED : FAULT;
        };
    }

    /** Same, from the strings the block entity synchronises ({@link GatePhase#name()}); anything unreadable is a fault. */
    public static OverheadState ofSynced(String phaseName, String statusKey) {
        try {
            return of(GatePhase.valueOf(phaseName), statusKey);
        } catch (IllegalArgumentException | NullPointerException unreadable) {
            return FAULT;
        }
    }
}
