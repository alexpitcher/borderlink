package io.github.alexpitcher.borderlink.core.territory;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class EquipmentRegistryTest {

    private static final String OW = "minecraft:overworld";
    private int seq;

    private UUID fresh() { return new UUID(0, ++seq); }

    @Test
    void newEquipmentGetsAnIdAndIsStableAcrossReRegistration() {
        EquipmentRegistry r = new EquipmentRegistry();
        Equipment a = r.register(null, BuiltinEquipmentTypes.GATE, OW, 1, 64, 1, this::fresh);
        assertEquals(a, r.register(a.id(), BuiltinEquipmentTypes.GATE, OW, 1, 64, 1, this::fresh), "a chunk reload keeps the same identity");
        assertEquals(a, r.register(null, BuiltinEquipmentTypes.GATE, OW, 1, 64, 1, this::fresh), "even if the block entity forgot its id");
        assertEquals(1, r.size());
    }

    @Test
    void aCopyOfARegisteredBlockGetsAFreshId() {
        EquipmentRegistry r = new EquipmentRegistry();
        Equipment a = r.register(null, BuiltinEquipmentTypes.GATE, OW, 1, 64, 1, this::fresh);
        Equipment copy = r.register(a.id(), BuiltinEquipmentTypes.GATE, OW, 50, 64, 50, this::fresh);
        assertNotEquals(a.id(), copy.id());
        assertEquals(2, r.size());
        assertTrue(r.get(a.id()).orElseThrow().sameSpot(OW, 1, 64, 1), "the original keeps its place and id");
    }

    @Test
    void unregisterFreesTheSpotAndTheIdIsNotReusedForOtherEquipment() {
        EquipmentRegistry r = new EquipmentRegistry();
        Equipment a = r.register(null, BuiltinEquipmentTypes.KIOSK, OW, 1, 64, 1, this::fresh);
        assertTrue(r.unregister(a.id()));
        assertFalse(r.unregister(a.id()));
        assertTrue(r.at(OW, 1, 64, 1).isEmpty());
    }

    @Test
    void aDifferentKindReplacingAMachineRetiresTheOldIdentity() {
        EquipmentRegistry r = new EquipmentRegistry();
        Equipment gate = r.register(null, BuiltinEquipmentTypes.GATE, OW, 1, 64, 1, this::fresh);
        Equipment kiosk = r.register(null, BuiltinEquipmentTypes.KIOSK, OW, 1, 64, 1, this::fresh);
        assertNotEquals(gate.id(), kiosk.id());
        assertTrue(r.get(gate.id()).isEmpty());
    }

    @Test
    void changesNotifyTheListener() {
        EquipmentRegistry r = new EquipmentRegistry();
        int[] n = {0};
        r.setChangeListener(() -> n[0]++);
        Equipment a = r.register(null, BuiltinEquipmentTypes.GATE, OW, 1, 64, 1, this::fresh);
        r.register(a.id(), BuiltinEquipmentTypes.GATE, OW, 1, 64, 1, this::fresh);   // no change
        r.update(a.withSetting(new GateSetting(Direction.ARRIVAL, "uk", "", LaneMode.ALL)));
        r.unregister(a.id());
        assertEquals(3, n[0]);
    }
}
