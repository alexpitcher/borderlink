package io.github.alexpitcher.borderlink.api;

import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.Equipment;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Derives the public control-point list from the equipment registry. Internal: consumers use {@link BorderLinkApi#controlPoints}. */
public final class ControlPoints {

    private ControlPoints() {}

    /** Every piece of equipment that currently resolves to a border crossing, ordered by dimension, position then id. */
    public static List<ApiControlPoint> of(Collection<Equipment> equipment, Function<Equipment, Assignment> assign, Function<UUID, BmsState.Ops> ops) {
        List<ApiControlPoint> out = new ArrayList<>();
        for (Equipment e : equipment) {
            if (assign.apply(e) instanceof Assignment.Crossing c) {
                out.add(new ApiControlPoint(e.id().toString(), e.dimension(), e.x(), e.y(), e.z(), c.location(), c.origin(),
                        GateSetting.ANY_COUNTRY.equals(c.destination()) ? "" : c.destination(), c.authority(),
                        ops.apply(e.id()) == BmsState.Ops.NORMAL));
            }
        }
        out.sort(Comparator.comparing(ApiControlPoint::dimension).thenComparingInt(ApiControlPoint::x).thenComparingInt(ApiControlPoint::y)
                .thenComparingInt(ApiControlPoint::z).thenComparing(ApiControlPoint::id));
        return out;
    }
}
