package io.github.alexpitcher.borderlink.core.security;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * The transient physical output state of security incidents (#65): which lanes should currently flash and sound. It is <b>not</b> the incident record
 * (that is the durable ledger event) and nothing remote depends on it; it only drives equipment in the world and is empty after a restart.
 *
 * <p>One entry per lane (keyed by the gate's equipment id) so an alarm on one lane never changes another, and a checkpoint-wide view is the
 * <em>union</em> of its lanes' entries: ending or resetting one lane cannot clear another lane's alarm. A new incident always gets the visual
 * window; the audible window is subject to the cooldown. Incidents are de-duplicated by their authoritative ledger event id, remembered in a bounded
 * window, so an A, B, A replay never rings A twice however long the cooldown has run.
 */
public final class AlarmBoard {

    public static final int REMEMBERED_INCIDENTS = 256;
    public static final int MAX_LANES = 4096;

    /** @param durationTicks how long one alarm flashes and sounds; @param cooldownTicks minimum gap between two <em>audible</em> alarms on a lane, from the start of the first */
    public record Timing(long durationTicks, long cooldownTicks) {
        public Timing { durationTicks = Math.max(1, durationTicks); cooldownTicks = Math.max(0, cooldownTicks); }
    }

    public enum Raised {
        /** New incident: the lane flashes, and sounds unless it was inside the cooldown. */
        STARTED_AUDIBLE,
        /** New incident inside the audible cooldown: flashing (visual) only. */
        STARTED_SILENT,
        /** This incident was already seen: nothing changes. */
        DUPLICATE
    }

    /** What a device bound to a lane or a checkpoint should do right now. */
    /** @param visualFrom the game time this visual window began (the activation time devices derive their flash phase from, so a zone flashes in step) */
    public record Output(boolean visual, boolean audible, SecurityAlarm.Kind kind, long visualUntil, long visualFrom) {
        public static final Output IDLE = new Output(false, false, null, 0, 0);
    }

    private static final class Entry {
        final UUID lane;
        String checkpointId;
        SecurityAlarm.Kind kind;
        long visualFrom, visualUntil, audibleUntil, quietUntil;
        Entry(UUID lane) { this.lane = lane; }
    }

    private final Map<UUID, Entry> lanes = new HashMap<>();
    private final Set<UUID> seen = new LinkedHashSet<>();

    /** @param incidentId the ledger event id (stable and unique per incident) */
    public Raised raise(UUID incidentId, UUID laneId, String checkpointId, SecurityAlarm.Kind kind, long now, Timing t) {
        Objects.requireNonNull(laneId, "laneId");
        if (incidentId != null) {
            if (seen.contains(incidentId)) return Raised.DUPLICATE;
            seen.add(incidentId);
            if (seen.size() > REMEMBERED_INCIDENTS) { Iterator<UUID> it = seen.iterator(); it.next(); it.remove(); }
        }
        if (lanes.size() >= MAX_LANES) prune(now);
        Entry e = lanes.computeIfAbsent(laneId, Entry::new);
        e.checkpointId = checkpointId == null ? "" : checkpointId;
        e.kind = kind;
        if (now >= e.visualUntil) e.visualFrom = now;   // a new window begins; an incident inside a running one extends it without moving the phase
        e.visualUntil = Math.max(e.visualUntil, now + t.durationTicks());
        if (now < e.quietUntil) return Raised.STARTED_SILENT;
        e.audibleUntil = now + t.durationTicks();
        e.quietUntil = now + Math.max(t.durationTicks(), t.cooldownTicks());
        return Raised.STARTED_AUDIBLE;
    }

    public Output forLane(UUID laneId, long now) {
        Entry e = lanes.get(laneId);
        return e == null ? Output.IDLE : output(e, now);
    }

    /** Everything any lane of this checkpoint is doing: flashing while any lane flashes (from the earliest activation), sounding while any lane sounds. */
    public Output forCheckpoint(String checkpointId, long now) {
        boolean visual = false, audible = false;
        SecurityAlarm.Kind kind = null;
        long until = 0, from = Long.MAX_VALUE;
        for (Entry e : lanes.values()) {
            if (!e.checkpointId.equals(checkpointId)) continue;
            Output o = output(e, now);
            if (!o.visual() && !o.audible()) continue;
            visual |= o.visual();
            audible |= o.audible();
            if (kind == null) kind = o.kind();
            until = Math.max(until, o.visualUntil());
            if (o.visual()) from = Math.min(from, o.visualFrom());
        }
        return !visual && !audible ? Output.IDLE : new Output(visual, audible, kind, until, visual ? from : 0);
    }

    /** Stop the sound of one lane; the flashing continues until it expires. */
    public void silenceLane(UUID laneId, long now) {
        Entry e = lanes.get(laneId);
        if (e != null) e.audibleUntil = Math.min(e.audibleUntil, now);
    }

    public void silenceCheckpoint(String checkpointId, long now) {
        for (Entry e : lanes.values()) if (e.checkpointId.equals(checkpointId)) e.audibleUntil = Math.min(e.audibleUntil, now);
    }

    /** End the transient output of one lane now (the incident record is untouched). */
    public void resetLane(UUID laneId) { lanes.remove(laneId); }

    public void resetCheckpoint(String checkpointId) { lanes.values().removeIf(e -> e.checkpointId.equals(checkpointId)); }

    public void clear() { lanes.clear(); seen.clear(); }

    public boolean anyActive(long now) {
        for (Entry e : lanes.values()) { Output o = output(e, now); if (o.visual() || o.audible()) return true; }
        return false;
    }

    private static Output output(Entry e, long now) {
        boolean visual = now < e.visualUntil, audible = now < e.audibleUntil;
        return visual || audible ? new Output(visual, audible, e.kind, e.visualUntil, e.visualFrom) : Output.IDLE;
    }

    /** Forget lanes whose output has ended (a lane that is merely in its cooldown keeps its entry so the cooldown still holds). */
    public void prune(long now) {
        List<UUID> dead = new ArrayList<>();
        for (Entry e : lanes.values()) if (now >= e.visualUntil && now >= e.audibleUntil && now >= e.quietUntil) dead.add(e.lane);
        dead.forEach(lanes::remove);
    }
}
