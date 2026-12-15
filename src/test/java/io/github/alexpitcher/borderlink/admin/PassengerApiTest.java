package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.BorderLedger;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import io.github.alexpitcher.borderlink.core.immigration.Preset;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.model.*;
import io.github.alexpitcher.borderlink.core.registry.Documents;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The passenger's own surface: booklet, kiosk lifecycle, holder-only access, history preservation. */
class PassengerApiTest {
    static final String FR = "x:fr", DE = "x:de";
    static final long NOW = 1_800_000_000_000L, DAY = 86_400_000L, T = 24_000L * 10;
    final BorderLinkData data = new BorderLinkData();
    final UUID alice = UUID.randomUUID(), mallory = UUID.randomUUID();

    PassengerApiTest() {
        Definitions d = Definitions.EMPTY;
        for (String id : new String[]{FR, DE}) d = d.withCountry(new Country(id, id.substring(2).toUpperCase() + "land", id.substring(2).toUpperCase() + "ish", id.substring(2).toUpperCase() + "X", 100, true, EntryPolicy.open()));
        data.setDefinitions(d);
    }

    PassengerApi.Ctx ctx(UUID who, String name, long tick, String kiosk) {
        return new PassengerApi.Ctx(data, who, name, NOW, tick, kiosk, "minecraft:overworld", 0, 0, true);
    }

    static CompoundTag arg(UUID passport) { CompoundTag t = new CompoundTag(); t.putUUID("passport", passport); return t; }

    static String key(List<PassengerApi.Out> out) {
        return out.stream().filter(o -> o.kind() == PassengerApi.Kind.ACK).map(o -> o.body().getString("key")).findFirst().orElse("");
    }

    PassportRecord apply(UUID who, String country, long tick) {
        var out = PassengerApi.kiosk(ctx(who, "P", tick, country), "k_apply", new CompoundTag());
        assertEquals("borderlink.pass.ok.issued", key(out));
        return out.get(0).granted();
    }

