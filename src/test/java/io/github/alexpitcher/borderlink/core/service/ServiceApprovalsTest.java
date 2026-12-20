package io.github.alexpitcher.borderlink.core.service;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.service.ServiceApprovals.Result;
import io.github.alexpitcher.borderlink.core.service.ServiceApprovals.State;
import java.util.List;
import org.junit.jupiter.api.Test;

class ServiceApprovalsTest {

    private final ServiceApprovals a = new ServiceApprovals();

    @Test
    void aRequestCreatesOneRecordPerCountryAndIsNotCleared() {
        assertEquals(2, a.request("eurostar", List.of("fr", "uk"), "Rail Co", 100));
        assertEquals(List.of("fr", "uk"), a.forService("eurostar").stream().map(ServiceApprovals.Approval::countryId).toList());
        assertEquals(State.REQUESTED, a.get("eurostar", "fr").orElseThrow().state());
        assertFalse(a.cleared("eurostar", List.of("fr", "uk")));
        assertEquals(0, a.request("eurostar", List.of("fr", "uk"), "Rail Co", 200), "asking again changes nothing");
    }

    @Test
    void aServiceMayEnterACountryOnlyWhileThatCountryApproved() {
        assertFalse(a.mayEnter("s", "fr"), "never asked");
        a.request("s", List.of("fr", "uk"), "x", 1);
        assertFalse(a.mayEnter("s", "fr"), "requested only");
        a.decide("s", "fr", State.APPROVED, "A", 2, "");
        assertTrue(a.mayEnter("s", "fr"));
        assertFalse(a.mayEnter("s", "uk"), "another country's approval does not count");
        a.decide("s", "uk", State.DENIED, "A", 2, "");
        assertFalse(a.mayEnter("s", "uk"));
        a.decide("s", "fr", State.WITHDRAWN, "A", 3, "");
        assertFalse(a.mayEnter("s", "fr"));
    }

    @Test
    void aServiceIsClearedOnlyWhenEveryCountryApproved() {
        a.request("s", List.of("fr", "uk"), "x", 1);
        assertEquals(Result.OK, a.decide("s", "fr", State.APPROVED, "Alice", 5, "fine"));
        assertFalse(a.cleared("s", List.of("fr", "uk")));
        assertEquals(Result.OK, a.decide("s", "uk", State.APPROVED, "Bob", 6, ""));
        assertTrue(a.cleared("s", List.of("fr", "uk")));
        assertFalse(a.cleared("unknown", List.of("fr")));
        assertFalse(a.cleared("s", List.of()), "no required countries is never cleared");
    }

    @Test
    void clearanceIsJudgedAgainstTheWholeRouteNotJustTheRecordsThatHappenToExist() {
        a.request("s", List.of("fr"), "x", 1);
        a.decide("s", "fr", State.APPROVED, "Alice", 2, "");
        assertTrue(a.cleared("s", List.of("fr")));
        assertFalse(a.cleared("s", List.of("fr", "uk")), "the route now also crosses the UK, which was never asked");
    }

    @Test
    void aFullStoreDropsCountriesAndSaysSoInsteadOfClearingThePartialRoute() {
        for (int i = 0; i < ServiceApprovals.MAX - 1; i++) a.request("filler" + i, List.of("fr"), "x", 1);
        a.request("s", List.of("fr", "uk"), "x", 2);
        assertEquals(List.of("uk"), a.missing("s", List.of("fr", "uk")), "the UK got no record");
        a.decide("s", "fr", State.APPROVED, "Alice", 3, "");
        assertFalse(a.cleared("s", List.of("fr", "uk")), "one approval of a partly stored request must not clear the route");
        assertFalse(a.mayEnter("s", "uk"));
    }

    @Test
    void withdrawalUnclearsAndALaterRequestReopensIt() {
        a.request("s", List.of("fr"), "x", 1);
        a.decide("s", "fr", State.APPROVED, "Alice", 5, "");
        assertEquals(Result.OK, a.decide("s", "fr", State.WITHDRAWN, "Alice", 9, "strike"));
        assertFalse(a.cleared("s", List.of("fr")));
        assertEquals("strike", a.get("s", "fr").orElseThrow().reason());
        assertEquals(1, a.request("s", List.of("fr"), "x", 20));
        assertEquals(State.REQUESTED, a.get("s", "fr").orElseThrow().state());
    }

    @Test
    void aRequestNeverUndoesAnApproval() {
        a.request("s", List.of("fr"), "x", 1);
        a.decide("s", "fr", State.APPROVED, "Alice", 5, "");
        assertEquals(0, a.request("s", List.of("fr"), "x", 9));
        assertEquals(State.APPROVED, a.get("s", "fr").orElseThrow().state());
    }

    @Test
    void onlyTheDefinedTransitionsAreAllowed() {
        a.request("s", List.of("fr"), "x", 1);
        assertEquals(Result.BAD_TRANSITION, a.decide("s", "fr", State.WITHDRAWN, "A", 2, ""), "cannot withdraw what was never approved");
        assertEquals(Result.BAD_TRANSITION, a.decide("s", "fr", State.REQUESTED, "A", 2, ""));
        assertEquals(Result.OK, a.decide("s", "fr", State.DENIED, "A", 3, ""));
        assertEquals(Result.UNCHANGED, a.decide("s", "fr", State.DENIED, "A", 4, ""));
        assertEquals(Result.OK, a.decide("s", "fr", State.APPROVED, "A", 5, "changed our mind"));
        assertEquals(Result.NOT_FOUND, a.decide("s", "uk", State.APPROVED, "A", 5, ""));
    }

    @Test
    void badIdsAndLimitsAreRefused() {
        assertEquals(0, a.request("", List.of("fr"), "x", 1));
        assertEquals(0, a.request("x".repeat(65), List.of("fr"), "x", 1));
        assertEquals(0, a.size());
        for (int i = 0; i < ServiceApprovals.MAX + 5; i++) a.request("s" + i, List.of("fr"), "x", 1);
        assertEquals(ServiceApprovals.MAX, a.size());
    }

    @Test
    void reasonIsTrimmedAndCapped() {
        a.request("s", List.of("fr"), "x", 1);
        a.decide("s", "fr", State.DENIED, "A", 2, "  " + "r".repeat(300) + "  ");
        assertEquals(120, a.get("s", "fr").orElseThrow().reason().length());
    }

    @Test
    void clearingAServiceOrCountryForgetsItsRecords() {
        a.request("s1", List.of("fr", "uk"), "x", 1);
        a.request("s2", List.of("fr"), "x", 1);
        assertEquals(2, a.clear("s1"));
        assertEquals(1, a.removeCountry("fr"));
        assertEquals(0, a.size());
    }

    @Test
    void everyChangeNotifiesAndBumpsTheVersion() {
        int[] n = {0};
        a.setChangeListener(() -> n[0]++);
        a.request("s", List.of("fr"), "x", 1);
        a.decide("s", "fr", State.APPROVED, "A", 2, "");
        a.decide("s", "fr", State.APPROVED, "A", 3, "");   // unchanged: silent
        assertEquals(2, n[0]);
        assertEquals(2, a.version());
    }
}
