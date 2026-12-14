package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ConsoleScopeTest {
    @Test void groupConfigurationCannotAddAnotherAuthorityOrEscalateToGlobal() {
        var data = new BorderLinkData();
        data.setDefinitions(Definitions.EMPTY.withCheckpoint(new Checkpoint("x:in", "Entry", "x:a", "x:b"))
                .withCheckpoint(new Checkpoint("x:out", "Return", "x:b", "x:a")));
        var scope = Scope.of(false, Set.of("x:b"));
        var id = UUID.randomUUID();
        data.territory().equipment().register(id, BuiltinEquipmentTypes.GATE, "minecraft:overworld", 1, 2, 3, UUID::randomUUID);
        data.bms().setHandBound(id,"x:in");
        assertTrue(ConsoleService.valid(data, scope, "gate:"+id));
        assertFalse(ConsoleService.valid(data, scope, "global"));
        assertFalse(ConsoleService.valid(data, scope, "checkpoint:x:in,checkpoint:x:out"));
        assertTrue(ConsoleService.valid(data, Scope.ALL, "checkpoint:x:in,checkpoint:x:out"));
        data.bms().setHandBound(id,"x:out");
        assertFalse(ConsoleService.valid(data, scope, "gate:"+id));
    }
}
