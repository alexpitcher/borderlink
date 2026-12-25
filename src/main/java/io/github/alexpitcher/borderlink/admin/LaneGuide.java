package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Guidance to the nearest checkpoint lanes that lead to a destination for a given nationality. <b>Guidance, not admission:</b> it
 * only reads the registries (equipment, the checkpoint each lane is bound to, its lane category, the BMS open/closed state), and
 * the gate decides again when the passport is scanned. A lane that is closed or in maintenance is listed as such, never as a
 * suggestion. Nothing here loads a chunk or asks a gate controller: a lane's live phase is not known to the registry, so a
 * momentary fault is not reflected.
 */
public final class LaneGuide {

    /** @param open the operator's configured state (BMS NORMAL), NOT a live check: false when closed or in maintenance; a lane that reads open can still be unloaded, faulted or obstructed. Distance is in blocks, horizontal */
    public record Lane(UUID equipment, String checkpoint, String authority, String origin, String destination, Clearance clearance,
                       LaneMode category, boolean open, BmsState.Ops state, int distance, int x, int y, int z) {}

    public static final int DEFAULT_RADIUS = 160, MAX_RESULTS = 6;

    private LaneGuide() {}

    /**
     * @param nationality the issuing country of the passport the traveller would present
     * @return lanes in {@code dimension} within {@code radius} blocks whose journey ends at {@code destination} and whose lane
     *         category admits {@code nationality}; open lanes first, then nearest first
     */
    public static List<Lane> near(BorderLinkData data, String dimension, double px, double pz, String destination, String nationality, int radius, int max) {
        return near(data, dimension, px, pz, destination, nationality, radius, max, -1);
    }

    /** As above; {@code dayTime} (ticks, -1 = unknown) lets a lane outside its daily opening hours show as closed. */
    public static List<Lane> near(BorderLinkData data, String dimension, double px, double pz, String destination, String nationality, int radius, int max, long dayTime) {
        List<Lane> out = new ArrayList<>();
        for (Equipment e : data.territory().equipment().all()) {
            if (!e.type().equals(BuiltinEquipmentTypes.GATE) || !e.dimension().equals(dimension)) continue;
            BmsService.Monitored m = BmsService.gateInfo(data, e, Scope.ALL);
            if (m == null) continue;
            // A departure to any country (#258) leads to every destination except the country it stands in.
            boolean anywhere = GateSetting.ANY_COUNTRY.equals(m.destination()) && !m.origin().equals(destination);
            if (!anywhere && !m.destination().equals(destination)) continue;
            var cp = data.definitions().checkpoint(m.checkpointId());
            if (cp.isPresent() && !cp.get().admitsNationality(nationality)) continue;
            LaneMode category = e.setting().lane();
            boolean admits = switch (category) {
                case ALL -> true;
                case NATIONALS -> nationality.equals(m.authority());
                case FOREIGNERS -> !nationality.equals(m.authority());
            };
            if (!admits) continue;
            double dx = e.x() + 0.5 - px, dz = e.z() + 0.5 - pz;
            int dist = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
            if (dist > radius) continue;
            BmsState.Ops ops = data.bms().opsOf(e.id());
            boolean inHours = dayTime < 0 || data.bms().scheduleOf(e.id()).map(s -> s.isOpen(dayTime)).orElse(true);
            out.add(new Lane(e.id(), cp.map(c -> c.displayName()).orElse(""), m.authority(), m.origin(), m.destination(), m.clearance(), category,
                    ops == BmsState.Ops.NORMAL && inHours, ops, dist, e.x(), e.y(), e.z()));
        }
        out.sort(Comparator.comparing((Lane l) -> !l.open()).thenComparingInt(Lane::distance).thenComparing(l -> l.equipment().toString()));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }
}
