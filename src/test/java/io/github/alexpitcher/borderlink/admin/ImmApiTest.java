package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.immigration.*;
import io.github.alexpitcher.borderlink.core.model.*;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import io.github.alexpitcher.borderlink.persist.ImmigrationNbt;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The network-facing surface of the immigration screens: what the server answers for a request body, and what it refuses. */
class ImmApiTest {
    static final String FR = "x:fr", UK = "x:uk", DE = "x:de";
    static final long NOW = 1_800_000_000_000L, TICK = 5_000;

    final BorderLinkData data = new BorderLinkData();
    final Actor frAdmin = new Actor(UUID.randomUUID(), "Frida", false, Set.of(FR));
    final Actor nobody = new Actor(UUID.randomUUID(), "Nobody", false, Set.of());
    final Actor traveller = new Actor(UUID.randomUUID(), "Tess", false, Set.of());

    ImmApiTest() {
        Definitions d = Definitions.EMPTY;
        for (String id : new String[]{FR, UK, DE}) d = d.withCountry(new Country(id, id.substring(2).toUpperCase() + "land", id.substring(2).toUpperCase() + "ish", id.substring(2).toUpperCase() + "X", 100, true, EntryPolicy.open()));
        data.setDefinitions(d);
    }

    ImmApi.Ctx admin(Actor who) { return new ImmApi.Ctx(data, who, NOW, TICK, "", id -> Optional.empty(), List.of()); }

    ImmApi.Ctx kiosk(Actor who, String country) { return new ImmApi.Ctx(data, who, NOW, TICK, country, id -> Optional.of(who.name()), List.of(who.id())); }

    static CompoundTag body(String country) { CompoundTag t = new CompoundTag(); t.putString("country", country); return t; }

    static String key(List<ImmApi.Out> out) {
        return out.stream().filter(o -> o.kind() == ImmApi.Kind.ACK).map(o -> o.body().getString("key")).findFirst().orElse("");
    }

    @Test void theViewNamesOnlyTheCountriesTheViewerAdministersAndFallsBackToTheirOwn() {
        var view = ImmApi.view(admin(frAdmin), UK);   // asked for a country that is not theirs
        assertEquals(FR, view.body().getString("country"));
        assertFalse(view.body().getBoolean("global"));
        var mine = view.body().getList("countries", 10);
        int flagged = 0;
        for (int i = 0; i < mine.size(); i++) if (mine.getCompound(i).getBoolean("mine")) flagged++;
        assertEquals(1, flagged, "only France is flagged as theirs");
        var none = ImmApi.view(admin(nobody), FR);
        assertEquals("", none.body().getString("country"), "someone who administers nothing is shown no country");
        assertFalse(none.body().contains("policy"), "and no policy");
    }

    @Test void savingThroughTheWireBumpsTheRevisionAndAStaleOrForeignSaveIsRefused() {
        CompoundTag save = body(FR);
        save.put("policy", ImmigrationNbt.write(ImmigrationPolicy.preset(Preset.CONTROLLED_IMMIGRATION, FR)));
        save.putLong("revision", 0);
        var ok = ImmApi.admin(admin(frAdmin), "save_policy", save);
        assertEquals("borderlink.imm.ok.policy_saved", key(ok));
        assertEquals(1, data.immigration().revision(FR));
        assertTrue(ok.stream().anyMatch(o -> o.kind() == ImmApi.Kind.VIEW), "the screen is sent the fresh view");

        var stale = ImmApi.admin(admin(frAdmin), "save_policy", save);   // still says revision 0
        assertEquals("borderlink.imm.err.stale_policy", key(stale));
        assertTrue(stale.stream().anyMatch(o -> o.kind() == ImmApi.Kind.VIEW), "a stale editor is sent the newer view to reload");

        CompoundTag foreign = body(UK);
        foreign.put("policy", ImmigrationNbt.write(ImmigrationPolicy.preset(Preset.OPEN_BORDERS, UK)));
        assertFalse(ImmApi.admin(admin(frAdmin), "save_policy", foreign).stream().anyMatch(o -> o.kind() == ImmApi.Kind.ACK && o.body().getBoolean("ok")));
        assertEquals(0, data.immigration().revision(UK));
    }

