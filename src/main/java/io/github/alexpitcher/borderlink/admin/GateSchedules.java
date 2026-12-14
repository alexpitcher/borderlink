package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.gate.GateSchedule;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.List;
import java.util.UUID;

/** Setting or clearing a gate's daily opening hours, with the change written to the audit log. */
public final class GateSchedules {

    private GateSchedules() {}

    /** @param schedule the new hours, or null to clear them @return true when something changed */
    public static boolean set(BorderLinkData data, UUID actor, String actorName, UUID equipmentId, GateSchedule schedule, long nowMillisUtc) {
        if (!data.bms().setSchedule(equipmentId, schedule)) return false;
        var eq = data.territory().equipment().get(equipmentId);
        String where = eq.map(e -> e.x() + "," + e.y() + "," + e.z()).orElse("?");
        String location = eq.flatMap(e -> io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes.locationOf(data.territory().map(), e)).orElse("");
        data.territory().audit().add(nowMillisUtc, actor, actorName, "gate " + equipmentId.toString().substring(0, 8) + " at " + where
                + (schedule == null ? ": opening hours cleared" : ": opening hours set to " + schedule.text() + " (game clock)"), location.isEmpty() ? List.of() : List.of(location));
        return true;
    }
}
