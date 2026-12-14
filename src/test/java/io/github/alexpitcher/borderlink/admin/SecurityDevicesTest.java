package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.model.*;
import io.github.alexpitcher.borderlink.core.security.AlarmBoard;
import io.github.alexpitcher.borderlink.core.security.DeviceBinding;
import io.github.alexpitcher.borderlink.core.security.SecurityAlarm;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Binding, validation and permissions of the security devices (#65): explicit, authority-scoped, safe when stale. */
class SecurityDevicesTest {

    static final String FR = "x:fr", DE = "x:de", UK = "x:uk";
    static final String DIM = "minecraft:overworld";
    static final long NOW = 1_800_000_000_000L;

    final BorderLinkData data = new BorderLinkData();
    final Actor frAdmin = new Actor(UUID.randomUUID(), "Frida", false, Set.of(FR));
    final Actor deAdmin = new Actor(UUID.randomUUID(), "Dieter", false, Set.of(DE));
    final Actor operator = new Actor(UUID.randomUUID(), "Op", true, Set.of());
    final Actor nobody = new Actor(UUID.randomUUID(), "Nobody", false, Set.of());
    final UUID gate = UUID.randomUUID();

    SecurityDevicesTest() {
        Definitions d = Definitions.EMPTY;
        for (String id : new String[]{FR, DE, UK}) d = d.withCountry(new Country(id, id.substring(2).toUpperCase() + "land", id.substring(2).toUpperCase() + "ish", id.substring(2).toUpperCase() + "X", 100, true, EntryPolicy.open()));
        d = d.withCheckpoint(new Checkpoint("x:entry_fr", "Entry France", DE, FR));                          // France's authority (the destination)
        d = d.withCheckpoint(new Checkpoint("x:exit_de", "Exit Germany", DE, FR, DE, Set.of(), false));     // Germany's authority operates a departure check
        data.setDefinitions(d);
        data.territory().equipment().register(gate, BuiltinEquipmentTypes.GATE, DIM, 0, 64, 0, UUID::randomUUID);
        data.bms().setHandBound(gate, "x:entry_fr");
    }

    @Test void aDeviceIsUnboundByDefaultAndStaysSilent() {
        assertEquals(SecurityDevices.Status.UNBOUND, SecurityDevices.status(data, DIM, DeviceBinding.NONE));
        var board = new AlarmBoard();
        board.raise(UUID.randomUUID(), gate, "x:entry_fr", SecurityAlarm.Kind.HOLDER_MISMATCH, 0, new AlarmBoard.Timing(120, 200));
        assertFalse(DeviceBinding.NONE.outputAt(board, 10).visual(), "no nearest-lane guessing: an unbound device reacts to nothing");
    }

    @Test void onlyTheAuthorityOfTheTargetMayBindAndItIsAudited() {
        var lane = DeviceBinding.lane(gate);
        assertTrue(SecurityDevices.bind(data, frAdmin, DIM, DeviceBinding.NONE, lane, NOW).ok(), "France runs this checkpoint");
        assertEquals("borderlink.security.err.denied", SecurityDevices.bind(data, deAdmin, DIM, DeviceBinding.NONE, lane, NOW).key(), "Germany does not");
        assertEquals("borderlink.security.err.denied", SecurityDevices.bind(data, nobody, DIM, DeviceBinding.NONE, lane, NOW).key());
        assertTrue(SecurityDevices.bind(data, operator, DIM, DeviceBinding.NONE, lane, NOW).ok());
        assertFalse(data.territory().audit().all().isEmpty());
        assertTrue(data.territory().audit().all().get(0).summary().contains("bound a security device"));
    }

    @Test void aForeignOperatedCheckpointIsBoundByItsOperatorNotByTheLandOwner() {
        var cp = DeviceBinding.checkpoint("x:exit_de");
        assertTrue(SecurityDevices.bind(data, deAdmin, DIM, DeviceBinding.NONE, cp, NOW).ok());
        assertEquals("borderlink.security.err.denied", SecurityDevices.bind(data, frAdmin, DIM, DeviceBinding.NONE, cp, NOW).key());
        assertEquals("borderlink.security.err.no_such_checkpoint", SecurityDevices.bind(data, operator, DIM, DeviceBinding.NONE, DeviceBinding.checkpoint("x:nowhere"), NOW).key());
    }

    @Test void aLaneMustBeARegisteredGateInTheSameDimension() {
        assertEquals("borderlink.security.err.no_such_lane", SecurityDevices.bind(data, operator, DIM, DeviceBinding.NONE, DeviceBinding.lane(UUID.randomUUID()), NOW).key());
        assertEquals("borderlink.security.err.other_dimension", SecurityDevices.bind(data, operator, "minecraft:the_nether", DeviceBinding.NONE, DeviceBinding.lane(gate), NOW).key());
        UUID kiosk = UUID.randomUUID();
        data.territory().equipment().register(kiosk, BuiltinEquipmentTypes.KIOSK, DIM, 5, 64, 5, UUID::randomUUID);
        assertEquals("borderlink.security.err.no_such_lane", SecurityDevices.bind(data, operator, DIM, DeviceBinding.NONE, DeviceBinding.lane(kiosk), NOW).key(), "a kiosk is not a lane");
    }

    @Test void aStaleBindingFailsSafeAndIsVisible() {
        var lane = DeviceBinding.lane(gate);
        assertEquals(SecurityDevices.Status.OK, SecurityDevices.status(data, DIM, lane));
        data.territory().equipment().unregister(gate);
        assertEquals(SecurityDevices.Status.MISSING_TARGET, SecurityDevices.status(data, DIM, lane), "the gate is gone");
        var cp = DeviceBinding.checkpoint("x:entry_fr");
        assertEquals(SecurityDevices.Status.OK, SecurityDevices.status(data, DIM, cp));
        data.setDefinitions(data.definitions().withoutCheckpoint("x:entry_fr"));
        assertEquals(SecurityDevices.Status.MISSING_TARGET, SecurityDevices.status(data, DIM, cp), "the checkpoint was deleted");
        assertEquals(SecurityDevices.Status.MISSING_TARGET, SecurityDevices.status(data, DIM, new DeviceBinding(DeviceBinding.Kind.LANE, "not-a-uuid")), "a corrupt binding");
    }

    @Test void localControlsNeedAuthorityOverWhatTheDeviceServes() {
        var lane = DeviceBinding.lane(gate);
        assertTrue(SecurityDevices.mayControl(data, frAdmin, lane));
        assertFalse(SecurityDevices.mayControl(data, deAdmin, lane));
        assertFalse(SecurityDevices.mayControl(data, nobody, lane));
        assertTrue(SecurityDevices.mayControl(data, operator, DeviceBinding.NONE), "an unbound device can be tested by an administrator");
        assertFalse(SecurityDevices.mayControl(data, frAdmin, DeviceBinding.NONE));
    }

    @Test void clearingNeedsTheSameAuthority() {
        var lane = DeviceBinding.lane(gate);
        assertEquals("borderlink.security.err.denied", SecurityDevices.bind(data, deAdmin, DIM, lane, DeviceBinding.NONE, NOW).key());
        assertTrue(SecurityDevices.bind(data, frAdmin, DIM, lane, DeviceBinding.NONE, NOW).ok());
        data.territory().equipment().unregister(gate);
        data.bms().forget(gate);   // what EquipmentSync does when the gate is removed
        assertTrue(SecurityDevices.bind(data, operator, DIM, lane, DeviceBinding.NONE, NOW).ok(), "an administrator can clear a binding whose target is gone");
        assertFalse(SecurityDevices.bind(data, frAdmin, DIM, lane, DeviceBinding.NONE, NOW).ok(), "but a country admin cannot, as authority no longer resolves");
    }

    @Test void rebindingNeedsAuthorityOverBothTheOldAndNewTarget() {
        var french = DeviceBinding.lane(gate);
        var german = DeviceBinding.checkpoint("x:exit_de");
        assertEquals("borderlink.security.err.denied", SecurityDevices.bind(data, deAdmin, DIM, french, german, NOW).key(), "cannot take over another authority's device");
        assertEquals("borderlink.security.err.denied", SecurityDevices.bind(data, frAdmin, DIM, french, german, NOW).key(), "cannot bind to another authority's checkpoint");
        assertTrue(SecurityDevices.bind(data, frAdmin, DIM, french, DeviceBinding.checkpoint("x:entry_fr"), NOW).ok());
        assertTrue(SecurityDevices.bind(data, operator, DIM, french, german, NOW).ok());
        data.territory().equipment().unregister(gate);
        data.bms().forget(gate);
        assertEquals("borderlink.security.err.denied", SecurityDevices.bind(data, deAdmin, DIM, french, german, NOW).key(), "stale bindings need an operator to recover");
        assertTrue(SecurityDevices.bind(data, operator, DIM, french, german, NOW).ok());
    }

    @Test void aLaneBoundDeviceReactsOnlyToItsLaneAndACheckpointBoundOneToEveryLaneOfIt() {
        UUID otherLane = UUID.randomUUID();
        var board = new AlarmBoard();
        var t = new AlarmBoard.Timing(120, 200);
        board.raise(UUID.randomUUID(), otherLane, "x:entry_fr", SecurityAlarm.Kind.HOLDER_MISMATCH, 0, t);
        assertFalse(DeviceBinding.lane(gate).outputAt(board, 10).visual(), "another lane's incident does not move this lane's device");
        assertTrue(DeviceBinding.lane(otherLane).outputAt(board, 10).visual());
        assertTrue(DeviceBinding.checkpoint("x:entry_fr").outputAt(board, 10).visual(), "the checkpoint-wide device deliberately reacts to any lane of it");
        assertFalse(DeviceBinding.checkpoint("x:exit_de").outputAt(board, 10).visual());
    }

    @Test void aLaneIdFromAClientThatIsNotAUuidIsNoBindingAtAll() {
        assertEquals(DeviceBinding.NONE, DeviceBinding.kindOfId(DeviceBinding.Kind.LANE, "not-a-uuid"));
        assertEquals(DeviceBinding.lane(gate), DeviceBinding.kindOfId(DeviceBinding.Kind.LANE, gate.toString()));
    }
}
