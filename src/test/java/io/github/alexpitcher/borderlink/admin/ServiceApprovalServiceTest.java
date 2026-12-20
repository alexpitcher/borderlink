package io.github.alexpitcher.borderlink.admin;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.admin.ServiceApprovalService.Failure;
import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.service.ServiceApprovals.State;
import io.github.alexpitcher.borderlink.core.territory.ChangeTracker.Change;
import io.github.alexpitcher.borderlink.core.territory.ChangeTracker.Kind;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ADR 0016: who may answer, what is announced, and what happens to the approvals when a country goes. */
class ServiceApprovalServiceTest {

    private static final String FR = "borderlink:france";
    private static final String UK = "borderlink:united_kingdom";
    private static final long NOW = 1_765_000_000_000L;

    private final Actor global = new Actor(UUID.randomUUID(), "Owner", true);
    private final Actor frAdmin = new Actor(UUID.randomUUID(), "Alice", false, Set.of(FR));
    private final Actor nobody = new Actor(UUID.randomUUID(), "Steve", false);
    private final BorderLinkData data = new BorderLinkData();
    private final List<Change> seen = new ArrayList<>();

    @BeforeEach
    void setUp() {
        var cat = PresetCatalog.builder()
                .datapack(new CountryPreset(new Country(FR, "France", "French", "FRA", 30, true, EntryPolicy.open()), "datapack"))
                .datapack(new CountryPreset(new Country(UK, "United Kingdom", "British", "GBR", 30, true, EntryPolicy.open()), "datapack")).build();
        assertTrue(TerritoryService.addCountry(data, cat, global, FR, NOW).ok());
        assertTrue(TerritoryService.addCountry(data, cat, global, UK, NOW).ok());
        data.setChangeSink(seen::addAll);
    }

    private List<Change> drain() { var c = List.copyOf(seen); seen.clear(); return c; }

    @Test
    void anyoneMayRequestButOnlyThatCountrysAdministratorsMayAnswer() {
        var outcome = ServiceApprovalService.request(data, "eurostar", List.of(FR, UK, "borderlink:nowhere"), "Rail Co", NOW);
        assertEquals(2, outcome.changed());
        assertEquals(List.of("borderlink:nowhere"), outcome.unknown());
        assertFalse(outcome.complete(), "an unknown country makes the request incomplete and says so");
        assertEquals(List.of(new Change(Kind.APPROVAL_REQUESTED, FR, "", "", "eurostar"), new Change(Kind.APPROVAL_REQUESTED, UK, "", "", "eurostar")), drain());

        assertEquals(Failure.UNAUTHORIZED, ServiceApprovalService.decide(data, nobody, "eurostar", FR, State.APPROVED, "", NOW).failure());
        assertEquals(Failure.UNAUTHORIZED, ServiceApprovalService.decide(data, frAdmin, "eurostar", UK, State.APPROVED, "", NOW).failure(), "France's admin cannot answer for the UK");
        assertEquals(List.of(), drain());

        assertTrue(ServiceApprovalService.decide(data, frAdmin, "eurostar", FR, State.APPROVED, "", NOW).ok());
        assertEquals(List.of(new Change(Kind.APPROVAL_APPROVED, FR, "", "", "eurostar")), drain());
        assertFalse(data.approvals().cleared("eurostar", List.of(FR, UK)));
        assertTrue(ServiceApprovalService.decide(data, global, "eurostar", UK, State.APPROVED, "", NOW).ok());
        assertTrue(data.approvals().cleared("eurostar", List.of(FR, UK)));
    }

    @Test
    void withdrawalIsAnnouncedAndUnclearsTheService() {
        ServiceApprovalService.request(data, "s", List.of(FR), "x", NOW);
        ServiceApprovalService.decide(data, global, "s", FR, State.APPROVED, "", NOW);
        drain();
        assertTrue(ServiceApprovalService.decide(data, frAdmin, "s", FR, State.WITHDRAWN, "industrial action", NOW).ok());
        assertEquals(List.of(new Change(Kind.APPROVAL_WITHDRAWN, FR, "", "", "s")), drain());
        assertFalse(data.approvals().cleared("s", List.of(FR)));
    }

    @Test
    void forgettingAServiceIsAnnouncedPerCountrySoCachesCanDropIt() {
        ServiceApprovalService.request(data, "s", List.of(FR, UK), "x", NOW);
        drain();
        assertTrue(ServiceApprovalService.clear(data, global, "s").ok());
        assertEquals(List.of(new Change(Kind.APPROVAL_REMOVED, FR, "", "", "s"), new Change(Kind.APPROVAL_REMOVED, UK, "", "", "s")), drain());
    }

    @Test
    void badAnswersAreRefusedWithAReason() {
        ServiceApprovalService.request(data, "s", List.of(FR), "x", NOW);
        assertEquals(Failure.NOT_FOUND, ServiceApprovalService.decide(data, global, "s", UK, State.APPROVED, "", NOW).failure());
        assertEquals(Failure.BAD_TRANSITION, ServiceApprovalService.decide(data, global, "s", FR, State.WITHDRAWN, "", NOW).failure());
        assertEquals(Failure.UNKNOWN_COUNTRY, ServiceApprovalService.decide(data, global, "s", "borderlink:nowhere", State.APPROVED, "", NOW).failure());
        assertEquals(Failure.BAD_SERVICE, ServiceApprovalService.decide(data, global, "", FR, State.APPROVED, "", NOW).failure());
    }

    @Test
    void onlyAGlobalAdministratorClearsAServiceAndDeletingACountryDropsItsApprovals() {
        ServiceApprovalService.request(data, "s", List.of(FR, UK), "x", NOW);
        assertEquals(Failure.UNAUTHORIZED, ServiceApprovalService.clear(data, frAdmin, "s").failure());
        assertTrue(TerritoryService.removeCountry(data, global, UK, NOW).ok());
        assertEquals(List.of(FR), data.approvals().forService("s").stream().map(a -> a.countryId()).toList());
        assertTrue(ServiceApprovalService.clear(data, global, "s").ok());
        assertEquals(0, data.approvals().size());
    }
}
