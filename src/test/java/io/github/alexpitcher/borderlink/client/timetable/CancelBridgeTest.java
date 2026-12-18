package io.github.alexpitcher.borderlink.client.timetable;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

class CancelBridgeTest {

    @Test void registerTextCarriesIdsAsStringsAndEveryDisplayField() {
        CompoundTag t = new CompoundTag();
        t.putLong("pl", Long.MAX_VALUE - 3); t.putLong("rt", 12); t.putLong("s", 1000); t.putLong("until", 2000); t.putString("d", "Страсбург"); t.putString("n", "R");
        t.putString("u", "1"); t.putInt("c", 0xFF0000); t.putString("p", "2"); t.putBoolean("t", true);
        ListTag l = new ListTag(); l.add(t);
        CompoundTag body = new CompoundTag(); body.put("c", l);
        var o = JsonParser.parseString(CancelBridge.json(body)).getAsJsonArray().get(0).getAsJsonObject();
        assertEquals(Long.toString(Long.MAX_VALUE - 3), o.get("pl").getAsString());
        assertEquals("Страсбург", o.get("d").getAsString());
        assertEquals(2000, o.get("until").getAsLong());
        assertTrue(o.get("t").getAsBoolean());
    }

    @Test void anEmptySetIsAnEmptyArrayNotNothing() { assertEquals("[]", CancelBridge.json(new CompoundTag())); }
}
