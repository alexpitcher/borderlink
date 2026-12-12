package io.github.alexpitcher.borderlink.core.dashboard;

/** Which part of a rectangle the cursor is on. */
public enum Handle {
    NONE, BODY, W, E, N, S, NW, NE, SW, SE;

    public boolean touchesWest() { return this == W || this == NW || this == SW; }
    public boolean touchesEast() { return this == E || this == NE || this == SE; }
    public boolean touchesNorth() { return this == N || this == NW || this == NE; }
    public boolean touchesSouth() { return this == S || this == SW || this == SE; }

    /** True for the edge and corner grips (the ones that resize). */
    public boolean resizes() { return this != NONE && this != BODY; }
}
