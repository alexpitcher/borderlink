package io.github.alexpitcher.borderlink.core.territory;

import java.util.Objects;

/**
 * What an administrator says about a gate that the map cannot know: which way travellers go, and which foreign country is
 * on the other end. Everything else (where it stands, who governs it) is inherited.
 *
 * @param direction the way travellers go relative to the country the gate stands in; {@code null} when not yet chosen
 * @param foreign   the foreign country: the origin for an arrival gate, the destination for a departure gate
 * @param authority the governing country when it is not the one the gate stands in (a foreign-controlled checkpoint); empty = inherit
 * @param lane      which passports the lane accepts
 */
public record GateSetting(Direction direction, String foreign, String authority, LaneMode lane) {

    public static final GateSetting NONE = new GateSetting(null, "", "", LaneMode.ALL);

    /**
     * The reserved destination of a departure gate to any country (#258). Never a country id (ids are namespaced, so this cannot
     * collide). Passport checks happen at the destination's own entry checkpoint, so a departure needs no destination country here.
     */
    public static final String ANY_COUNTRY = "any";

    /** True for a departure gate whose destination is any country. */
    public boolean anyCountry() { return direction == Direction.DEPARTURE && ANY_COUNTRY.equals(foreign); }

    public GateSetting {
        foreign = foreign == null ? "" : foreign;
        authority = authority == null ? "" : authority;
        Objects.requireNonNull(lane, "lane");
    }

    public boolean isSet() { return direction != null && !foreign.isEmpty(); }

    public GateSetting withLane(LaneMode l) { return new GateSetting(direction, foreign, authority, l); }
}
