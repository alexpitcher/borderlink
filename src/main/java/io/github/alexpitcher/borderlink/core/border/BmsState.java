package io.github.alexpitcher.borderlink.core.border;

import io.github.alexpitcher.borderlink.core.gate.GateSchedule;

import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Administrative state the Border Management System keeps next to the register: the operating override of each gate, pending
 * safe-reset requests, and each administrator's notification choices. Pure; persisted by the data layer.
 *
 * <p>The override is the <em>administrative</em> status of a checkpoint and survives restarts. The gate reads it every tick and
 * follows it (see {@code BlockEntityGateReader}); a reset request is consumed once by the gate it names.
 */
public final class BmsState {

    /** Administrative operating state of one gate. */
    public enum Ops { NORMAL, CLOSED, MAINTENANCE }

    /** What a notification can be about. */
    public enum NotifyKind { REFUSAL, INTERRUPTED, ABANDONED, GATE_STATE, SECURITY }

    /** @param byName who set it (a snapshot), @param sinceMillisUtc when */
    public record Override(Ops state, String byName, long sinceMillisUtc) {}

    private final Map<UUID, Override> overrides = new LinkedHashMap<>();
    private final Map<UUID, GateSchedule> schedules = new LinkedHashMap<>();
    private final Set<UUID> resets = new HashSet<>();
    private final Map<UUID, String> handBound = new LinkedHashMap<>();
    private final Map<UUID, Set<NotifyKind>> notifications = new HashMap<>();
    private long stamp;
    private Runnable onChange = () -> {};

    public void setChangeListener(Runnable r) { onChange = r == null ? () -> {} : r; }

    /** Increases whenever anything a gate cares about changes, so gates can check cheaply once per tick. */
    public long stamp() { return stamp; }

    public Ops opsOf(UUID equipmentId) {
        Override o = equipmentId == null ? null : overrides.get(equipmentId);
        return o == null ? Ops.NORMAL : o.state();
    }

    public Optional<Override> overrideOf(UUID equipmentId) { return Optional.ofNullable(overrides.get(equipmentId)); }

    public Map<UUID, Override> overrides() { return Map.copyOf(overrides); }

    /** @return true when the state actually changed. */
    public boolean setOps(UUID equipmentId, Ops state, String byName, long nowMillisUtc) {
        if (opsOf(equipmentId) == state) return false;
        if (state == Ops.NORMAL) overrides.remove(equipmentId);
        else overrides.put(equipmentId, new Override(state, byName == null ? "" : byName, nowMillisUtc));
        stamp++;
        onChange.run();
        return true;
    }

    /** Restore from storage without notifying. */
    public void restoreOverride(UUID equipmentId, Override o) { if (o.state() != Ops.NORMAL) overrides.put(equipmentId, o); }

    /**
     * Gates bound to a checkpoint by hand (command or datapack): the territory registry cannot classify them, so the gate reports
     * its binding here and the BMS can list and operate it like any other crossing. Persisted, so a gate in an unloaded chunk is
     * still monitored after a restart.
     *
     * @param checkpointId the bound checkpoint, or empty to remove the entry (the gate is territory-bound now, or unbound)
     * @return true when the record changed
     */
    public boolean setHandBound(UUID equipmentId, String checkpointId) {
        String next = checkpointId == null ? "" : checkpointId;
        if (next.isEmpty()) { if (handBound.remove(equipmentId) == null) return false; }
        else if (next.equals(handBound.put(equipmentId, next))) return false;
        onChange.run();
        return true;
    }

    public String handBoundCheckpoint(UUID equipmentId) { return handBound.getOrDefault(equipmentId, ""); }

    public Map<UUID, String> handBound() { return Map.copyOf(handBound); }

    /** Restore from storage without notifying. */
    public void restoreHandBound(UUID equipmentId, String checkpointId) { if (!checkpointId.isEmpty()) handBound.put(equipmentId, checkpointId); }

    public void forget(UUID equipmentId) {
        boolean changed = overrides.remove(equipmentId) != null | handBound.remove(equipmentId) != null | schedules.remove(equipmentId) != null;
        resets.remove(equipmentId);
        if (changed) { stamp++; onChange.run(); }
    }

    // ------------------------------------------------------------------ opening schedules

    public Optional<GateSchedule> scheduleOf(UUID equipmentId) { return Optional.ofNullable(equipmentId == null ? null : schedules.get(equipmentId)); }

    public Map<UUID, GateSchedule> schedules() { return Map.copyOf(schedules); }

    /** @param schedule the daily opening window, or null to clear it @return true when the record changed */
    public boolean setSchedule(UUID equipmentId, GateSchedule schedule) {
        if (schedule == null) { if (schedules.remove(equipmentId) == null) return false; }
        else if (schedule.equals(schedules.put(equipmentId, schedule))) return false;
        stamp++;
        onChange.run();
        return true;
    }

    /** Restore from storage without notifying. */
    public void restoreSchedule(UUID equipmentId, GateSchedule schedule) { schedules.put(equipmentId, schedule); }

    /** Ask a gate to drop its transaction and walk everyone out through the entry. Transient: not persisted. */
    public void requestReset(UUID equipmentId) { resets.add(equipmentId); stamp++; }

    /** Whether a reset is pending for the gate, clearing it. */
    public boolean consumeReset(UUID equipmentId) { return resets.remove(equipmentId); }

    public boolean resetPending(UUID equipmentId) { return resets.contains(equipmentId); }

    // ------------------------------------------------------------------ notifications

    public Set<NotifyKind> notificationsOf(UUID admin) {
        Set<NotifyKind> s = notifications.get(admin);
        return s == null ? Set.of() : Set.copyOf(s);
    }

    public Map<UUID, Set<NotifyKind>> allNotifications() { return Map.copyOf(notifications); }

    public void setNotifications(UUID admin, Collection<NotifyKind> kinds) {
        Set<NotifyKind> next = kinds.isEmpty() ? EnumSet.noneOf(NotifyKind.class) : EnumSet.copyOf(kinds);
        if (next.isEmpty()) { if (notifications.remove(admin) == null) return; }
        else if (next.equals(notifications.get(admin))) return;
        else notifications.put(admin, next);
        onChange.run();
    }

    public void restoreNotifications(UUID admin, Collection<NotifyKind> kinds) { if (!kinds.isEmpty()) notifications.put(admin, EnumSet.copyOf(kinds)); }
}
