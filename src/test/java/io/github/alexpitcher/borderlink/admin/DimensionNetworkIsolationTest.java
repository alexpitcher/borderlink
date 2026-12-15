package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.BorderLedger;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import io.github.alexpitcher.borderlink.core.immigration.Preset;
import io.github.alexpitcher.borderlink.core.immigration.ProvisionType;
import io.github.alexpitcher.borderlink.core.immigration.Terms;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.core.security.DeviceBinding;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.core.territory.EquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import io.github.alexpitcher.borderlink.persist.ImmigrationNbt;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** End-to-end server-surface isolation between dimensions (#147). */
class DimensionNetworkIsolationTest {

    private static final String OW = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final String FR = "x:fr", DE = "x:de", UK = "x:uk", NL = "x:nl";
    private static final long NOW = 1_800_000_000_000L, TICK = 240_000L;

    private final Actor op = new Actor(UUID.randomUUID(), "Op", true);
    private BorderLinkData data;
    private PresetCatalog presets;
    private Equipment owGate, netherGate;
    private PassportRecord frPassport, ukPassport;
    private UUID alice, bob;

    @BeforeAll static void start() { BorderLinkServices.startServer(EquipmentTypes.withBuiltins()); }
    @AfterAll static void stop() { BorderLinkServices.stopServer(); }

    private static Country country(String id, String name, String code) {
        return new Country(id, name, name + "n", code, 90, true, EntryPolicy.open());
    }

    @BeforeEach
    void setUp() {
        data = new BorderLinkData();
        presets = PresetCatalog.builder()
                .datapack(new CountryPreset(country(FR, "France", "FRA"), "datapack"))
                .datapack(new CountryPreset(country(DE, "Germany", "DEU"), "datapack"))
                .datapack(new CountryPreset(country(UK, "United Kingdom", "GBR"), "datapack"))
                .datapack(new CountryPreset(country(NL, "Netherlands", "NLD"), "datapack"))
                .build();
        TerritoryService.addCountry(data, presets, op, FR, OW, NOW);
        TerritoryService.addCountry(data, presets, op, DE, OW, NOW);
        TerritoryService.addCountry(data, presets, op, UK, NETHER, NOW);
        TerritoryService.addCountry(data, presets, op, NL, NETHER, NOW);

        // Identical coordinates in two dimensions must never collide or share checkpoints.
        TerritoryService.applyEdits(data, op, data.territory().map().revision(), List.of(
                new Edit.Add(FR, OW, new Rect(0, 0, 99, 99)),
                new Edit.Add(DE, OW, new Rect(100, 0, 199, 99)),
                new Edit.Add(UK, NETHER, new Rect(0, 0, 99, 99)),
                new Edit.Add(NL, NETHER, new Rect(100, 0, 199, 99))), NOW);

        owGate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 95, 64, 10, UUID::randomUUID);
        owGate = owGate.withSetting(new GateSetting(Direction.DEPARTURE, DE, "", LaneMode.FOREIGNERS));
        data.territory().equipment().update(owGate);
        GateBindingPlanner.plan(data, owGate, 1, "", false);

        netherGate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, NETHER, 95, 64, 10, UUID::randomUUID);
        netherGate = netherGate.withSetting(new GateSetting(Direction.DEPARTURE, NL, "", LaneMode.FOREIGNERS));
        data.territory().equipment().update(netherGate);
        GateBindingPlanner.plan(data, netherGate, 1, "", false);

        alice = UUID.randomUUID();
        bob = UUID.randomUUID();
        frPassport = Issuance.admin(data.passports(), data.definitions().country(FR).orElseThrow(), alice, "Alice", TICK, UUID.randomUUID()).passport();
        ukPassport = Issuance.admin(data.passports(), data.definitions().country(UK).orElseThrow(), bob, "Bob", TICK, UUID.randomUUID()).passport();
    }

    @Test
    void unplacedCountryOriginsPersistAcrossSaveAndReload() {
        BorderLinkData fresh = new BorderLinkData();
        TerritoryService.addCountry(fresh, presets, op, FR, OW, NOW);
        TerritoryService.addCountry(fresh, presets, op, FR, NETHER, NOW);
        String netherCopy = FR + "_the_nether";

        assertEquals(Set.of(FR), NetworkScope.countriesIn(fresh, OW));
        assertEquals(Set.of(netherCopy), NetworkScope.countriesIn(fresh, NETHER));

        BorderLinkData reloaded = BorderLinkData.load(fresh.save(new CompoundTag()));
        assertEquals(Set.of(FR), NetworkScope.countriesIn(reloaded, OW));
        assertEquals(Set.of(netherCopy), NetworkScope.countriesIn(reloaded, NETHER));
    }

    @Test
    void bmsWorkstationInOneDimensionNeverListsOrMutatesAnotherDimensionsNetwork() {
        data.ledger().add(new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "", Clearance.DEPARTURE, Outcome.CLEARED, "",
                alice, "Alice", frPassport.id(), frPassport.serial(), FR, FR, AutoCheckpoints.idFor(owGate.id()), "OW Gate", owGate.id(), FR, DE, NOW, false),
                BorderLedger.Retention.UNLIMITED, NOW);
        data.ledger().add(new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "", Clearance.DEPARTURE, Outcome.CLEARED, "",
                bob, "Bob", ukPassport.id(), ukPassport.serial(), UK, UK, AutoCheckpoints.idFor(netherGate.id()), "Nether Gate", netherGate.id(), UK, NL, NOW, false),
                BorderLedger.Retention.UNLIMITED, NOW);

        var owEnv = new BmsService.Env(NOW, TICK, e -> "IDLE", OW);
        var netherEnv = new BmsService.Env(NOW, TICK, e -> "IDLE", NETHER);

        var owOverview = (BmsResponse.Overview) BmsService.handle(data, op, new BmsRequest.Overview(), owEnv);
        assertEquals(Set.of(FR, DE), owOverview.countries().keySet());
        assertEquals(1, owOverview.gates());
        assertEquals(1, owOverview.passportsValid());
        assertEquals(1, owOverview.stats().total());

        var owGates = (BmsResponse.Gates) BmsService.handle(data, op, new BmsRequest.Checkpoints(), owEnv);
        assertEquals(List.of(owGate.id()), owGates.gates().stream().map(BmsResponse.GateRow::equipment).toList());

        // Cross-dimension BMS mutations from Overworld against Nether gate/passport must be refused.
        var setNetherGate = (BmsResponse.Ack) BmsService.handle(data, op, new BmsRequest.SetOps(netherGate.id(), BmsState.Ops.CLOSED), owEnv);
        assertFalse(setNetherGate.ok());
        assertEquals("borderlink.bms.err.unknown_gate", setNetherGate.key());
        assertEquals(BmsState.Ops.NORMAL, data.bms().opsOf(netherGate.id()));

        var revokeNetherDoc = (BmsResponse.Ack) BmsService.handle(data, op, new BmsRequest.Revoke(ukPassport.id(), "wrong dim"), owEnv);
        assertFalse(revokeNetherDoc.ok());
        assertEquals("borderlink.bms.err.unknown_passport", revokeNetherDoc.key());

        // From the Nether BMS, the Nether gate and passport are operable while Overworld's are hidden.
        var netherOverview = (BmsResponse.Overview) BmsService.handle(data, op, new BmsRequest.Overview(), netherEnv);
        assertEquals(Set.of(UK, NL), netherOverview.countries().keySet());
        assertTrue(((BmsResponse.Ack) BmsService.handle(data, op, new BmsRequest.SetOps(netherGate.id(), BmsState.Ops.CLOSED), netherEnv)).ok());
    }

    @Test
    void immApiAndVisaApplicationsRespectDimensionBoundaries() {
        var owCtx = new ImmApi.Ctx(data, op, NOW, TICK, "", id -> Optional.empty(), List.of(), OW);
        var view = ImmApi.view(owCtx, UK).body();
        assertEquals(DE, view.getString("country"), "requesting a Nether country falls back to the first Overworld country");
        List<String> listed = new ArrayList<>();
        var countries = view.getList("countries", 10);
        for (int i = 0; i < countries.size(); i++) listed.add(countries.getCompound(i).getString("id"));
        assertEquals(List.of(FR, DE), listed);

        var people = view.getList("people", 10);
        assertEquals(1, people.size(), "Nether passport holders are omitted while cross-dimension passports are off");
        assertEquals("Alice", people.getCompound(0).getString("name"));

        // Saving a policy for a Nether country or proposing an agreement across dimensions is refused.
        CompoundTag saveNether = new CompoundTag();
        saveNether.putString("country", UK);
        saveNether.put("policy", ImmigrationNbt.write(ImmigrationPolicy.preset(Preset.CONTROLLED_IMMIGRATION, UK)));
        saveNether.putLong("revision", 0);
        assertEquals("borderlink.dash.err.other_dimension", ImmApi.admin(owCtx, "save_policy", saveNether).get(0).body().getString("key"));

        CompoundTag crossPact = new CompoundTag();
        crossPact.putString("country", FR);
        crossPact.put("terms", ImmigrationNbt.write(new Terms("Tunnel", Set.of(FR, UK),
                Terms.reciprocal(ProvisionType.VISA_FREE, Set.of(FR, UK), 30, 0, Set.of()), 0, 0)));
        assertEquals("borderlink.dash.err.other_dimension", ImmApi.admin(owCtx, "propose", crossPact).get(0).body().getString("key"));

        // Visa applications to Overworld Germany with a Nether UK passport are refused until passportsAcrossDimensions is enabled.
        data.immigration().save(data.definitions().country(DE).orElseThrow(), ImmigrationPolicy.preset(Preset.CONTROLLED_IMMIGRATION, DE), NOW, "Op");
        assertEquals("borderlink.imm.err.not_eligible",
                ImmigrationService.apply(data, bob, "Bob", ukPassport.id(), DE, AuthKind.TOURIST_VISA, TICK, NOW).key());
        TerritoryService.setPassportsAcrossDimensions(data, op, true, NOW);
        assertTrue(ImmigrationService.apply(data, bob, "Bob", ukPassport.id(), DE, AuthKind.TOURIST_VISA, TICK, NOW).ok());
    }

    @Test
    void passengerKioskConsoleSecurityDevicesAndAutoCheckpointsStayInTheirDimension() {
        var owKioskCtx = new PassengerApi.Ctx(data, bob, "Bob", NOW, TICK, FR, OW, 10, 10, true);
        var home = PassengerApi.kiosk(owKioskCtx, "k_home", new CompoundTag()).get(0).body();
        var dests = home.getList("destinations", 10);
        List<String> destIds = new ArrayList<>();
        for (int i = 0; i < dests.size(); i++) destIds.add(dests.getCompound(i).getString("id"));
        assertEquals(List.of(FR, DE), destIds);

        CompoundTag askNether = new CompoundTag();
        askNether.putString("destination", UK);
        assertEquals("borderlink.pass.err.unknown_country",
                PassengerApi.kiosk(owKioskCtx, "k_eligibility", askNether).get(0).body().getString("key"));

        CompoundTag askOw = new CompoundTag();
        askOw.putString("destination", DE);
        var elig = PassengerApi.kiosk(owKioskCtx, "k_eligibility", askOw).get(0).body();
        assertEquals("borderlink.denial.other_network", elig.getList("results", 10).getCompound(0).getString("denial"));

        // Console scope validation per dimension.
        assertTrue(ConsoleService.valid(data, Scope.ALL, OW, "gate:" + owGate.id()));
        assertFalse(ConsoleService.valid(data, Scope.ALL, OW, "gate:" + netherGate.id()));
        assertTrue(ConsoleService.valid(data, Scope.ALL, OW, "country:" + FR));
        assertFalse(ConsoleService.valid(data, Scope.ALL, OW, "country:" + UK));
        assertFalse(ConsoleService.valid(data, Scope.ALL, OW, "checkpoint:" + AutoCheckpoints.idFor(netherGate.id())));

        // Security device checkpoint binding per dimension.
        var netherCp = DeviceBinding.checkpoint(AutoCheckpoints.idFor(netherGate.id()));
        assertEquals(SecurityDevices.Status.OTHER_DIMENSION, SecurityDevices.status(data, OW, netherCp));
        assertEquals("borderlink.security.err.other_dimension",
                SecurityDevices.bind(data, op, OW, DeviceBinding.NONE, netherCp, NOW).key());
        assertEquals(SecurityDevices.Status.OK, SecurityDevices.status(data, NETHER, netherCp));

        // AutoCheckpoints FOREIGNERS lane lists only its own dimension's foreign countries unless passportsAcrossDimensions is enabled.
        assertEquals(Set.of(DE), data.definitions().checkpoint(AutoCheckpoints.idFor(owGate.id())).orElseThrow().eligibleNationalities());
        assertEquals(Set.of(NL), data.definitions().checkpoint(AutoCheckpoints.idFor(netherGate.id())).orElseThrow().eligibleNationalities());

        TerritoryService.setPassportsAcrossDimensions(data, op, true, NOW);
        GateBindingPlanner.plan(data, owGate, 1, AutoCheckpoints.idFor(owGate.id()), true);
        assertEquals(Set.of(DE, UK, NL), data.definitions().checkpoint(AutoCheckpoints.idFor(owGate.id())).orElseThrow().eligibleNationalities());
    }
}
