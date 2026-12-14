package io.github.alexpitcher.borderlink.core.booth;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.booth.Choreography.Frame;
import io.github.alexpitcher.borderlink.core.booth.Choreography.Plan;
import io.github.alexpitcher.borderlink.core.booth.Choreography.Stage;
import org.junit.jupiter.api.Test;

class ChoreographyTest {

    private static final BoothTimings T = BoothTimings.defaults();

    @Test
    void theStagesRunInOrderAndCoverTheWholeInspection() {
        Plan p = Plan.accepted(T);
        Stage last = Stage.IDLE;
        int[] seen = new int[Stage.values().length];
        for (int age = 0; age < p.total(); age++) {
            Frame f = Choreography.at(p, age);
            assertTrue(f.stage().ordinal() >= last.ordinal() || last == Stage.IDLE, "stages never go backwards (age " + age + ")");
            last = f.stage();
            seen[f.stage().ordinal()]++;
            assertTrue(f.visible());
        }
        assertEquals(T.handoverTicks(), seen[Stage.HANDOVER.ordinal()]);
        assertEquals(T.inspectTicks(), seen[Stage.INSPECT.ordinal()]);
        assertEquals(T.stampTicks(), seen[Stage.STAMP.ordinal()]);
        assertEquals(T.giveBackTicks(), seen[Stage.GIVE_BACK.ordinal()]);
        assertFalse(Choreography.at(p, -1).visible());
        assertFalse(Choreography.at(p, p.total()).visible());
    }

    @Test
    void theLaneTimingsAreExactlyTheChoreographyBoundaries() {
        Plan p = Plan.accepted(T);
        assertEquals(T.processingTicks(), p.handover() + p.inspect(), "the decision falls where the stamp stage begins");
        assertEquals(Stage.INSPECT, Choreography.at(p, T.processingTicks() - 1).stage());
        assertEquals(Stage.STAMP, Choreography.at(p, T.processingTicks()).stage());
        assertEquals(T.totalTicks(), p.total());
        assertEquals(T.releaseDelayTicks(), p.stamp() + p.giveBack());
    }

    @Test
    void thePassportTravelsOutAndBackAndEveryPoseStaysInRange() {
        Plan p = Plan.accepted(T);
        float prevCarry = 0;
        boolean outbound = true;
        for (float age = 0; age < p.total(); age += 0.25F) {
            Frame f = Choreography.at(p, age);
            for (float v : new float[]{f.carry(), f.reach(), f.pages(), f.flip(), f.lookDown(), f.raise(), f.engage()}) assertTrue(v >= -1e-4F && v <= 1F + 1e-4F, "pose in range at " + age + ": " + f);
            if (f.stage() == Stage.GIVE_BACK) outbound = false;
            assertTrue(outbound ? f.carry() >= prevCarry - 1e-4F : f.carry() <= prevCarry + 1e-4F, "carry is monotonic each way at " + age);
            prevCarry = f.carry();
        }
        Frame end = Choreography.at(p, p.total() - 0.01F);
        assertTrue(end.carry() < 0.01F, "the passport is back with the passenger at the end");
        assertEquals(0, Choreography.at(p, 0).carry(), 1e-4F);
    }

    @Test
    void thePoseIsContinuousAcrossEveryStageBoundary() {
        Plan p = Plan.accepted(T);
        for (int boundary : new int[]{p.handover(), p.handover() + p.inspect(), p.handover() + p.inspect() + p.stamp()}) {
            Frame a = Choreography.at(p, boundary - 0.001F), b = Choreography.at(p, boundary);
            assertEquals(a.carry(), b.carry(), 0.02F, "carry at " + boundary);
            assertEquals(a.reach(), b.reach(), 0.05F, "reach at " + boundary);
            assertEquals(a.pages(), b.pages(), 0.05F, "pages at " + boundary);
            assertEquals(a.lookDown(), b.lookDown(), 0.05F, "head at " + boundary);
            assertEquals(a.engage(), b.engage(), 0.05F, "stamp hand at " + boundary);
        }
    }

    @Test
    void theStampLandsOnceAndStaysOnThePage() {
        Plan p = Plan.accepted(T);
        float impact = p.impactAge();
        assertTrue(impact > p.handover() + p.inspect() && impact < p.handover() + p.inspect() + p.stamp());
        assertFalse(Choreography.at(p, impact - 0.5F).marked());
        assertTrue(Choreography.at(p, impact + 0.5F).marked());
        assertTrue(Choreography.at(p, p.total() - 1).marked(), "the mark is still there as the passport goes back");
        float peak = 0;
        for (float age = p.handover() + p.inspect(); age < impact; age += 0.25F) peak = Math.max(peak, Choreography.at(p, age).raise());
        assertEquals(1F, peak, 0.02F, "the arm is raised before it comes down");
        assertEquals(0F, Choreography.at(p, impact + 0.5F).raise(), 0.05F, "and it is down at the impact");
    }

    @Test
    void aQuickRefusalSkipsTheInspectionButKeepsTheStampAndTheReturn() {
        Plan p = Plan.quickRefusal(T);
        assertEquals(0, p.inspect());
        assertEquals(T.handoverTicks() + T.stampTicks() + T.giveBackTicks(), p.total());
        boolean sawInspect = false;
        for (int age = 0; age < p.total(); age++) sawInspect |= Choreography.at(p, age).stage() == Stage.INSPECT;
        assertFalse(sawInspect);
        assertTrue(Choreography.at(p, p.total() - 1).marked());
    }

    @Test
    void timingsAreValidatedAndFeedTheLaneTimings() {
        assertThrows(IllegalArgumentException.class, () -> new BoothTimings(1, 10, 10, 10));
        assertThrows(IllegalArgumentException.class, () -> new BoothTimings(10, 0, 10, 10));
        var lane = T.applyTo(io.github.alexpitcher.borderlink.core.gate.GateTimings.defaults());
        assertEquals(T.totalTicks(), lane.preAdmitTicks(), "the officer's whole inspection happens in front of the entry door");
        assertEquals(BoothTimings.CHAMBER_CHECK_TICKS, lane.processingTicks(), "a person has seen the passport: the chamber only runs a short last check");
        assertEquals(0, lane.releaseDelayTicks());
        assertEquals(io.github.alexpitcher.borderlink.core.gate.GateTimings.defaults().doorTicks(), lane.doorTicks());
    }
}
