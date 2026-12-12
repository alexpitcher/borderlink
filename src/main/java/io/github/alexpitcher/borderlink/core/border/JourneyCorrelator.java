package io.github.alexpitcher.borderlink.core.border;

import io.github.alexpitcher.borderlink.core.model.Clearance;

import java.util.UUID;

/**
 * Integration point for a later work package (international journeys, manifests, a personal booklet): asked when a border event is
 * recorded, it may return the id of the journey the clearance belongs to. The default ({@link #NONE}) correlates nothing. BorderLink
 * itself never infers boarding, alighting or journeys from positions or movement; only an explicit provider can supply an id.
 */
@FunctionalInterface
public interface JourneyCorrelator {
    JourneyCorrelator NONE = (player, clearance, checkpointId) -> "";

    /** @return the journey id, or empty when this clearance is not part of a known journey */
    String journeyFor(UUID player, Clearance clearance, String checkpointId);
}
