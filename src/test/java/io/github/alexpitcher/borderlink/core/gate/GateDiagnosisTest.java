package io.github.alexpitcher.borderlink.core.gate;

import io.github.alexpitcher.borderlink.core.gate.GateDiagnosis.Facts;
import io.github.alexpitcher.borderlink.core.gate.GateDiagnosis.Finding;
import io.github.alexpitcher.borderlink.core.gate.GateDiagnosis.Severity;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every reason a gate may not work maps to one finding that says what to do; a working gate says what it does. */
class GateDiagnosisTest {

    private static final Assignment CROSSING = new Assignment.Crossing("a", "a", Clearance.ENTRY, "b", "a", LaneMode.ALL, Assignment.Basis.ADMIN_SETTING);

    private static Facts working() {
        return new Facts(true, CROSSING, "borderlink:gate/x", true, true, true, "", GatePhase.IDLE, "Terminal 1", 2, "B", "A", "A", "A");
    }

    private static Facts with(Facts f, java.util.function.UnaryOperator<Builder> edit) { return edit.apply(new Builder(f)).build(); }

    /** Tiny wither for the record, so each test changes one fact. */
    private static final class Builder {
        boolean registered; Assignment assignment; String checkpointId; boolean autoBound, checkpointKnown, laneValid; String laneProblem; GatePhase phase;
        String facility; int laneNumber; String origin, destination, authority, location;
        Builder(Facts f) { registered = f.registered(); assignment = f.assignment(); checkpointId = f.checkpointId(); autoBound = f.autoBound(); checkpointKnown = f.checkpointKnown();
            laneValid = f.laneValid(); laneProblem = f.laneProblem(); phase = f.phase(); facility = f.facility(); laneNumber = f.laneNumber(); origin = f.origin(); destination = f.destination();
            authority = f.authority(); location = f.location(); }
        Facts build() { return new Facts(registered, assignment, checkpointId, autoBound, checkpointKnown, laneValid, laneProblem, phase, facility, laneNumber, origin, destination, authority, location); }
    }

    private static List<String> keys(Facts f) { return GateDiagnosis.diagnose(f).stream().map(Finding::key).toList(); }

    @Test
    void aWorkingGateHasNoProblemAndSaysWhatItDoes() {
        var findings = GateDiagnosis.diagnose(working());
        assertFalse(GateDiagnosis.hasProblem(findings));
        assertEquals("working", findings.get(findings.size() - 1).key());
        assertEquals(List.of("B", "A", "A"), findings.get(findings.size() - 1).args());
        assertTrue(keys(working()).contains("bound_auto") && keys(working()).contains("facility"));
    }

    @Test
    void anInvalidLaneIsTheFirstErrorAndCarriesTheReason() {
        var f = GateDiagnosis.diagnose(with(working(), b -> { b.laneValid = false; b.laneProblem = "no gate door beside the reader"; b.checkpointId = ""; b.assignment = CROSSING; return b; }));
        assertEquals(Severity.ERROR, f.get(0).severity());
        assertEquals("lane_invalid", f.get(0).key());
        assertEquals(List.of("no gate door beside the reader"), f.get(0).args());
        assertTrue(f.get(0).fix());
        assertTrue(GateDiagnosis.hasProblem(f));
    }

    @Test
    void anUnboundGateSaysWhyAccordingToTheTerritoryMap() {
        assertEquals("outside", keys(with(working(), b -> { b.checkpointId = ""; b.assignment = new Assignment.Unassigned(Assignment.Reason.OUTSIDE_ANY_COUNTRY, ""); return b; })).get(0));
        assertEquals("needs_direction", keys(with(working(), b -> { b.checkpointId = ""; b.assignment = new Assignment.Unassigned(Assignment.Reason.NEEDS_DIRECTION, "a"); return b; })).get(0));
        assertEquals("invalid_setting", keys(with(working(), b -> { b.checkpointId = ""; b.assignment = new Assignment.Unassigned(Assignment.Reason.INVALID_SETTING, "a"); return b; })).get(0));
        assertEquals("not_bound_yet", keys(with(working(), b -> { b.checkpointId = ""; return b; })).get(0), "assigned but not bound yet: it binds within a second");
        assertEquals("not_registered", keys(with(working(), b -> { b.registered = false; b.assignment = null; b.checkpointId = ""; return b; })).get(0));
    }

    @Test
    void aBindingToACheckpointThatDoesNotExistIsAnError() {
        var f = GateDiagnosis.diagnose(with(working(), b -> { b.checkpointKnown = false; b.autoBound = false; return b; }));
        assertEquals("checkpoint_missing", f.get(0).key());
        assertEquals(List.of("borderlink:gate/x"), f.get(0).args());
        assertFalse(f.stream().anyMatch(x -> x.severity() == Severity.OK), "a gate that cannot work is never reported as working");
    }

    @Test
    void outOfServiceAndMissingFacilityAreWarningsOnAnOtherwiseBoundGate() {
        assertTrue(keys(with(working(), b -> { b.phase = GatePhase.OUT_OF_SERVICE; return b; })).contains("out_of_service"));
        assertTrue(keys(with(working(), b -> { b.facility = ""; b.laneNumber = 0; return b; })).contains("no_facility"));
        assertFalse(keys(with(working(), b -> { b.autoBound = false; b.facility = ""; b.laneNumber = 0; return b; })).contains("no_facility"), "a hand-bound gate has no facility by design");
        assertTrue(keys(with(working(), b -> { b.autoBound = false; return b; })).contains("bound_hand"));
    }

    @Test
    void findingsAreOrderedMostSeriousFirst() {
        var f = GateDiagnosis.diagnose(with(working(), b -> { b.phase = GatePhase.OUT_OF_SERVICE; b.laneValid = false; b.laneProblem = "x"; return b; }));
        for (int i = 1; i < f.size(); i++) assertTrue(f.get(i - 1).severity().ordinal() <= f.get(i).severity().ordinal());
    }
}
