package io.github.alexpitcher.borderlink.block;

import net.minecraft.util.StringRepresentable;

/** Which half of a paired (wide) door cell, looking along the direction of travel. Single-cell doors are {@link #SINGLE} and have no such property. */
public enum DoorPart implements StringRepresentable {
    SINGLE("single"), LEFT("left"), RIGHT("right");

    private final String name;

    DoorPart(String name) { this.name = name; }

    @Override
    public String getSerializedName() { return name; }
}
