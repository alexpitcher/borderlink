package io.github.alexpitcher.borderlink.core.security;

import java.util.Locale;
import java.util.UUID;

/**
 * What a security device (light or sounder) listens to (#65). Devices are <b>unbound by default</b> and only ever bound explicitly, by someone
 * authorised, to exactly one gate lane (by its stable equipment id) or to one checkpoint (by its id). There is no "nearest lane" guessing.
 * A lane-bound device reacts only to its lane; a checkpoint-bound device deliberately reacts to every lane of that checkpoint.
 */
public record DeviceBinding(Kind kind, String targetId) {

    public enum Kind { NONE, LANE, CHECKPOINT }

    public static final DeviceBinding NONE = new DeviceBinding(Kind.NONE, "");

    public DeviceBinding {
        kind = kind == null ? Kind.NONE : kind;
        targetId = kind == Kind.NONE || targetId == null ? "" : targetId;
    }

    public static DeviceBinding lane(UUID gateEquipmentId) { return new DeviceBinding(Kind.LANE, gateEquipmentId.toString()); }

    /** A lane binding from the id a client sent; anything that is not a UUID is no binding at all (never an exception). */
    public static DeviceBinding kindOfId(Kind kind, String id) {
        if (kind == Kind.LANE) {
            try { return lane(UUID.fromString(id)); } catch (IllegalArgumentException e) { return NONE; }
        }
        return NONE;
    }

    public static DeviceBinding checkpoint(String checkpointId) { return new DeviceBinding(Kind.CHECKPOINT, checkpointId); }

    public boolean bound() { return kind != Kind.NONE && !targetId.isEmpty(); }

    /** The lane's equipment id, or null when this is not a (well-formed) lane binding. */
    public UUID laneId() {
        if (kind != Kind.LANE) return null;
        try { return UUID.fromString(targetId); } catch (IllegalArgumentException e) { return null; }
    }

    /** What this binding asks of its device right now, from the transient incident board. A malformed or unbound binding never asks anything. */
    public AlarmBoard.Output outputAt(AlarmBoard board, long now) {
        return switch (kind) {
            case LANE -> laneId() == null ? AlarmBoard.Output.IDLE : board.forLane(laneId(), now);
            case CHECKPOINT -> targetId.isEmpty() ? AlarmBoard.Output.IDLE : board.forCheckpoint(targetId, now);
            case NONE -> AlarmBoard.Output.IDLE;
        };
    }

    public String key() { return kind.name().toLowerCase(Locale.ROOT); }

    public static Kind kindOf(String key) {
        try { return Kind.valueOf(key.toUpperCase(Locale.ROOT)); } catch (RuntimeException e) { return Kind.NONE; }
    }
}
