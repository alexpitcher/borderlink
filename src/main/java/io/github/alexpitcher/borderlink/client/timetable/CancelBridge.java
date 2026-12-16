package io.github.alexpitcher.borderlink.client.timetable;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.net.CancelSyncMessage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.lang.reflect.Method;

/**
 * Hands the server's cancelled passenger-information entries to the JCM passenger displays, which cannot reach BorderLink classes (JCM's script sandbox
 * allows only MTR and JCM's own API). The one shared place both sides can touch is JCM's global register: this writes the JSON text of the whole set
 * under {@value #KEY}, and the optional BorderLink display pack reads it. Nothing else is shared.
 *
 * <p>JCM is not a dependency of BorderLink and may be absent: it is reached by reflection, so without it this does nothing, and a pack used without
 * BorderLink finds no key and behaves exactly as before.
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = Init.MOD_ID, bus = net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE, value = net.minecraftforge.api.distmarker.Dist.CLIENT)
public final class CancelBridge {

    public static final String KEY = "borderlink.cancelled";
    private static final String REGISTER = "com.lx862.mtrscripting.mod.impl.mtr.util.ante.ANTEGlobalRegisterJS";

    private static Method put;
    private static boolean probed;
    private static String last = "";

    private CancelBridge() {}

    public static void receive(CancelSyncMessage m) {
        publish(json(m.body()));
    }

    /** Pure: the register text for a server message. Ids travel as strings (a Minecraft Transit Railway id is a 64-bit number). */
    static String json(CompoundTag body) {
        JsonArray out = new JsonArray();
        ListTag list = body.getList("c", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            JsonObject o = new JsonObject();
            o.addProperty("pl", Long.toString(t.getLong("pl")));
            o.addProperty("rt", Long.toString(t.getLong("rt")));
            o.addProperty("s", t.getLong("s"));
            o.addProperty("until", t.getLong("until"));
            o.addProperty("d", t.getString("d"));
            o.addProperty("n", t.getString("n"));
            o.addProperty("u", t.getString("u"));
            o.addProperty("c", t.getInt("c"));
            o.addProperty("p", t.getString("p"));
            o.addProperty("t", t.getBoolean("t"));
            out.add(o);
        }
        return out.toString();
    }

    /** Leaving a world: displays must not keep another server's cancellations. */
    public static void clear() { publish("[]"); }

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void disconnect(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) { if (probed) clear(); }

    static void publish(String text) {
        last = text;
        try {
            if (!probed) {
                probed = true;
                try { put = Class.forName(REGISTER).getMethod("put", String.class, Object.class); } catch (ReflectiveOperationException | LinkageError e) { put = null; }
            }
            if (put != null) put.invoke(null, KEY, text);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Init.LOGGER.debug("[BorderLink] could not publish cancellations to the display register: {}", e.toString());
        }
    }

    /** For the dev showcase. */
    public static String lastPublished() { return last; }
}