    @Test void malformedOrUnknownRequestsAreRefusedAndChangeNothing() {
        assertEquals("borderlink.imm.err.bad_request", key(ImmApi.admin(admin(frAdmin), "no_such_operation", body(FR))));
        assertEquals("borderlink.imm.err.bad_request", key(ImmApi.admin(admin(frAdmin), "accept", body(FR))), "no agreement id at all");
        CompoundTag badKind = body(FR);
        badKind.putString("kind", "NOT_A_KIND");
        badKind.putString("held", "NOTHING");
        badKind.put("policy", ImmigrationNbt.write(ImmigrationPolicy.preset(Preset.PASSPORT_CONTROL, FR)));
        assertEquals("borderlink.imm.err.bad_request", key(ImmApi.admin(admin(frAdmin), "preview", badKind)));
        assertEquals(0, data.immigration().revision(FR));
        assertEquals(0, data.immigration().authorizations().size());
        assertTrue(data.immigration().agreements().all().isEmpty());
    }

    @Test void aPreviewAnswersForTheDraftWithoutSavingAndIsInvalidForSomeoneElsesCountry() {
        CompoundTag p = body(FR);
        p.put("policy", ImmigrationNbt.write(ImmigrationPolicy.preset(Preset.CONTROLLED_IMMIGRATION, FR)));
        p.putString("nationality", DE);
        p.putString("held", "NOTHING");
        p.putString("kind", "TOURIST_VISA");
        var out = ImmApi.admin(admin(frAdmin), "preview", p).get(0);
        assertEquals(ImmApi.Kind.PREVIEW, out.kind());
        assertTrue(out.body().getBoolean("valid"));
        assertFalse(out.body().getBoolean("admitted"), "a visa is required and nothing is held");
        assertEquals(0, data.immigration().revision(FR));
        CompoundTag other = p.copy();
        other.putString("country", UK);
        assertFalse(ImmApi.admin(admin(frAdmin), "preview", other).get(0).body().getBoolean("valid"));
    }

    @Test void aKioskIssuesOnlyForItsOwnCountryAndOnlyOnTheCallersOwnPassport() {
        data.immigration().save(data.definitions().country(FR).orElseThrow(), ImmigrationPolicy.preset(Preset.CONTROLLED_IMMIGRATION, FR), NOW, "setup");
        UUID tess = traveller.id();
        var passport = data.passports().issue(UUID.randomUUID(), tess, "Tess", data.definitions().country(DE).orElseThrow(), TICK).orElseThrow();
        var elsewhere = data.passports().issue(UUID.randomUUID(), UUID.randomUUID(), "Someone", data.definitions().country(DE).orElseThrow(), TICK).orElseThrow();

        CompoundTag mine = new CompoundTag();
        mine.putString("kind", "TOURIST_VISA");
        mine.putUUID("passport", passport.id());
        assertEquals("borderlink.imm.ok.authorization_issued", key(ImmApi.kiosk(kiosk(traveller, FR), "k_apply", mine)));
        var held = data.immigration().authorizations().forHolder(tess);
        assertEquals(1, held.size());
        assertEquals(FR, held.get(0).issuerCountryId());
        assertEquals(DE, held.get(0).nationalityId());

        CompoundTag theirs = new CompoundTag();
        theirs.putString("kind", "TOURIST_VISA");
        theirs.putUUID("passport", elsewhere.id());
        var refused = ImmApi.kiosk(kiosk(traveller, FR), "k_apply", theirs);
        assertTrue(key(refused).startsWith("borderlink.imm.err."), "another person's passport is refused: " + key(refused));
        assertEquals(1, data.immigration().authorizations().size(), "nothing was issued for the other passport");

        CompoundTag garbage = new CompoundTag();
        garbage.putString("kind", "NOT_A_KIND");
        assertEquals("borderlink.imm.err.bad_request", key(ImmApi.kiosk(kiosk(traveller, FR), "k_apply", garbage)));
    }

    @Test void theKioskViewListsOnlyTheCallersOwnUsablePassportsAndAuthorizations() {
        var tessPassport = data.passports().issue(UUID.randomUUID(), traveller.id(), "Tess", data.definitions().country(DE).orElseThrow(), TICK).orElseThrow();
        data.passports().issue(UUID.randomUUID(), UUID.randomUUID(), "Someone", data.definitions().country(UK).orElseThrow(), TICK).orElseThrow();
        var view = ImmApi.kiosk(kiosk(traveller, FR), "k_view", new CompoundTag()).get(0).body();
        assertEquals(FR, view.getString("country"));
        var pps = view.getList("passports", 10);
        assertEquals(1, pps.size());
        assertEquals(tessPassport.id(), pps.getCompound(0).getUUID("id"));
        var empty = ImmApi.kiosk(kiosk(traveller, "x:nowhere"), "k_view", new CompoundTag()).get(0).body();
        assertEquals("", empty.getString("country"), "a kiosk whose country is gone shows nothing");
    }
}
