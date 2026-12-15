package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.function.Predicate;

/**
 * Which country belongs to which dimension's network (#147). A country has no dimension of its own: it belongs to every dimension
 * that holds some of its territory, and to all of them until it has any (so it can be placed). Machines take their country from the
 * territory they stand in, so territory is the whole footprint.
 */
public final class NetworkScope {

    private NetworkScope() {}

    public static boolean inDimension(BorderLinkData data, String dimension, String countryId) {
        var regions = data.territory().map().regionsOf(countryId);
        if (regions.isEmpty()) return true;
        for (var r : regions) if (r.dimension().equals(dimension)) return true;
        return false;
    }

    /** Whether a checkpoint in {@code dimension} accepts passports issued by a given country: always when the server allows passports across dimensions. */
    public static Predicate<String> recognisedIssuers(BorderLinkData data, String dimension) {
        if (data.passportsAcrossDimensions()) return id -> true;
        return id -> inDimension(data, dimension, id);
    }

    /**
     * The same question for a journey: would the destination country's own network accept a passport of this issuer. Its network is the
     * dimension(s) holding its territory ({@code fallbackDimension} while it has none).
     */
    public static Predicate<String> recognisedAtDestination(BorderLinkData data, String destinationId, String fallbackDimension) {
        if (data.passportsAcrossDimensions()) return id -> true;
        var dims = new java.util.HashSet<String>();
        for (var r : data.territory().map().regionsOf(destinationId)) dims.add(r.dimension());
        if (dims.isEmpty()) dims.add(fallbackDimension);
        return id -> dims.stream().anyMatch(dim -> inDimension(data, dim, id));
    }
}
