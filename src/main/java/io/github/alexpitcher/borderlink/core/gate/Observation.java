package io.github.alexpitcher.borderlink.core.gate;

import io.github.alexpitcher.borderlink.core.geometry.Zone;

import java.util.Objects;

/**
 * What the world adapter saw this tick. The state machine never queries the world itself.
 *
 * @param boundPresent      the transaction's player is online, alive, not a spectator and in the lane's dimension
 * @param boundZone         where that player is (meaningful only when {@code boundPresent})
 * @param chamberOccupants  every non-spectator living entity currently inside the chamber, <em>including</em> the bound player
 * @param entryCellBlocked  an entity stands in the entry door's cell, so the door must not close
 * @param exitCellBlocked   likewise for the exit door
 * @param chamberPlayers    how many of the occupants are players (a mob wandering in must not close the entry behind it)
 */
public record Observation(boolean boundPresent, Zone boundZone, int chamberOccupants,
                          boolean entryCellBlocked, boolean exitCellBlocked,
                          boolean entryDoorsSettled, boolean exitDoorsSettled, int chamberPlayers) {

    /** Without a player count: every occupant is taken to be a player (the entry-scan flow does not use the count). */
    public Observation(boolean boundPresent, Zone boundZone, int chamberOccupants,
                       boolean entryCellBlocked, boolean exitCellBlocked,
                       boolean entryDoorsSettled, boolean exitDoorsSettled) {
        this(boundPresent, boundZone, chamberOccupants, entryCellBlocked, exitCellBlocked, entryDoorsSettled, exitDoorsSettled, chamberOccupants);
    }

    /** Convenience for callers (and pure tests) that have no door feedback: doors are taken to be where they were commanded. */
    public Observation(boolean boundPresent, Zone boundZone, int chamberOccupants,
                       boolean entryCellBlocked, boolean exitCellBlocked) {
        this(boundPresent, boundZone, chamberOccupants, entryCellBlocked, exitCellBlocked, true, true);
    }

    boolean doorsSettled() {
        return entryDoorsSettled && exitDoorsSettled;
    }

    public Observation {
        Objects.requireNonNull(boundZone, "boundZone");
        if (chamberOccupants < 0) throw new IllegalArgumentException("chamberOccupants < 0");
        if (chamberPlayers < 0 || chamberPlayers > chamberOccupants) throw new IllegalArgumentException("chamberPlayers out of range");
    }

    public static Observation empty() {
        return new Observation(false, Zone.OTHER, 0, false, false);
    }

    boolean boundInChamber() {
        return boundPresent && boundZone == Zone.CHAMBER;
    }

    /** Occupants other than the bound passenger. */
    int foreignInChamber() {
        return chamberOccupants - (boundInChamber() ? 1 : 0);
    }
}
