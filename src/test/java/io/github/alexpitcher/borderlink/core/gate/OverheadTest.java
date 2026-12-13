package io.github.alexpitcher.borderlink.core.gate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The overhead indicator shows only real controller state, and links by geometry or not at all. */
class OverheadTest {

    @Test
    void everyPhaseMapsToAPublicState() {
        for (GatePhase p : GatePhase.values()) {
            OverheadState s = OverheadState.of(p, Status.READY);
            assertTrue(s != OverheadState.UNLINKED && s != OverheadState.AMBIGUOUS, p + " must not read as a link problem");
        }
        assertEquals(OverheadState.AVAILABLE, OverheadState.of(GatePhase.IDLE, Status.READY));
        assertEquals(OverheadState.EMERGENCY, OverheadState.of(GatePhase.EMERGENCY, Status.EMERGENCY));
        for (GatePhase p : List.of(GatePhase.ADMITTING, GatePhase.SECURING, GatePhase.PROCESSING, GatePhase.OPENING_EXIT,
                GatePhase.EXIT_OPEN, GatePhase.OPENING_RETURN, GatePhase.RETURN_OPEN, GatePhase.RESETTING)) {
            assertEquals(OverheadState.IN_USE, OverheadState.of(p, Status.CHECKING), p.name());
        }
    }

    @Test
    void closedAndFaultAreDistinct() {
        assertEquals(OverheadState.CLOSED, OverheadState.of(GatePhase.OUT_OF_SERVICE, Status.CLOSED_BY_ADMIN));
        assertEquals(OverheadState.CLOSED, OverheadState.of(GatePhase.OUT_OF_SERVICE, Status.MAINTENANCE));
        assertEquals(OverheadState.FAULT, OverheadState.of(GatePhase.OUT_OF_SERVICE, Status.OUT_OF_SERVICE));
    }

    @Test
    void unreadableSyncedStateIsAFaultNeverAvailable() {
        assertEquals(OverheadState.FAULT, OverheadState.ofSynced("", Status.READY));
        assertEquals(OverheadState.FAULT, OverheadState.ofSynced("NOT_A_PHASE", Status.READY));
        assertEquals(OverheadState.FAULT, OverheadState.ofSynced(null, Status.READY));
        assertEquals(OverheadState.AVAILABLE, OverheadState.ofSynced("IDLE", Status.READY));
    }

    @Test
    void refusalReasonNeverReachesThePublicState() {
        // a denial status key during a normal phase is just "in use": no reason, nothing about the passenger
        assertEquals(OverheadState.IN_USE, OverheadState.of(GatePhase.OPENING_RETURN, "borderlink.denial.expired"));
    }

    private static OverheadLink.Candidate lane(String id, int x, int z, int dx, int dz) {
        return new OverheadLink.Candidate(id, 64, dx, dz, List.of(new OverheadLink.Column(x, z), new OverheadLink.Column(x + dx, z + dz)));
    }

    @Test
    void linksToTheOneLaneBelowFacingTheApproach() {
        var r = OverheadLink.resolve(10, 68, 20, -1, 0, List.of(lane("a", 10, 20, 1, 0), lane("b", 10, 23, 1, 0)));
        assertEquals(OverheadLink.Kind.LINKED, r.kind());
        assertEquals("a", r.id());
    }

    @Test
    void neverBindsToANeighbour() {
        // directly above no lane, although lane b is one block away
        var r = OverheadLink.resolve(10, 68, 21, -1, 0, List.of(lane("a", 10, 20, 1, 0), lane("b", 10, 22, 1, 0)));
        assertEquals(OverheadLink.Kind.UNLINKED, r.kind());
        assertEquals(OverheadState.UNLINKED, r.state(OverheadState.AVAILABLE));
    }

    @Test
    void twoLanesBelowIsAmbiguous() {
        var r = OverheadLink.resolve(10, 68, 20, -1, 0, List.of(lane("a", 10, 20, 1, 0), lane("b", 10, 20, 1, 0)));
        assertEquals(OverheadLink.Kind.AMBIGUOUS, r.kind());
        assertEquals(OverheadState.AMBIGUOUS, r.state(OverheadState.AVAILABLE));
    }

    @Test
    void aDisplayFacingTheExitSideSaysNoEntryWhateverTheLaneState() {
        var r = OverheadLink.resolve(10, 68, 20, 1, 0, List.of(lane("a", 10, 20, 1, 0)));
        assertEquals(OverheadLink.Kind.REAR, r.kind());
        for (OverheadState s : OverheadState.values()) assertEquals(OverheadState.NO_ENTRY, r.state(s));
    }

    @Test
    void aDisplayFacingAcrossTheLaneStillRefusesToGuess() {
        var r = OverheadLink.resolve(10, 68, 20, 0, 1, List.of(lane("a", 10, 20, 1, 0)));
        assertEquals(OverheadLink.Kind.AMBIGUOUS, r.kind());
    }

    @Test
    void heightWindow() {
        List<OverheadLink.Candidate> l = List.of(lane("a", 10, 20, 1, 0));
        assertEquals(OverheadLink.Kind.UNLINKED, OverheadLink.resolve(10, 65, 20, -1, 0, l).kind(), "too low (in the doors)");
        assertEquals(OverheadLink.Kind.LINKED, OverheadLink.resolve(10, 66, 20, -1, 0, l).kind());
        assertEquals(OverheadLink.Kind.LINKED, OverheadLink.resolve(10, 72, 20, -1, 0, l).kind());
        assertEquals(OverheadLink.Kind.UNLINKED, OverheadLink.resolve(10, 73, 20, -1, 0, l).kind(), "a different storey");
    }

    @Test
    void noLanesAtAllIsUnlinked() {
        assertEquals(OverheadLink.Kind.UNLINKED, OverheadLink.resolve(0, 70, 0, 0, 1, List.of()).kind());
    }

    /** The overhead sign shows one or two short words, never a sentence: every translation of every state stays short enough for the panel. */
    @org.junit.jupiter.api.Test
    void everyPublicWordIsShort() throws Exception {
        for (String lang : new String[]{"en_us", "fr_fr", "de_de"}) {
            var path = java.nio.file.Path.of("src/main/resources/assets/borderlink/lang/" + lang + ".json");
            var json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(path)).getAsJsonObject();
            for (OverheadState st : OverheadState.values()) {
                String w = json.get("borderlink.overhead." + st.name().toLowerCase(java.util.Locale.ROOT)).getAsString();
                org.junit.jupiter.api.Assertions.assertTrue(w.length() <= 10, lang + " " + st + ": '" + w + "' is too long for the panel");
                org.junit.jupiter.api.Assertions.assertTrue(w.split(" ").length <= 2, lang + " " + st + " should be one or two words");
            }
        }
    }
}
