package io.github.alexpitcher.borderlink.api;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.territory.CountryAdmins;
import io.github.alexpitcher.borderlink.core.territory.Region;
import io.github.alexpitcher.borderlink.core.territory.TerritoryRegistry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The query logic behind {@link BorderLinkApi}, over plain BorderLink state so it can be tested without a server. Internal: consumers use
 * {@link BorderLinkApi}.
 */
final class BorderView {

    private final Map<String, Country> countries;
    private final TerritoryRegistry map;
    private final CountryAdmins admins;

    BorderView(Map<String, Country> countries, TerritoryRegistry map, CountryAdmins admins) {
        this.countries = countries;
        this.map = map;
        this.admins = admins;
    }

    List<ApiCountry> countries() {
        return countries.values().stream().sorted(Comparator.comparing(Country::id)).map(BorderView::toApi).toList();
    }

    Optional<ApiCountry> country(String id) {
        return Optional.ofNullable(id == null ? null : countries.get(id)).map(BorderView::toApi);
    }

    List<ApiRegion> regions(String dimension) {
        return map.regions().stream().filter(r -> dimension == null || r.dimension().equals(dimension)).map(BorderView::toApi).toList();
    }

    Set<String> administeredBy(UUID player) {
        return player == null ? Set.of() : new TreeSet<>(admins.countriesOf(player));
    }

    boolean isAdministrator(UUID player, String countryId) {
        return player != null && countryId != null && admins.isAdmin(countryId, player);
    }

    String countryAt(String dimension, int x, int z) {
        return map.countryAt(dimension, x, z).orElse("");
    }

    Set<String> countriesIn(String dimension, int minX, int minZ, int maxX, int maxZ) {
        int x1 = Math.min(minX, maxX), x2 = Math.max(minX, maxX), z1 = Math.min(minZ, maxZ), z2 = Math.max(minZ, maxZ);
        TreeSet<String> out = new TreeSet<>();
        for (Region r : map.regions()) {
            if (!r.dimension().equals(dimension)) continue;
            var b = r.rect();
            if (b.minX() <= x2 && b.maxX() >= x1 && b.minZ() <= z2 && b.maxZ() >= z1) out.add(r.countryId());
        }
        return out;
    }

    /**
     * The country at each stretch of the straight line between the centres of two block columns, merged so consecutive stretches always differ, and
     * the crossings between them in order. A region owns the continuous square {@code [minX, maxX+1) x [minZ, maxZ+1)}; the line's state between two
     * consecutive edge crossings is decided at its midpoint, so a line that runs exactly along a block edge or through a corner still has one
     * deterministic answer.
     */
    List<BorderCrossing> crossings(String dimension, int x1, int z1, int x2, int z2) {
        double sx = x1 + 0.5, sz = z1 + 0.5, ex = x2 + 0.5, ez = z2 + 0.5;
        double dx = ex - sx, dz = ez - sz;
        double loX = Math.min(sx, ex), hiX = Math.max(sx, ex), loZ = Math.min(sz, ez), hiZ = Math.max(sz, ez);

        TreeSet<Double> cuts = new TreeSet<>();
        cuts.add(0.0);
        cuts.add(1.0);
        for (Region r : map.regions()) {
            if (!r.dimension().equals(dimension)) continue;
            var b = r.rect();
            if (b.minX() > hiX || b.maxX() + 1 < loX || b.minZ() > hiZ || b.maxZ() + 1 < loZ) continue;
            addCut(cuts, dx, sx, b.minX());
            addCut(cuts, dx, sx, b.maxX() + 1.0);
            addCut(cuts, dz, sz, b.minZ());
            addCut(cuts, dz, sz, b.maxZ() + 1.0);
        }

        List<Double> ts = new ArrayList<>(cuts);
        List<BorderCrossing> out = new ArrayList<>();
        String state = null;
        for (int i = 0; i + 1 < ts.size(); i++) {
            double mid = (ts.get(i) + ts.get(i + 1)) / 2;
            String here = countryAt(dimension, (int) Math.floor(sx + dx * mid), (int) Math.floor(sz + dz * mid));
            if (state != null && !state.equals(here)) {
                double t = ts.get(i);
                out.add(new BorderCrossing(state, here, t, sx + dx * t, sz + dz * t));
            }
            state = here;
        }
        return out;
    }

    /** The distinct countries the segment passes through, in the order it first enters each. The start and end columns count. */
    List<String> countriesAlong(String dimension, int x1, int z1, int x2, int z2) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String start = countryAt(dimension, x1, z1);
        if (!start.isEmpty()) out.add(start);
        for (BorderCrossing c : crossings(dimension, x1, z1, x2, z2)) if (!c.toCountryId().isEmpty()) out.add(c.toCountryId());
        return List.copyOf(out);
    }

    private static void addCut(TreeSet<Double> cuts, double d, double s, double edge) {
        if (d == 0) return;
        double t = (edge - s) / d;
        if (t > 0 && t < 1) cuts.add(t);
    }

    private static ApiCountry toApi(Country c) { return new ApiCountry(c.id(), c.displayName(), c.colour(), c.languages()); }

    private static ApiRegion toApi(Region r) {
        var b = r.rect();
        return new ApiRegion(r.id(), r.countryId(), r.dimension(), b.minX(), b.minZ(), b.maxX(), b.maxZ());
    }

}
