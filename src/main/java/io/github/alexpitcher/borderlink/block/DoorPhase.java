package io.github.alexpitcher.borderlink.block;

import net.minecraft.util.StringRepresentable;

/** Synchronised door state. Collision is solid in every phase except {@link #OPEN}. */
public enum DoorPhase implements StringRepresentable {
    CLOSED("closed"), OPENING("opening"), OPEN("open"), CLOSING("closing");

    private final String name;

    DoorPhase(String name) { this.name = name; }

    @Override
    public String getSerializedName() { return name; }

    public boolean passable() { return this == OPEN; }

    public boolean transitional() { return this == OPENING || this == CLOSING; }
}
