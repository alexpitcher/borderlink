package io.github.alexpitcher.borderlink.core.gate;

import io.github.alexpitcher.borderlink.core.territory.Assignment;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Why a gate does or does not work, in a form a builder can act on: what is wrong, and the one thing to do about it. Pure, so every case is
 * tested; the block entity gathers the {@link Facts}, and the chat/command output turns the {@link Finding}s into translated lines.
 *
 * <p>Each finding has a translation key {@code borderlink.diag.<problem>} and, when there is something to do, a second key
 * {@code borderlink.diag.fix.<problem>}; {@code args} fill the {@code %s} of the first.
 */
public final class GateDiagnosis {

    private GateDiagnosis() {}

    public enum Severity { ERROR, WARN, INFO, OK }

    /** @param key the problem's key (without the {@code borderlink.diag.} prefix); {@code fix} is true when a fix text exists for it */
    public record Finding(Severity severity, String key, boolean fix, List<String> args) {}

    /**
     * @param registered      the gate has an identity in the equipment registry (it registers on its first tick)
     * @param assignment      what the territory map and the gate's settings say; null when not registered
     * @param checkpointId    what the reader is bound to ("" = unbound)
     * @param autoBound       the binding was generated from the territory map (not set by hand)
     * @param checkpointKnown the bound checkpoint exists in the definitions (irrelevant when unbound)
     * @param laneValid       the doors and reader form a complete lane
     * @param laneProblem     why not, when {@code laneValid} is false
     * @param phase           the controller's phase
     * @param facility        the name of the facility the lane is in ("" = none)
     * @param laneNumber      its number there (0 = none)
     * @param origin          display name of the country travellers come from (for a crossing)
     * @param destination     display name of the country they go to (for a crossing)
     * @param authority       display name of the country that runs it (for a crossing)
     * @param location        display name of the country it stands in ("" = none)
     */
    public record Facts(boolean registered, Assignment assignment, String checkpointId, boolean autoBound, boolean checkpointKnown,
                        boolean laneValid, String laneProblem, GatePhase phase, String facility, int laneNumber,
                        String origin, String destination, String authority, String location) {}

    /** Findings, most serious first. A gate with nothing wrong ends with a single OK line that says what it does. */
    public static List<Finding> diagnose(Facts f) {
        List<Finding> out = new ArrayList<>();
        if (!f.laneValid()) out.add(new Finding(Severity.ERROR, "lane_invalid", true, List.of(f.laneProblem() == null ? "" : f.laneProblem())));
        if (!f.registered()) {
            out.add(new Finding(Severity.WARN, "not_registered", true, List.of()));
        } else if (f.checkpointId().isEmpty()) {
            if (f.assignment() instanceof Assignment.Unassigned u) {
                switch (u.reason()) {
                    case OUTSIDE_ANY_COUNTRY -> out.add(new Finding(Severity.ERROR, "outside", true, List.of()));
                    case NEEDS_DIRECTION -> out.add(new Finding(Severity.WARN, "needs_direction", true, List.of(f.location())));
                    case INVALID_SETTING -> out.add(new Finding(Severity.ERROR, "invalid_setting", true, List.of(f.location())));
                    case UNKNOWN_TYPE -> out.add(new Finding(Severity.ERROR, "unknown_type", false, List.of()));
                }
            } else if (f.laneValid()) {
                out.add(new Finding(Severity.WARN, "not_bound_yet", true, List.of()));
            }
        } else if (!f.checkpointKnown()) {
            out.add(new Finding(Severity.ERROR, "checkpoint_missing", true, List.of(f.checkpointId())));
        }
        if (f.laneValid() && f.registered() && !f.checkpointId().isEmpty() && f.checkpointKnown()) {
            if (f.phase() == GatePhase.OUT_OF_SERVICE) out.add(new Finding(Severity.WARN, "out_of_service", true, List.of()));
            if (f.autoBound() && f.facility().isEmpty()) out.add(new Finding(Severity.WARN, "no_facility", true, List.of()));
        }
        boolean problem = out.stream().anyMatch(x -> x.severity() == Severity.ERROR || x.severity() == Severity.WARN);
        if (f.registered() && !f.checkpointId().isEmpty() && f.checkpointKnown()) {
            out.add(new Finding(Severity.INFO, f.autoBound() ? "bound_auto" : "bound_hand", false, List.of(f.checkpointId())));
        }
        if (f.laneNumber() > 0 && !f.facility().isEmpty()) out.add(new Finding(Severity.INFO, "facility", false, List.of(f.facility(), String.valueOf(f.laneNumber()))));
        if (!problem && f.registered() && !f.checkpointId().isEmpty()) {
            out.add(new Finding(Severity.OK, "working", false, List.of(f.origin(), f.destination(), f.authority())));
        }
        out.sort(Comparator.comparingInt(x -> x.severity().ordinal()));   // stable: ERRORs, WARNs, INFOs, then the OK line
        return out;
    }

    /** True when something needs a builder's attention. */
    public static boolean hasProblem(List<Finding> findings) {
        return findings.stream().anyMatch(x -> x.severity() == Severity.ERROR || x.severity() == Severity.WARN);
    }
}