    BorderEvent event(UUID who, Clearance c, Outcome o, String authority, long at) {
        return new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "", c, o, "", who, "P", null, "", "", authority, "cp", "Checkpoint", null, "x:a", "x:b", at, false);
    }

    @Test void aCopiedOrForeignPassportOpensNothing() {
        PassportRecord p = apply(alice, FR, T);
        assertEquals("borderlink.pass.err.not_yours", key(PassengerApi.book(ctx(mallory, "M", T, ""), "book", arg(p.id()))));
        assertEquals("borderlink.pass.err.not_yours", key(PassengerApi.book(ctx(mallory, "M", T, ""), "book", arg(UUID.randomUUID()))), "unknown looks identical to someone else's");
        assertEquals("borderlink.pass.err.not_yours", key(PassengerApi.book(ctx(mallory, "M", T, ""), "book", new CompoundTag())));
        var mine = PassengerApi.book(ctx(alice, "P", T, ""), "book", arg(p.id()));
        assertEquals("book", mine.get(0).body().getString("type"));
    }

    @Test void anotherPlayersTravelRecordsAndReceiptsAreNeverReturned() {
        PassportRecord p = apply(alice, FR, T);
        BorderEvent e = event(alice, Clearance.ENTRY, Outcome.CLEARED, FR, NOW);
        data.ledger().add(e, BorderLedger.Retention.UNLIMITED, NOW);
        CompoundTag r = arg(p.id()); r.putUUID("event", e.id());
        assertEquals("receipt", PassengerApi.book(ctx(alice, "P", T, ""), "receipt", r).get(0).body().getString("type"));
        PassportRecord mp = apply(mallory, DE, T);
        CompoundTag stolen = arg(mp.id()); stolen.putUUID("event", e.id());
        assertEquals("borderlink.pass.err.no_receipt", key(PassengerApi.book(ctx(mallory, "M", T, ""), "receipt", stolen)));
        var travel = PassengerApi.book(ctx(mallory, "M", T, ""), "travel", arg(mp.id())).get(0).body().getCompound("travel");
        assertEquals(0, travel.getInt("total"));
    }

    @Test void printingAReceiptIsHolderOnlyAndSnapshotsOnlyTheHoldersOwnEvent() {
        PassportRecord p = apply(alice, FR, T);
        BorderEvent e = event(alice, Clearance.ENTRY, Outcome.CLEARED, FR, NOW);
        data.ledger().add(e, BorderLedger.Retention.UNLIMITED, NOW);
        CompoundTag r = arg(p.id()); r.putUUID("event", e.id());
        var mine = PassengerApi.book(ctx(alice, "P", T, ""), "print_receipt", r).get(0);
        assertEquals("borderlink.pass.ok.receipt_printed", mine.body().getString("key"));
        assertEquals(e.id(), mine.receipt().getUUID("id"));
        assertEquals("ENTRY", io.github.alexpitcher.borderlink.item.ReceiptSnapshot.of(mine.receipt()).getString("clearance"));
        PassportRecord mp = apply(mallory, DE, T);
        CompoundTag stolen = arg(mp.id()); stolen.putUUID("event", e.id());
        var theirs = PassengerApi.book(ctx(mallory, "M", T, ""), "print_receipt", stolen).get(0);
        assertEquals("borderlink.pass.err.no_receipt", theirs.body().getString("key"));
        assertNull(theirs.receipt(), "nothing to hand over for someone else's crossing");
        CompoundTag unknown = arg(p.id()); unknown.putUUID("event", UUID.randomUUID());
        assertNull(PassengerApi.book(ctx(alice, "P", T, ""), "print_receipt", unknown).get(0).receipt());
    }

    @Test void stampsAreOnlyCompletedKnownDirectionClearancesAndUnknownTimeStaysUnknown() {
        PassportRecord p = apply(alice, FR, T);
        var L = data.ledger();
        L.add(event(alice, Clearance.ENTRY, Outcome.CLEARED, FR, NOW), BorderLedger.Retention.UNLIMITED, NOW);
        L.add(event(alice, Clearance.DEPARTURE, Outcome.CLEARED, FR, BorderEvent.UNKNOWN_TIME), BorderLedger.Retention.UNLIMITED, NOW);
        L.add(event(alice, Clearance.ENTRY, Outcome.REFUSED, FR, NOW), BorderLedger.Retention.UNLIMITED, NOW);
        L.add(event(alice, Clearance.ENTRY, Outcome.CLEARED, "", NOW), BorderLedger.Retention.UNLIMITED, NOW);   // legacy, direction unknown
        var body = PassengerApi.book(ctx(alice, "P", T, ""), "book", arg(p.id())).get(0).body();
        assertEquals(2, body.getCompound("travel").getInt("total"));
        var stats = body.getCompound("stats");
        assertEquals(1, stats.getInt("entries"));
        assertEquals(1, stats.getInt("departures"));
        assertEquals(1, stats.getInt("unclassified"), "legacy clearance is counted honestly, not guessed");
        var rows = body.getCompound("travel").getList("rows", 10);
        boolean unknown = false;
        for (int i = 0; i < rows.size(); i++) if (rows.getCompound(i).getLong("at") == -1) unknown = true;
        assertTrue(unknown, "an undated record stays undated");
    }

    @Test void travelPagesAreServerSideAndBounded() {
        PassportRecord p = apply(alice, FR, T);
        for (int i = 0; i < 20; i++) data.ledger().add(event(alice, Clearance.ENTRY, Outcome.CLEARED, FR, NOW + i), BorderLedger.Retention.UNLIMITED, NOW);
        CompoundTag a = arg(p.id()); a.putInt("offset", 8); a.putInt("filter", 0);
        var t = PassengerApi.book(ctx(alice, "P", T, ""), "travel", a).get(0).body().getCompound("travel");
        assertEquals(20, t.getInt("total"));
        assertEquals(PassengerApi.TRAVEL_PAGE, t.getList("rows", 10).size());
        a.putInt("offset", 10_000);
        assertEquals(0, PassengerApi.book(ctx(alice, "P", T, ""), "travel", a).get(0).body().getCompound("travel").getList("rows", 10).size());
    }

    @Test void renewalSupersedesAtomicallyKeepsHistoryAndAuthorizationsAndASecondRequestFails() {
        PassportRecord p = apply(alice, FR, T);
        Authorization visa = new Authorization(UUID.randomUUID(), AuthKind.TOURIST_VISA, DE, alice, "P", FR, NOW, NOW, NOW + 30 * DAY, 14, 1, 0, List.of(), 0, "", "", 1);
        data.immigration().authorizations().add(visa);
        long late = p.expiresAtTick() - 24_000L * 5;   // inside the renewal window
        var out = PassengerApi.kiosk(ctx(alice, "P", late, FR), "k_renew", arg(p.id()));
        assertEquals("borderlink.pass.ok.renewed", key(out));
        PassportRecord fresh = out.get(0).granted();
        assertEquals(PassportStatus.REPLACED, data.passports().get(p.id()).orElseThrow().status());
        assertEquals(fresh.id(), data.passports().get(p.id()).orElseThrow().successorId());
        assertEquals(PassportStatus.ACTIVE, data.passports().get(fresh.id()).orElseThrow().status());
        assertEquals(2, data.passports().forHolder(alice).size(), "the old record is retained");
        assertTrue(data.immigration().authorizations().get(visa.id()).isPresent());
        assertEquals(FR, fresh.countryId());
        assertEquals("borderlink.pass.err.already_replaced", key(PassengerApi.kiosk(ctx(alice, "P", late, FR), "k_renew", arg(p.id()))), "a repeated request makes no second passport");
        assertEquals("borderlink.pass.err.already_replaced", key(PassengerApi.kiosk(ctx(alice, "P", late, FR), "k_replace", arg(p.id()))));
        assertEquals(2, data.passports().forHolder(alice).size());
        // Old item's booklet still opens for history but is flagged replaced, and grants no travel.
        var old = PassengerApi.book(ctx(alice, "P", late, ""), "book", arg(p.id())).get(0).body().getCompound("passport");
        assertEquals("replaced", old.getString("status"));
        assertEquals(fresh.serial(), old.getString("successor"));
    }

    @Test void renewalIsRefusedEarlyAndForSomeoneElsesPassport() {
        PassportRecord p = apply(alice, FR, T);
        assertEquals("borderlink.pass.err.not_renewable_yet", key(PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_renew", arg(p.id()))));
        assertEquals("borderlink.pass.err.no_passport", key(PassengerApi.kiosk(ctx(mallory, "M", T, FR), "k_replace", arg(p.id()))));
        assertEquals(PassportStatus.ACTIVE, data.passports().get(p.id()).orElseThrow().status());
    }

    @Test void lostReplacementInvalidatesTheOldOneAndRevocationCannotBeBypassedByAnyRoute() {
        PassportRecord p = apply(alice, FR, T);
        var rep = PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_replace", arg(p.id()));
        assertEquals("borderlink.pass.ok.replaced", key(rep));
        PassportRecord fresh = rep.get(0).granted();
        data.passports().revoke(fresh.id(), T, "test");
        for (String op : new String[]{"k_apply", "k_renew", "k_replace"}) {
            assertEquals("borderlink.pass.err.revoked", key(PassengerApi.kiosk(ctx(alice, "P", T, FR), op, arg(fresh.id()))), op);
        }
        assertEquals(PassportStatus.REVOKED, data.passports().get(fresh.id()).orElseThrow().status());
        assertTrue(Documents.nationalities(data.passports(), alice, T).isEmpty(), "a revoked latest record is not a nationality");
    }

    @Test void applyingTwiceMakesOnePassportAndExpiryDoesNotEndCitizenship() {
        PassportRecord p = apply(alice, FR, T);
        assertEquals("borderlink.pass.err.already_holds", key(PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_apply", new CompoundTag())));
        long after = p.expiresAtTick() + 24_000L * 400;
        assertEquals(Documents.Status.EXPIRED, Documents.statusOf(p, after));
        assertEquals(1, Documents.nationalities(data.passports(), alice, after).size(), "expired document, still a national");
        assertEquals("borderlink.pass.err.already_holds", key(PassengerApi.kiosk(ctx(alice, "P", after, FR), "k_apply", new CompoundTag())));
        assertEquals("borderlink.pass.ok.renewed", key(PassengerApi.kiosk(ctx(alice, "P", after, FR), "k_renew", arg(p.id()))));
    }

    @Test void aKioskOnlyActsForItsOwnCountryAndAPassportOfAnotherIsWrongCountry() {
        PassportRecord p = apply(alice, FR, T);
        assertEquals("borderlink.pass.err.wrong_country", key(PassengerApi.kiosk(ctx(alice, "P", T, DE), "k_replace", arg(p.id()))));
        assertEquals("borderlink.pass.err.unknown_country", key(PassengerApi.kiosk(ctx(alice, "P", T, "x:nowhere"), "k_apply", new CompoundTag())));
    }

    @Test void eligibilityNamesAMissingDocumentAndNeverWritesAnything() {
        int before = data.ledger().size();
        CompoundTag a = new CompoundTag(); a.putString("destination", DE);
        var none = PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_eligibility", a).get(0).body();
        assertTrue(none.getBoolean("no_documents"));
        PassportRecord p = apply(alice, FR, T);
        var some = PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_eligibility", a).get(0).body();
        assertEquals(1, some.getList("results", 10).size());
        assertEquals(before, data.ledger().size(), "a preview creates no border event");
        assertEquals(1, data.passports().forHolder(alice).size());
        a.putString("destination", "x:nope");
        assertEquals("borderlink.pass.err.unknown_country", key(PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_eligibility", a)));
    }

    @Test void garbageRequestsAreRefusedNotThrown() {
        assertEquals("borderlink.pass.err.bad_request", key(PassengerApi.kiosk(ctx(alice, "P", T, FR), "nonsense", new CompoundTag())));
        CompoundTag bad = new CompoundTag(); bad.putString("kind", "NOT_A_KIND");
        assertEquals("borderlink.pass.err.bad_request", key(PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_visa", bad)));
    }

    @Test void reminderPreferencesArePerPlayerAndClamped() {
        PassportRecord p = apply(alice, FR, T);
        CompoundTag a = arg(p.id()); a.putBoolean("enabled", false); a.putInt("lead_days", 9_999);
        PassengerApi.book(ctx(alice, "P", T, ""), "prefs", a);
        assertFalse(data.passports().prefs().remindersOf(alice).enabled());
        assertTrue(data.passports().prefs().remindersOf(alice).leadDays() <= 120);
        assertTrue(data.passports().prefs().remindersOf(mallory).enabled(), "another player's setting is untouched");
        assertTrue(data.passports().prefs().claim(p.id(), io.github.alexpitcher.borderlink.core.registry.PassengerPrefs.Stage.EXPIRING));
        assertFalse(data.passports().prefs().claim(p.id(), io.github.alexpitcher.borderlink.core.registry.PassengerPrefs.Stage.EXPIRING), "one reminder per stage, ever");
    }

    @Test void aKioskIssuesAuthorizationsOnlyForItsOwnCountryAndOnlyOnTheCallersOwnPassport() {
        data.immigration().save(data.definitions().country(FR).orElseThrow(), ImmigrationPolicy.preset(Preset.CONTROLLED_IMMIGRATION, FR), NOW, "setup");
        PassportRecord mine = apply(alice, DE, T);
        PassportRecord theirs = apply(mallory, DE, T);
        CompoundTag a = arg(mine.id()); a.putString("kind", "TOURIST_VISA");
        assertEquals("borderlink.imm.ok.authorization_issued", key(PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_visa", a)));
        var held = data.immigration().authorizations().forHolder(alice);
        assertEquals(1, held.size());
        assertEquals(FR, held.get(0).issuerCountryId());
        assertEquals(DE, held.get(0).nationalityId());
        CompoundTag b = arg(theirs.id()); b.putString("kind", "TOURIST_VISA");
        assertTrue(key(PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_visa", b)).startsWith("borderlink.imm.err."), "another person's passport is refused");
        assertEquals(1, data.immigration().authorizations().size(), "nothing was issued for the other passport");
    }

    @Test void theKioskHomeListsOnlyTheCallersOwnPassportsAndAKioskWhoseCountryIsGoneShowsNothing() {
        PassportRecord mine = apply(alice, DE, T);
        apply(mallory, DE, T);
        var home = PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_home", new CompoundTag()).get(0).body();
        assertEquals(FR, home.getCompound("country").getString("id"));
        var pps = home.getList("passports", 10);
        assertEquals(1, pps.size());
        assertEquals(mine.id(), pps.getCompound(0).getUUID("id"));
        var empty = PassengerApi.kiosk(ctx(alice, "P", T, "x:nowhere"), "k_home", new CompoundTag()).get(0).body();
        assertTrue(empty.getBoolean("unbound"));
        assertFalse(empty.contains("passports"));
    }

    // ------------------------------------------------------------------ restart survival and lane guidance

    @Test void renewalSurvivesARestartAndTheOldPassportStaysReplaced() {
        PassportRecord p = apply(alice, FR, T);
        long late = p.expiresAtTick() - 24_000L * 5;
        PassportRecord fresh = PassengerApi.kiosk(ctx(alice, "P", late, FR), "k_renew", arg(p.id())).get(0).granted();
        var back = io.github.alexpitcher.borderlink.persist.DataNbt.read(io.github.alexpitcher.borderlink.persist.DataNbt.write(
                data.passports(), data.crossings(), data.definitions(), data.territory(), data.ledger(), data.bms(), data.immigration()));
        assertEquals(PassportStatus.REPLACED, back.passports().get(p.id()).orElseThrow().status());
        assertEquals(fresh.id(), back.passports().get(p.id()).orElseThrow().successorId());
        assertEquals(PassportStatus.ACTIVE, back.passports().get(fresh.id()).orElseThrow().status());
        assertEquals(2, back.passports().forHolder(alice).size(), "history is kept across a restart");
    }

    @Test void laneGuidanceNamesOnlyOpenLanesForTheTravellersNationalityAndNeverImpliesAdmission() {
        data.setDefinitions(data.definitions().withCheckpoint(new Checkpoint("x:cp", "Gare", FR, DE, DE, java.util.Set.of(FR), false))
                .withCheckpoint(new Checkpoint("x:cp2", "Autre", FR, DE, DE, java.util.Set.of(DE), false)));
        var open = data.territory().equipment().register(null, io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes.GATE, "minecraft:overworld", 10, 64, 0, UUID::randomUUID);
        var shut = data.territory().equipment().register(null, io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes.GATE, "minecraft:overworld", 20, 64, 0, UUID::randomUUID);
        var wrong = data.territory().equipment().register(null, io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes.GATE, "minecraft:overworld", 30, 64, 0, UUID::randomUUID);
        data.bms().setHandBound(open.id(), "x:cp");
        data.bms().setHandBound(shut.id(), "x:cp");
        data.bms().setHandBound(wrong.id(), "x:cp2");
        data.bms().setOps(shut.id(), io.github.alexpitcher.borderlink.core.border.BmsState.Ops.CLOSED, "op", NOW);
        var lanes = LaneGuide.near(data, "minecraft:overworld", 0, 0, DE, FR, LaneGuide.DEFAULT_RADIUS, LaneGuide.MAX_RESULTS);
        assertEquals(2, lanes.size(), "the lane that does not take this nationality is not listed");
        assertEquals(open.id(), lanes.get(0).equipment(), "open lanes come first");
        assertTrue(lanes.get(0).open());
        assertFalse(lanes.get(1).open(), "a closed lane is listed as closed, never as a suggestion");
        assertTrue(LaneGuide.near(data, "minecraft:overworld", 0, 0, DE, FR, 5, 6).isEmpty(), "out of range");
        assertTrue(LaneGuide.near(data, "minecraft:the_nether", 0, 0, DE, FR, LaneGuide.DEFAULT_RADIUS, 6).isEmpty(), "other dimension");
    }

    @Test void noLaneIsSuggestedUnlessADocumentWouldBeAcceptedAndOpenMeansConfiguredNotLive() {
        data.setDefinitions(data.definitions().withCheckpoint(new Checkpoint("x:cp", "Gare", FR, DE, DE, java.util.Set.of(FR), false)));
        var gate = data.territory().equipment().register(null, io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes.GATE, "minecraft:overworld", 10, 64, 0, UUID::randomUUID);
        data.bms().setHandBound(gate.id(), "x:cp");
        CompoundTag a = new CompoundTag(); a.putString("destination", DE);
        // no passport at all: nothing to base a recommendation on
        var none = PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_eligibility", a).get(0).body();
        assertTrue(none.getBoolean("lanes_withheld"));
        assertFalse(none.contains("lanes"), "no lanes without a document");
        // with a passport: lanes appear only if the preview admitted a document; otherwise they are withheld and the view says so
        apply(alice, FR, T);
        var some = PassengerApi.kiosk(ctx(alice, "P", T, FR), "k_eligibility", a).get(0).body();
        assertEquals(some.contains("best"), some.contains("lanes"), "lanes exactly when a document would be admitted");
        assertEquals(!some.contains("best"), some.getBoolean("lanes_withheld"));
        // an operator-closed lane is never presented as open; "open" is only the configured state
        data.bms().setOps(gate.id(), io.github.alexpitcher.borderlink.core.border.BmsState.Ops.CLOSED, "op", NOW);
        assertFalse(LaneGuide.near(data, "minecraft:overworld", 0, 0, DE, FR, LaneGuide.DEFAULT_RADIUS, 6).get(0).open());
    }

    // ---- #136: the gaps the issue names: opening hours, no eligible lane, and a change between the preview and the scan

    private io.github.alexpitcher.borderlink.core.territory.Equipment laneToDe(int x) {
        data.setDefinitions(data.definitions().withCheckpoint(new Checkpoint("x:cp", "Gare", FR, DE, DE, java.util.Set.of(FR), false)));
        data.immigration().save(data.definitions().country(DE).orElseThrow(), ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, DE), NOW, "setup");
        var gate = data.territory().equipment().register(null, io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes.GATE, "minecraft:overworld", x, 64, 0, UUID::randomUUID);
        data.bms().setHandBound(gate.id(), "x:cp");
        return gate;
    }

    private net.minecraft.nbt.CompoundTag preview(long dayTime) {
        CompoundTag a = new CompoundTag(); a.putString("destination", DE);
        var c = new PassengerApi.Ctx(data, alice, "P", NOW, T, FR, "minecraft:overworld", 0, 0, true, dayTime);
        return PassengerApi.kiosk(c, "k_eligibility", a).get(0).body();
    }

    @Test void aLaneOutsideItsOpeningHoursIsListedClosedNotAsASuggestion() {
        var gate = laneToDe(10);
        apply(alice, FR, T);
        data.bms().setSchedule(gate.id(), io.github.alexpitcher.borderlink.core.gate.GateSchedule.of("06:00", "18:00").orElseThrow());
        var inHours = preview(0);   // game tick 0 is 06:00
        assertTrue(inHours.contains("best"), "this journey is admitted, so lanes are shown");
        assertTrue(inHours.getList("lanes", 10).getCompound(0).getBoolean("open"), "inside its hours it is listed open (configured, not live)");
        var afterHours = preview(13_000);   // 19:00
        assertEquals(1, afterHours.getList("lanes", 10).size(), "still listed, so the traveller can see why");
        assertFalse(afterHours.getList("lanes", 10).getCompound(0).getBoolean("open"), "outside its opening hours it is never presented as open");
    }

    @Test void whenNoLaneCanTakeTheTravellerTheViewIsSafeAndEmptyNotAnError() {
        apply(alice, FR, T);
        data.immigration().save(data.definitions().country(DE).orElseThrow(), ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, DE), NOW, "setup");
        var none = preview(0);   // no gate registered anywhere
        assertTrue(none.contains("best"), "the document would be admitted");
        assertFalse(none.getBoolean("lanes_withheld"), "lanes are not withheld: there simply are none");
        assertEquals(0, none.getList("lanes", 10).size(), "an empty list, not a guess");
        // a lane that exists but takes only another nationality is not a lane for this traveller either
        data.setDefinitions(data.definitions().withCheckpoint(new Checkpoint("x:cp", "Gare", FR, DE, DE, java.util.Set.of(DE), false)));
        var gate = data.territory().equipment().register(null, io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes.GATE, "minecraft:overworld", 10, 64, 0, UUID::randomUUID);
        data.bms().setHandBound(gate.id(), "x:cp");
        assertEquals(0, preview(0).getList("lanes", 10).size(), "a lane for another nationality is not offered");
    }

    @Test void aPreviewIsNotAPromiseAndTheNextOneSeesWhatChangedBeforeTheScan() {
        var gate = laneToDe(10);
        var passport = apply(alice, FR, T);
        var before = preview(0);
        assertTrue(before.contains("best"));
        assertTrue(before.getList("lanes", 10).getCompound(0).getBoolean("open"));
        assertFalse(before.toString().toLowerCase().contains("guarantee"), "nothing in the view promises admission");
        // between the preview and the scan the operator closes the lane and the issuer revokes the passport
        data.bms().setOps(gate.id(), io.github.alexpitcher.borderlink.core.border.BmsState.Ops.CLOSED, "op", NOW);
        assertFalse(preview(0).getList("lanes", 10).getCompound(0).getBoolean("open"), "a fresh preview shows the lane closed");
        data.passports().revoke(passport.id(), T, "lost");
        var after = preview(0);
        assertFalse(after.contains("best"), "a revoked passport is no longer admitted");
        assertTrue(after.getBoolean("lanes_withheld"), "so no lane is suggested at all");
        assertFalse(after.contains("lanes"));
        assertEquals(1, after.getList("revoked", 8).size(), "and the view says why");
    }

    private BorderEvent crossing(UUID who, Clearance c, String from, String to, String journey, long at) {
        return new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), journey, c, Outcome.CLEARED, "", who, "P", null, "", "", c == Clearance.ENTRY ? to : from,
                "cp", "Checkpoint", null, from, to, at, false);
    }

    @Test void theStaysViewPairsRealClearancesLabelsTheRestAndNeverShowsAnotherPlayersRecord() {
        PassportRecord p = apply(alice, FR, T);
        var L = data.ledger();
        L.add(crossing(alice, Clearance.ENTRY, "x:home", "x:fr", "", NOW), BorderLedger.Retention.UNLIMITED, NOW);
        L.add(crossing(alice, Clearance.DEPARTURE, "x:fr", "x:home", "", NOW + 5), BorderLedger.Retention.UNLIMITED, NOW);
        L.add(crossing(alice, Clearance.ENTRY, "x:home", "x:de", "", NOW + 6), BorderLedger.Retention.UNLIMITED, NOW);
        L.add(crossing(mallory, Clearance.ENTRY, "x:home", "x:fr", "", NOW + 7), BorderLedger.Retention.UNLIMITED, NOW);
        CompoundTag a = arg(p.id()); a.putInt("filter", 3); a.putInt("offset", 0);
        var t = PassengerApi.book(ctx(alice, "P", T, ""), "travel", a).get(0).body().getCompound("travel");
        assertEquals(3, t.getInt("filter"));
        assertEquals(2, t.getInt("total"), "one paired stay and one entry with no exit; the other player's entry is not hers");
        var rows = t.getList("rows", net.minecraft.nbt.Tag.TAG_COMPOUND);
        var newest = rows.getCompound(0);
        assertEquals("NONE", newest.getString("basis"));
        assertTrue(newest.contains("entry") && !newest.contains("exit"), "an entry without an exit says so, it is not completed");
        var paired = rows.getCompound(1);
        assertEquals("STAY", paired.getString("basis"));
        assertTrue(paired.contains("entry") && paired.contains("exit"));
        CompoundTag m = arg(apply(mallory, DE, T).id()); m.putInt("filter", 3);
        assertEquals(1, PassengerApi.book(ctx(mallory, "M", T, ""), "travel", m).get(0).body().getCompound("travel").getInt("total"));
    }
}
