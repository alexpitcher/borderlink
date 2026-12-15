package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.security.DeviceBinding;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Binding, validation and permissions of the security lights and sounders (#65). Pure server-side logic over {@link BorderLinkData}; the block entities
 * only store what this accepts and re-check it, so a stale, spoofed or out-of-scope binding fails safe (no output, and visible as such).
 */
public final class SecurityDevices {

    private SecurityDevices() {}

    /** @param key message key ({@code borderlink.security.ok.*} / {@code borderlink.security.err.*}) */
    public record Result(boolean ok, String key, List<String> args) {
        static Result ok(String key, String... args) { return new Result(true, "borderlink.security.ok." + key, List.of(args)); }
        static Result fail(String key, String... args) { return new Result(false, "borderlink.security.err." + key, List.of(args)); }
    }

    public enum Status {
        UNBOUND, OK, MISSING_TARGET, OTHER_DIMENSION;

        public String translationKey() { return "borderlink.security.status." + name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** The checkpoint a gate currently enforces: the one an admin bound by hand, else the one generated for it. */
    public static Optional<String> checkpointOfGate(BorderLinkData data, UUID gate) {
        String hand = data.bms().handBoundCheckpoint(gate);
        String id = hand.isEmpty() ? AutoCheckpoints.idFor(gate) : hand;
        return data.definitions().checkpoint(id).isPresent() ? Optional.of(id) : Optional.empty();
    }

    /** The country whose authority runs the bound target (the checkpoint's authority), when the binding resolves. */
    public static Optional<String> authorityOf(BorderLinkData data, DeviceBinding b) {
        return switch (b.kind()) {
            case LANE -> {
                UUID lane = b.laneId();
                yield lane == null ? Optional.empty() : checkpointOfGate(data, lane).flatMap(cp -> data.definitions().checkpoint(cp)).map(Checkpoint::authorityCountryId);
            }
            case CHECKPOINT -> data.definitions().checkpoint(b.targetId()).map(Checkpoint::authorityCountryId);
            case NONE -> Optional.empty();
        };
    }

    /** Is this binding resolvable right now, for a device standing in {@code dimension}? Re-evaluated periodically by the device. */
    public static Status status(BorderLinkData data, String dimension, DeviceBinding b) {
        if (!b.bound()) return Status.UNBOUND;
        if (b.kind() == DeviceBinding.Kind.LANE) {
            UUID lane = b.laneId();
            Equipment gate = lane == null ? null : data.territory().equipment().get(lane).orElse(null);
            if (gate == null || !gate.type().equals(BuiltinEquipmentTypes.GATE)) return Status.MISSING_TARGET;
            if (!gate.dimension().equals(dimension)) return Status.OTHER_DIMENSION;
        } else if (b.kind() == DeviceBinding.Kind.CHECKPOINT) {
            Checkpoint cp = data.definitions().checkpoint(b.targetId()).orElse(null);
            if (cp == null) return Status.MISSING_TARGET;
            if (!dimension.isEmpty() && !NetworkScope.checkpointInDimension(data, dimension, cp)) return Status.OTHER_DIMENSION;
        }
        return authorityOf(data, b).isPresent() ? Status.OK : Status.MISSING_TARGET;
    }

    /**
     * Bind a device to a lane or a checkpoint. The actor must administer the country whose authority runs the target (so a foreign-operated checkpoint
     * is bound by its operator, not by whoever owns the land), a lane must be a registered gate in the same dimension as the device, and a checkpoint must
     * exist. Clearing ({@link DeviceBinding#NONE}) or replacing an existing binding also needs authority over the current target, or operator authority when it no longer resolves.
     */
    public static Result bind(BorderLinkData data, TerritoryService.Actor actor, String dimension, DeviceBinding current, DeviceBinding wanted, long nowMillis) {
        if (!wanted.bound()) {
            Optional<String> auth = authorityOf(data, current);
            boolean allowed = auth.isPresent() ? actor.canAdminister(auth.get()) : actor.authorized();
            if (!allowed) return Result.fail("denied");
            audit(data, actor, nowMillis, "unbound a security device", auth.stream().toList());
            return Result.ok("cleared");
        }
        // Rebinding also removes the old assignment: require authority over both ends.
        if (current.bound() && !authorityOf(data, current).map(actor::canAdminister).orElseGet(actor::authorized)) return Result.fail("denied");
        Status s = status(data, dimension, wanted);
        if (s == Status.MISSING_TARGET) return Result.fail(wanted.kind() == DeviceBinding.Kind.LANE ? "no_such_lane" : "no_such_checkpoint");
        if (s == Status.OTHER_DIMENSION) return Result.fail("other_dimension");
        String authority = authorityOf(data, wanted).orElseThrow();
        if (!actor.canAdminister(authority)) return Result.fail("denied");
        audit(data, actor, nowMillis, "bound a security device to " + wanted.kind().name().toLowerCase(java.util.Locale.ROOT) + " " + describe(data, wanted), List.of(authority));
        return Result.ok(wanted.kind() == DeviceBinding.Kind.LANE ? "bound_lane" : "bound_checkpoint", describe(data, wanted));
    }

    /** May this actor run the local controls (test, silence, reset) of a device with this binding? Needs authority over what it serves. */
    public static boolean mayControl(BorderLinkData data, TerritoryService.Actor actor, DeviceBinding b) {
        if (!b.bound()) return actor.authorized();   // an unbound device can still be tested by an administrator, to check the installation
        return authorityOf(data, b).map(actor::canAdminister).orElse(false);
    }

    public static void auditControl(BorderLinkData data, TerritoryService.Actor actor, long nowMillis, String what, DeviceBinding b) {
        audit(data, actor, nowMillis, what + " (" + describe(data, b) + ")", authorityOf(data, b).stream().toList());
    }

    /** A short human description of the target for staff (names, never passenger or document details). */
    public static String describe(BorderLinkData data, DeviceBinding b) {
        return switch (b.kind()) {
            case LANE -> checkpointOfGate(data, b.laneId() == null ? new UUID(0, 0) : b.laneId()).flatMap(cp -> data.definitions().checkpoint(cp)).map(Checkpoint::displayName)
                    .map(n -> n + " (lane " + b.targetId().substring(0, Math.min(8, b.targetId().length())) + ")").orElse("lane " + b.targetId());
            case CHECKPOINT -> data.definitions().checkpoint(b.targetId()).map(Checkpoint::displayName).orElse(b.targetId());
            case NONE -> "-";
        };
    }

    private static void audit(BorderLinkData data, TerritoryService.Actor actor, long now, String summary, List<String> countries) {
        data.territory().audit().add(now, actor.id(), actor.name(), summary, countries);
    }
}
