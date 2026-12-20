package io.github.alexpitcher.borderlink.api;

import io.github.alexpitcher.borderlink.core.border.BmsState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Derives advisories from existing state; there is no separate advisory store. Today a closed or maintenance crossing is an advisory. Not advisories, on
 * purpose: individual entry restrictions and blacklists (they name people), and security alarms (transient, tick-based and lost on restart).
 * Internal: consumers use {@link BorderLinkApi#advisories}.
 */
public final class Advisories {

    private Advisories() {}

    public static List<ApiAdvisory> of(List<ApiControlPoint> points, Function<UUID, Optional<BmsState.Override>> override, Function<String, String> countryName) {
        List<ApiAdvisory> out = new ArrayList<>();
        for (ApiControlPoint p : points) {
            Optional<BmsState.Override> o = override.apply(UUID.fromString(p.id()));
            if (o.isEmpty()) continue;
            ApiAdvisory.Kind kind = switch (o.get().state()) {
                case CLOSED -> ApiAdvisory.Kind.CROSSING_CLOSED;
                case MAINTENANCE -> ApiAdvisory.Kind.CROSSING_MAINTENANCE;
                case NORMAL -> null;
            };
            if (kind == null) continue;
            out.add(new ApiAdvisory(p.id() + ":" + kind.name(), kind, p.id(), p.authorityCountryId(), p.originCountryId(), p.destinationCountryId(),
                    "borderlink.advisory." + kind.name().toLowerCase(java.util.Locale.ROOT),
                    List.of(countryName.apply(p.originCountryId()), countryName.apply(p.destinationCountryId())), o.get().sinceMillisUtc()));
        }
        out.sort(Comparator.comparing(ApiAdvisory::id));
        return out;
    }
}
