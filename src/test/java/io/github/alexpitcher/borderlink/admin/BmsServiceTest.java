package io.github.alexpitcher.borderlink.admin;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.*;
import io.github.alexpitcher.borderlink.core.model.*;
import io.github.alexpitcher.borderlink.core.territory.*;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BmsServiceTest {

    static final String OW = "minecraft:overworld", FR = "x:fr", DE = "x:de", UK = "x:uk";
    static final long NOW = 1_800_000_000_000L;
    static final BmsService.Env ENV = new BmsService.Env(NOW, 100_000L, e -> "IDLE");

    final Actor server = new Actor(UUID.randomUUID(), "Op", true);
    final Actor fr = new Actor(UUID.randomUUID(), "Marie", false, Set.of(FR));
    final Actor de = new Actor(UUID.randomUUID(), "Hans", false, Set.of(DE));
    final Actor nobody = new Actor(UUID.randomUUID(), "Steve", false);
    BorderLinkData data;
    UUID frGate, deGate;

    @BeforeAll static void services() { BorderLinkServices.startServer(EquipmentTypes.withBuiltins()); }
    @AfterAll static void stop() { BorderLinkServices.stopServer(); }

    static Country c(String id, String n, String code) { return new Country(id, n, n + "n", code, 30, true, EntryPolicy.open()); }

    @BeforeEach void setUp() {
        data = new BorderLinkData();
        data.setDefinitions(Definitions.EMPTY.withCountry(c(FR, "France", "FRA")).withCountry(c(DE, "Germany", "DEU")).withCountry(c(UK, "United Kingdom", "GBR")));
        // France 0..99, Germany 100..199 along x; a French gate at x=95 (France side) run by France, a German gate at x=105 run by Germany
        data.territory().map().applyBatch(List.of(new Edit.Add(FR, OW, new Rect(0, 0, 99, 99)), new Edit.Add(DE, OW, new Rect(100, 0, 199, 99))), 0, id -> true);
        var f = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 95, 64, 10, UUID::randomUUID);
        var d = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 105, 64, 10, UUID::randomUUID);
        data.territory().equipment().update(f.withSetting(new GateSetting(Direction.DEPARTURE, DE, "", LaneMode.ALL)));
        data.territory().equipment().update(d.withSetting(new GateSetting(Direction.ARRIVAL, FR, "", LaneMode.ALL)));
        frGate = f.id();
        deGate = d.id();
    }

    BorderEvent ev(Outcome o, String authority, String player, long time) {
        return new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "", Clearance.ENTRY, o, o == Outcome.CLEARED ? "" : "document_expired",
                UUID.nameUUIDFromBytes(player.getBytes()), player, null, "", "", authority, "cp", "Gate", null, FR, DE, time, false);
    }

    BmsResponse ask(Actor a, BmsRequest r) { return BmsService.handle(data, a, r, ENV); }

    @Test void anOrdinaryPlayerIsRefusedEverythingAndNothingChanges() {
        data.ledger().add(ev(Outcome.CLEARED, FR, "a", NOW), BorderLedger.Retention.UNLIMITED, NOW);
        for (BmsRequest r : List.of(new BmsRequest.Overview(), new BmsRequest.Events(EventQuery.all(0, 10)), new BmsRequest.Visitors(EventQuery.all(0, 10)),
                new BmsRequest.Profiles("", 0, 10), new BmsRequest.Profile(UUID.randomUUID()), new BmsRequest.Passports("", 0, 0, 10),
                new BmsRequest.Revoke(UUID.randomUUID(), ""), new BmsRequest.Checkpoints(), new BmsRequest.SetOps(frGate, BmsState.Ops.CLOSED),
                new BmsRequest.Reset(frGate), new BmsRequest.FacilityOps(UUID.randomUUID(), BmsState.Ops.CLOSED), new BmsRequest.FacilityReset(UUID.randomUUID()), new BmsRequest.Audit(0, 10), new BmsRequest.Export(EventQuery.all(0, 10), 0),
                new BmsRequest.SetNotifications(Set.of(BmsState.NotifyKind.REFUSAL)))) {
            var resp = ask(nobody, r);
            assertTrue(resp instanceof BmsResponse.Ack a && !a.ok() && a.key().equals("borderlink.bms.err.unauthorized"), r.toString());
        }
        assertEquals(BmsState.Ops.NORMAL, data.bms().opsOf(frGate));
        assertTrue(data.bms().allNotifications().isEmpty());
        assertTrue(data.territory().audit().all().isEmpty());
    }

    @Test void registersAreScopedToTheCountryWhoseAuthorityRanTheCheckpoint() {
        data.ledger().add(ev(Outcome.CLEARED, FR, "a", NOW), BorderLedger.Retention.UNLIMITED, NOW);
        data.ledger().add(ev(Outcome.REFUSED, FR, "b", NOW), BorderLedger.Retention.UNLIMITED, NOW);
        data.ledger().add(ev(Outcome.REFUSED, DE, "c", NOW), BorderLedger.Retention.UNLIMITED, NOW);
        assertEquals(2, ((BmsResponse.Events) ask(fr, new BmsRequest.Events(EventQuery.all(0, 50)))).page().total());
        assertEquals(1, ((BmsResponse.Events) ask(de, new BmsRequest.Events(EventQuery.all(0, 50)))).page().total());
        assertEquals(3, ((BmsResponse.Events) ask(server, new BmsRequest.Events(EventQuery.all(0, 50)))).page().total());
        // a country filter cannot widen the scope
        assertEquals(0, ((BmsResponse.Events) ask(fr, new BmsRequest.Events(EventQuery.all(0, 50).withCountry(DE)))).page().rows().stream().filter(e -> e.authorityCountryId().equals(DE)).count());
        var visitors = (BmsResponse.Visitors) ask(fr, new BmsRequest.Visitors(EventQuery.all(0, 50)));
        assertEquals(1, visitors.page().total(), "only a successful clearance makes someone a visitor; b was refused");
        var overview = (BmsResponse.Overview) ask(fr, new BmsRequest.Overview());
        assertEquals(2, overview.stats().total());
        assertEquals(Set.of(FR), overview.countries().keySet(), "only the viewer's own countries are named");
    }

    @Test void aPageNeverExceedsTheLimitAndExportIsPagedAndScoped() {
        for (int i = 0; i < 260; i++) data.ledger().add(ev(Outcome.CLEARED, FR, "p" + i, NOW - i), BorderLedger.Retention.UNLIMITED, NOW);
        data.ledger().add(ev(Outcome.CLEARED, DE, "secret", NOW), BorderLedger.Retention.UNLIMITED, NOW);
        var page = (BmsResponse.Events) ask(fr, new BmsRequest.Events(EventQuery.all(0, 100_000)));
        assertEquals(EventQuery.MAX_LIMIT, page.page().rows().size());
        var first = (BmsResponse.ExportChunk) ask(fr, new BmsRequest.Export(EventQuery.all(0, 1), 0));
        assertEquals(260, first.total());
        assertFalse(first.done());
        assertTrue(first.csv().startsWith(Csv.HEADER));
        assertFalse(first.csv().contains("secret"));
        var second = (BmsResponse.ExportChunk) ask(fr, new BmsRequest.Export(EventQuery.all(0, 1), first.next()));
        assertTrue(second.done());
        assertFalse(second.csv().startsWith(Csv.HEADER), "header only once");
        assertEquals(1, data.territory().audit().latestVisibleTo(10, false, Set.of(FR)).stream().filter(a -> a.summary().contains("exported")).count(), "an export is audited once, on its first page");
    }

    @Test void anExportIsAStableSnapshotWhileEventsArriveAndAreRetired() {
        for (int i = 0; i < 450; i++) data.ledger().add(ev(Outcome.CLEARED, FR, "p" + i, NOW - 1000 + i), BorderLedger.Retention.UNLIMITED, NOW);
        Set<String> expected = new java.util.HashSet<>(data.ledger().matching(Scope.of(false, Set.of(FR)), EventQuery.all(0, 1), 10_000).stream().map(e -> e.id().toString()).toList());
        var chunks = new java.util.ArrayList<BmsResponse.ExportChunk>();
        var c = (BmsResponse.ExportChunk) ask(fr, new BmsRequest.Export(EventQuery.all(0, 1), 0));
        chunks.add(c);
        // 30 new events arrive (they would shift every later offset of a live query) and the oldest 100 are retired by retention
        for (int i = 0; i < 30; i++) data.ledger().add(ev(Outcome.CLEARED, FR, "late" + i, NOW + i), new BorderLedger.Retention(380, 0), NOW);
        while (!c.done()) { c = (BmsResponse.ExportChunk) ask(fr, new BmsRequest.Export(EventQuery.all(0, 1), c.next())); chunks.add(c); }
        var ids = new java.util.ArrayList<String>();
        for (var ch : chunks) for (String line : ch.csv().split("\r\n")) if (!line.startsWith("event_id") && !line.isEmpty()) ids.add(line.substring(0, 36));
        assertEquals(450, ids.size());
        assertEquals(expected, new java.util.HashSet<>(ids), "exactly the rows that matched when the export started: none skipped, none duplicated, none added");
        assertEquals(ids.size(), new java.util.HashSet<>(ids).size());
        assertEquals(450, chunks.get(0).total());
        assertFalse(chunks.get(0).capped());
        // no snapshot to continue: an honest failure, never a guess
        var lost = ask(fr, new BmsRequest.Export(EventQuery.all(0, 1), 200));
        assertTrue(lost instanceof BmsResponse.Ack a && !a.ok() && a.key().equals("borderlink.bms.err.export_expired"));
        // closing the screen drops a half-read export; a narrower scope cannot continue another scope's snapshot
        ask(server, new BmsRequest.Export(EventQuery.all(0, 1), 0));
        BmsService.endSession(server.id());
        assertTrue(ask(server, new BmsRequest.Export(EventQuery.all(0, 1), 200)) instanceof BmsResponse.Ack a2 && !a2.ok());
        var asFrance = new Actor(server.id(), "Op", false, Set.of(FR));
        ask(server, new BmsRequest.Export(EventQuery.all(0, 1), 0));
        assertTrue(ask(asFrance, new BmsRequest.Export(EventQuery.all(0, 1), 200)) instanceof BmsResponse.Ack a3 && !a3.ok(), "the scope changed mid-export");
    }

    @Test void anExportLargerThanTheCapIsFlaggedNotSilentlyCut() {
        for (int i = 0; i < BmsService.MAX_EXPORT_ROWS + 5; i++) data.ledger().add(ev(Outcome.CLEARED, FR, "p" + i, NOW - i), BorderLedger.Retention.UNLIMITED, NOW);
        var c = (BmsResponse.ExportChunk) ask(server, new BmsRequest.Export(EventQuery.all(0, 1), 0));
        assertEquals(BmsService.MAX_EXPORT_ROWS, c.total());
        assertTrue(c.capped());
        BmsService.endSession(server.id());
    }

    @Test void gatesListOnlyWhatTheViewerRuns() {
        var f = (BmsResponse.Gates) ask(fr, new BmsRequest.Checkpoints());
        assertEquals(1, f.gates().size());
        assertEquals(frGate, f.gates().get(0).equipment());
        var all = (BmsResponse.Gates) ask(server, new BmsRequest.Checkpoints());
        assertEquals(2, all.gates().size());
    }

    @Test void remoteClosureReopeningMaintenanceAndResetAreScopedAndAudited() {
        assertTrue(((BmsResponse.Ack) ask(fr, new BmsRequest.SetOps(frGate, BmsState.Ops.CLOSED))).ok());
        assertEquals(BmsState.Ops.CLOSED, data.bms().opsOf(frGate));
        assertFalse(((BmsResponse.Ack) ask(fr, new BmsRequest.SetOps(frGate, BmsState.Ops.CLOSED))).ok(), "no change");
        var foreign = (BmsResponse.Ack) ask(fr, new BmsRequest.SetOps(deGate, BmsState.Ops.CLOSED));
        assertFalse(foreign.ok());
        assertEquals("borderlink.bms.err.unknown_gate", foreign.key(), "a foreign gate is not even confirmed to exist");
        assertEquals(BmsState.Ops.NORMAL, data.bms().opsOf(deGate));
        assertFalse(((BmsResponse.Ack) ask(fr, new BmsRequest.Reset(deGate))).ok());
        assertFalse(data.bms().resetPending(deGate));
        assertTrue(((BmsResponse.Ack) ask(fr, new BmsRequest.Reset(frGate))).ok());
        assertTrue(data.bms().resetPending(frGate));
        assertTrue(((BmsResponse.Ack) ask(fr, new BmsRequest.SetOps(frGate, BmsState.Ops.MAINTENANCE))).ok());
        assertTrue(((BmsResponse.Ack) ask(server, new BmsRequest.SetOps(frGate, BmsState.Ops.NORMAL))).ok(), "a server administrator may operate any gate");
        var live = (BmsResponse.Gates) ask(fr, new BmsRequest.Checkpoints());
        assertEquals(BmsState.Ops.NORMAL, live.gates().get(0).ops());
        var audit = (BmsResponse.AuditPage) ask(fr, new BmsRequest.Audit(0, 50));
        assertTrue(audit.page().rows().stream().anyMatch(a -> a.summary().contains("closed")));
        var deAudit = (BmsResponse.AuditPage) ask(de, new BmsRequest.Audit(0, 50));
        assertTrue(deAudit.page().rows().isEmpty(), "Germany does not see France's administrative history");
    }

    @Test void passportsAreScopedAndOnlyTheIssuingCountryMayRevoke() {
        UUID holder = UUID.randomUUID();
        var p = data.passports().issue(UUID.randomUUID(), holder, "Alice", data.definitions().country(FR).orElseThrow(), 1_000L).orElseThrow();
        assertEquals(1, ((BmsResponse.Passports) ask(fr, new BmsRequest.Passports("", 0, 0, 10))).page().total());
        assertEquals(0, ((BmsResponse.Passports) ask(de, new BmsRequest.Passports("", 0, 0, 10))).page().total());
        assertEquals(1, ((BmsResponse.Passports) ask(server, new BmsRequest.Passports("ali", 1, 0, 10))).page().total());
        var refused = (BmsResponse.Ack) ask(de, new BmsRequest.Revoke(p.id(), "x"));
        assertFalse(refused.ok());
        var missing = (BmsResponse.Ack) ask(de, new BmsRequest.Revoke(UUID.randomUUID(), "x"));
        assertEquals(missing, refused, "a foreign passport and a passport that does not exist get the identical answer");
        assertEquals(PassportStatus.ACTIVE, data.passports().get(p.id()).orElseThrow().status());
        var ok = (BmsResponse.Ack) ask(fr, new BmsRequest.Revoke(p.id(), "lost"));
        assertTrue(ok.ok(), ok.key());
        assertEquals(PassportStatus.REVOKED, data.passports().get(p.id()).orElseThrow().status());
        assertEquals("lost", data.passports().get(p.id()).orElseThrow().statusNote());
        assertFalse(((BmsResponse.Ack) ask(fr, new BmsRequest.Revoke(p.id(), ""))).ok(), "already revoked");
        assertEquals(1, ((BmsResponse.Passports) ask(fr, new BmsRequest.Passports("", 2, 0, 10))).page().total(), "now listed as not valid");
    }

    @Test void profilesCombineEventsAndPassportsWithinScope() {
        UUID alice = UUID.nameUUIDFromBytes("alice".getBytes());
        data.passports().issue(UUID.randomUUID(), alice, "alice", data.definitions().country(FR).orElseThrow(), 1_000L);
        data.ledger().add(ev(Outcome.CLEARED, FR, "alice", NOW), BorderLedger.Retention.UNLIMITED, NOW);
        data.ledger().add(ev(Outcome.REFUSED, DE, "alice", NOW - 5), BorderLedger.Retention.UNLIMITED, NOW);
        var list = (BmsResponse.People) ask(fr, new BmsRequest.Profiles("ALI", 0, 10));
        assertEquals(1, list.page().total());
        assertEquals(1, list.page().rows().get(0).events(), "only France's record of her");
        var d = (BmsResponse.ProfileDetail) ask(fr, new BmsRequest.Profile(alice));
        assertEquals(1, d.cleared());
        assertEquals(0, d.refused());
        assertEquals(1, d.passports().size());
        var deView = ask(de, new BmsRequest.Profile(alice));
        assertTrue(deView instanceof BmsResponse.ProfileDetail dd && dd.refused() == 1 && dd.cleared() == 0 && dd.passports().isEmpty());
        assertTrue(ask(fr, new BmsRequest.Profile(UUID.randomUUID())) instanceof BmsResponse.Ack a && !a.ok());
    }

    io.github.alexpitcher.borderlink.core.immigration.Authorization auth(String issuer, UUID holder, String name) {
        return new io.github.alexpitcher.borderlink.core.immigration.Authorization(UUID.randomUUID(), io.github.alexpitcher.borderlink.core.immigration.AuthKind.ETA, issuer, holder, name, UK,
                NOW - 1000, NOW - 1000, NOW + 100_000, 30, 1, 0, List.of(), 0, "", "", 1);
    }

    @Test void travelAuthorizationsAreListedAndRevokedOnlyByTheIssuingCountry() {
        UUID alice = UUID.nameUUIDFromBytes("alice".getBytes());
        var a = auth(FR, alice, "alice");
        var b = auth(DE, alice, "alice");
        data.immigration().authorizations().add(a);
        data.immigration().authorizations().add(b);
        assertEquals(1, ((BmsResponse.Authorizations) ask(fr, new BmsRequest.Authorizations("", 0, 0, 10))).page().total());
        assertEquals(2, ((BmsResponse.Authorizations) ask(server, new BmsRequest.Authorizations("ali", 1, 0, 10))).page().total());
        assertEquals(0, ((BmsResponse.Authorizations) ask(server, new BmsRequest.Authorizations("", 2, 0, 10))).page().total());
        var refused = (BmsResponse.Ack) ask(de, new BmsRequest.RevokeAuthorization(a.id(), "fraud"));
        assertEquals(refused, ask(de, new BmsRequest.RevokeAuthorization(UUID.randomUUID(), "fraud")), "foreign and missing are indistinguishable");
        assertFalse(refused.ok());
        var noReason = (BmsResponse.Ack) ask(fr, new BmsRequest.RevokeAuthorization(a.id(), ""));
        assertFalse(noReason.ok(), "a reason is required");
        assertEquals("borderlink.bms.err.reason_needed", noReason.key(), "and the screen is told so, not 'no such authorization'");
        assertTrue(data.immigration().authorizations().get(a.id()).orElseThrow().revokedAt() == 0, "nothing changed");
        assertTrue(((BmsResponse.Ack) ask(fr, new BmsRequest.RevokeAuthorization(a.id(), "fraud"))).ok());
        assertTrue(data.immigration().authorizations().get(a.id()).orElseThrow().revokedAt() > 0);
        assertEquals("borderlink.bms.err.auth_not_valid", ((BmsResponse.Ack) ask(fr, new BmsRequest.RevokeAuthorization(a.id(), "again"))).key());
        assertEquals("borderlink.bms.err.unknown_authorization", refused.key());
        assertEquals(1, ((BmsResponse.Authorizations) ask(fr, new BmsRequest.Authorizations("", 2, 0, 10))).page().total(), "now not usable");
        var profile = (BmsResponse.ProfileDetail) ask(fr, new BmsRequest.Profile(alice));
        assertEquals(1, profile.authorizations().size(), "France sees only its own authorization of her");
        assertEquals(FR, profile.authorizations().get(0).issuerCountryId());
    }

    @Test void possibleOverstaysAreEvidenceAwareAndScoped() {
        UUID alice = UUID.nameUUIDFromBytes("alice".getBytes());
        long stayEnded = NOW - 1000;
        data.ledger().add(ev(Outcome.CLEARED, FR, "alice", NOW - 5000).withDecision(1, "visa_free:country:x:uk", null, stayEnded), BorderLedger.Retention.UNLIMITED, NOW);
        var alerts = (BmsResponse.Alerts) ask(fr, new BmsRequest.Alerts(0, 10));
        assertEquals(1, alerts.page().total());
        assertEquals(0, ((BmsResponse.Alerts) ask(de, new BmsRequest.Alerts(0, 10))).page().total(), "Germany cannot see France's record");
        assertEquals(1, ((BmsResponse.Overview) ask(fr, new BmsRequest.Overview())).possibleOverstays());
        assertEquals(1, ((BmsResponse.ProfileDetail) ask(fr, new BmsRequest.Profile(alice))).alerts().size());
        // a later cleared event (any authority) is evidence of movement: no alert, and the stay that has not ended raises none either
        data.ledger().add(ev(Outcome.CLEARED, DE, "alice", NOW - 10), BorderLedger.Retention.UNLIMITED, NOW);
        assertEquals(0, ((BmsResponse.Alerts) ask(fr, new BmsRequest.Alerts(0, 10))).page().total());
        // refusals and interruptions are not evidence of leaving
        data.ledger().add(ev(Outcome.CLEARED, FR, "bob", NOW - 5000).withDecision(1, "x", null, NOW - 1), BorderLedger.Retention.UNLIMITED, NOW);
        data.ledger().add(ev(Outcome.REFUSED, FR, "bob", NOW - 4000), BorderLedger.Retention.UNLIMITED, NOW);
        assertEquals(1, ((BmsResponse.Alerts) ask(fr, new BmsRequest.Alerts(0, 10))).page().total());
        data.ledger().add(ev(Outcome.CLEARED, FR, "carol", NOW - 5000).withDecision(1, "x", null, NOW + 50_000), BorderLedger.Retention.UNLIMITED, NOW);
        assertEquals(1, ((BmsResponse.Alerts) ask(fr, new BmsRequest.Alerts(0, 10))).page().total(), "a stay still running is not an overstay");
    }

    @Test void aHandBoundGateIsMonitoredUnderItsOwnCheckpointAndScopedToItsAuthority() {
        // a datapack checkpoint France runs, bound by hand to a gate that stands in Germany (so the map would classify it differently)
        var cp = new Checkpoint("pack:gare", "Gare (datapack)", FR, UK, FR, Set.of(), false);
        data.setDefinitions(data.definitions().withCheckpoint(cp));
        var eq = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 150, 64, 50, UUID::randomUUID);
        assertEquals(2, ((BmsResponse.Gates) ask(server, new BmsRequest.Checkpoints())).gates().size(), "not listed before the gate reports its binding");
        assertTrue(data.bms().setHandBound(eq.id(), "pack:gare"));
        assertFalse(data.bms().setHandBound(eq.id(), "pack:gare"), "unchanged");
        data.ledger().add(new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "", Clearance.DEPARTURE, Outcome.CLEARED, "", UUID.randomUUID(), "al", null, "", "", FR, "pack:gare", "Gare (datapack)", eq.id(), FR, UK, NOW - 10, false),
                BorderLedger.Retention.UNLIMITED, NOW);
        var frGates = ((BmsResponse.Gates) ask(fr, new BmsRequest.Checkpoints())).gates();
        var row = frGates.stream().filter(g -> g.equipment().equals(eq.id())).findFirst().orElseThrow();
        assertEquals("Gare (datapack)", row.name());
        assertEquals(FR, row.authority());
        assertEquals(1, row.cleared7d(), "counted under the bound checkpoint, not a generated id");
        assertTrue(((BmsResponse.Gates) ask(de, new BmsRequest.Checkpoints())).gates().stream().noneMatch(g -> g.equipment().equals(eq.id())), "Germany does not run it");
        assertTrue(((BmsResponse.Ack) ask(fr, new BmsRequest.SetOps(eq.id(), BmsState.Ops.CLOSED))).ok());
        assertFalse(((BmsResponse.Ack) ask(de, new BmsRequest.SetOps(eq.id(), BmsState.Ops.NORMAL))).ok());
        assertEquals(BmsState.Ops.CLOSED, data.bms().opsOf(eq.id()));
        data.bms().setHandBound(eq.id(), "");
        assertTrue(((BmsResponse.Gates) ask(fr, new BmsRequest.Checkpoints())).gates().stream().noneMatch(g -> g.equipment().equals(eq.id())), "no longer hand-bound and not a territory crossing");
    }

    @Test void notificationChoicesAreStoredPerAdministrator() {
        ask(fr, new BmsRequest.SetNotifications(Set.of(BmsState.NotifyKind.REFUSAL, BmsState.NotifyKind.GATE_STATE)));
        assertEquals(Set.of(BmsState.NotifyKind.REFUSAL, BmsState.NotifyKind.GATE_STATE), data.bms().notificationsOf(fr.id()));
        assertEquals(Set.of(), data.bms().notificationsOf(de.id()));
        assertEquals(Set.of(BmsState.NotifyKind.REFUSAL, BmsState.NotifyKind.GATE_STATE), ((BmsResponse.Notifications) ask(fr, new BmsRequest.GetNotifications())).kinds());
    }

    private UUID facilityWith(String country, UUID... gates) {
        var f = data.territory().facilities().create(country, OW, "Test", false, UUID::randomUUID);
        for (UUID g : gates) data.territory().facilities().join(g, f.id());
        return f.id();
    }

    @Test void theGateListPagesThroughEveryGateWithoutLosingOrRepeatingAny() {
        java.util.Set<UUID> expected = new java.util.HashSet<>();
        expected.add(frGate);
        for (int i = 0; i < 120; i++) {
            var g = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 10 + (i % 80), 64, 20 + i / 80 * 3, UUID::randomUUID);
            data.territory().equipment().update(g.withSetting(new GateSetting(Direction.DEPARTURE, DE, "", LaneMode.ALL)));
            expected.add(g.id());
        }
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        int offset = 0, pages = 0;
        while (true) {
            var page = (BmsResponse.Gates) ask(fr, new BmsRequest.Checkpoints(offset));
            assertEquals(121, page.total());
            assertEquals(offset, page.offset());
            assertTrue(page.gates().size() <= BmsResponse.Gates.PAGE);
            for (var row : page.gates()) assertTrue(seen.add(row.equipment()), "repeated " + row.equipment());
            pages++;
            if (!page.truncated()) break;
            offset += page.gates().size();
        }
        assertEquals(expected, seen);
        assertEquals(3, pages);
        assertEquals(0, ((BmsResponse.Gates) ask(fr, new BmsRequest.Checkpoints(10_000))).gates().size(), "past the end is an empty page, not an error");
    }

    @Test void aFacilitysLanesSitTogetherInNumberOrder() {
        var a = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 50, 64, 10, UUID::randomUUID);
        data.territory().equipment().update(a.withSetting(new GateSetting(Direction.DEPARTURE, DE, "", LaneMode.ALL)));
        facilityWith(FR, frGate, a.id());
        var rows = ((BmsResponse.Gates) ask(fr, new BmsRequest.Checkpoints())).gates();
        assertEquals("Test", rows.get(0).facility());
        assertEquals(1, rows.get(0).number());
        assertEquals(2, rows.get(1).number());
    }

    @Test void aWholeFacilityCanBeClosedReopenedAndResetByItsAuthorityAndAudited() {
        var a = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 50, 64, 10, UUID::randomUUID);
        data.territory().equipment().update(a.withSetting(new GateSetting(Direction.DEPARTURE, DE, "", LaneMode.ALL)));
        UUID fac = facilityWith(FR, frGate, a.id());
        assertTrue(((BmsResponse.Ack) ask(fr, new BmsRequest.FacilityOps(fac, BmsState.Ops.CLOSED))).ok());
        assertEquals(BmsState.Ops.CLOSED, data.bms().opsOf(frGate));
        assertEquals(BmsState.Ops.CLOSED, data.bms().opsOf(a.id()));
        assertTrue(((BmsResponse.Ack) ask(fr, new BmsRequest.FacilityReset(fac))).ok());
        assertTrue(data.bms().resetPending(frGate) && data.bms().resetPending(a.id()));
        assertTrue(((BmsResponse.Ack) ask(fr, new BmsRequest.FacilityOps(fac, BmsState.Ops.NORMAL))).ok());
        assertEquals(BmsState.Ops.NORMAL, data.bms().opsOf(a.id()));
        assertFalse(data.territory().audit().all().isEmpty(), "a facility-wide change is audited");
    }

    @Test void aFacilityOperationIsAllOrNothingAndNeverCrossesCountries() {
        UUID mixed = facilityWith(FR, frGate, deGate);           // one lane run by France, one by Germany
        var denied = (BmsResponse.Ack) ask(fr, new BmsRequest.FacilityOps(mixed, BmsState.Ops.CLOSED));
        assertFalse(denied.ok());
        assertEquals("borderlink.bms.err.facility_scope", denied.key());
        assertEquals(BmsState.Ops.NORMAL, data.bms().opsOf(frGate), "not even the lane France runs is changed");
        assertEquals(BmsState.Ops.NORMAL, data.bms().opsOf(deGate));
        assertFalse(((BmsResponse.Ack) ask(fr, new BmsRequest.FacilityReset(mixed))).ok());
        assertFalse(data.bms().resetPending(frGate));
        assertTrue(((BmsResponse.Ack) ask(server, new BmsRequest.FacilityOps(mixed, BmsState.Ops.CLOSED))).ok(), "an operator may");
        assertEquals("borderlink.bms.err.unknown_facility", ((BmsResponse.Ack) ask(server, new BmsRequest.FacilityOps(UUID.randomUUID(), BmsState.Ops.CLOSED))).key());
    }
}
