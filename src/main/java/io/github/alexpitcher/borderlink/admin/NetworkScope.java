package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Which country, checkpoint or authority scope belongs to which dimension's network (#147). A country belongs to every dimension
 * that holds some of its territory; before any territory is drawn it belongs to the dimension it was created in, or to every
 * dimension if imported without one. Machines take their country from the territory they stand in.
 */
public final class NetworkScope {

    private NetworkScope() {}

    public static boolean inDimension(BorderLinkData data, String dimension, String countryId) {
        if (dimension == null || dimension.isEmpty()) return true;
        if (countryId == null || countryId.isEmpty()) return false;
        var regions = data.territory().map().regionsOf(countryId);
        if (!regions.isEmpty()) {
            for (var r : regions) if (r.dimension().equals(dimension)) return true;
            return false;
        }
        String origin = data.countryOrigin(countryId);
        return origin.isEmpty() || origin.equals(dimension);
    }

    public static Set<String> countriesIn(BorderLinkData data, String dimension) {
        Set<String> out = new HashSet<>();
        for (Country c : data.definitions().countries().values()) if (inDimension(data, dimension, c.id())) out.add(c.id());
        return out;
    }

    public static boolean checkpointInDimension(BorderLinkData data, String dimension, String checkpointId) {
        return data.definitions().checkpoint(checkpointId).filter(cp -> checkpointInDimension(data, dimension, cp)).isPresent();
    }

    public static boolean checkpointInDimension(BorderLinkData data, String dimension, Checkpoint cp) {
        if (dimension == null || dimension.isEmpty()) return true;
        if (cp == null) return false;
        if (AutoCheckpoints.isAuto(cp.id())) {
            for (Equipment e : data.territory().equipment().all()) {
                if (AutoCheckpoints.idFor(e.id()).equals(cp.id())) return e.dimension().equals(dimension);
            }
        }
        return inDimension(data, dimension, cp.authorityCountryId())
                && (cp.fromCountryId().isEmpty() || inDimension(data, dimension, cp.fromCountryId()))
                && (cp.toCountryId().isEmpty() || cp.anyDestination() || inDimension(data, dimension, cp.toCountryId()));
    }

    /** Restrict an administrator's {@link Scope} to the countries of {@code dimension} (unchanged when {@code dimension} is blank). */
    public static Scope scopeInDimension(BorderLinkData data, Scope access, String dimension) {
        if (dimension == null || dimension.isEmpty()) return access;
        if (!access.any()) return Scope.NONE;
        Set<String> allowed = new HashSet<>();
        for (String id : countriesIn(data, dimension)) if (access.allowsCountry(id)) allowed.add(id);
        return new Scope(false, allowed);
    }

    /** Whether a checkpoint in {@code dimension} accepts passports issued by a given country: always when the server allows passports across dimensions. */
    public static Predicate<String> recognisedIssuers(BorderLinkData data, String dimension) {
        if (data.passportsAcrossDimensions()) return id -> true;
        return id -> inDimension(data, dimension, id);
    }

    /**
     * The same question for a journey: would the destination country's own network accept a passport of this issuer. Its network is the
     * dimension(s) holding its territory (else its creation dimension, else {@code fallbackDimension} while it has none).
     */
    public static Predicate<String> recognisedAtDestination(BorderLinkData data, String destinationId, String fallbackDimension) {
        if (data.passportsAcrossDimensions()) return id -> true;
        var dims = new HashSet<String>();
        for (var r : data.territory().map().regionsOf(destinationId)) dims.add(r.dimension());
        if (dims.isEmpty()) {
            String origin = data.countryOrigin(destinationId);
            dims.add(origin.isEmpty() ? fallbackDimension : origin);
        }
        return id -> dims.stream().anyMatch(dim -> inDimension(data, dim, id));
    }
}
