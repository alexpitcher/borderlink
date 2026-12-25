package io.github.alexpitcher.borderlink.compat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.core.board.BoardRules;
import io.github.alexpitcher.borderlink.core.board.ConfirmedServices;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.server.ServerLifecycleHooks;

/**
 * Listens to RailwayLink's published service events (its API version 1, JSON schema 1), when that optional mod is installed. Read-only: RailwayLink alone decides
 * what is held or cancelled. Only CONFIRMED events count. No RailwayLink class is named in code, so BorderLink neither needs it to build nor to run. Server thread.
 */
public final class RailwayLinkEvents {

    private static final String API = "io.github.alexpitcher.railwaylink.api.";
    private static final ConfirmedServices SERVICES = new ConfirmedServices();

    private RailwayLinkEvents() {}

    public static void listen() {
        if (!ModList.get().isLoaded("railwaylink")) return;
        try {
            int version = Class.forName(API + "RailwayLinkApi").getField("VERSION").getInt(null);
            if (version != 1) { Init.LOGGER.warn("RailwayLink's API is version {}; station boards know version 1, so they will not say why a train is held or cancelled", version); return; }
            Class<? extends Event> type = Class.forName(API + "RailwayServiceEvent").asSubclass(Event.class);
            Method event = type.getMethod("event"), json = event.getReturnType().getMethod("toJson");
            subscribe(type, e -> {
                try { accept(ServerLifecycleHooks.getCurrentServer(), (String) json.invoke(event.invoke(e))); }
                catch (ReflectiveOperationException | RuntimeException x) { Init.LOGGER.warn("A RailwayLink service event could not be read", x); }
            });
            Init.LOGGER.info("Station boards show the departures RailwayLink confirms as held or cancelled");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError x) {
            Init.LOGGER.warn("RailwayLink is installed but its service events could not be read; station boards show the timetable only", x);
        }
    }

    private static <T extends Event> void subscribe(Class<T> type, Consumer<T> listener) { MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, type, listener); }

    /** One event in RailwayLink's stable JSON form. */
    public static void accept(MinecraftServer server, String json) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        if (server == null || o.get("schema").getAsInt() != 1 || !"CONFIRMED".equals(o.get("status").getAsString())) return;
        String type = o.get("type").getAsString(), subject = o.get("subject").getAsString();
        if (type.equals("DEPOT_CLEARED") || type.equals("DEPOT_DEPLOYED") || type.equals("DEPOT_GENERATED")) { SERVICES.depotChanged(subject); return; }
        ConfirmedServices.Change change = switch (type) {
            case "DEPARTURE_HELD" -> ConfirmedServices.Change.HELD;
            case "DEPARTURE_CANCELLED" -> ConfirmedServices.Change.CANCELLED;
            case "DEPARTURE_RELEASED", "DEPARTURE_HOLD_WITHDRAWN", "CONTROL_EXPIRED" -> ConfirmedServices.Change.RUNNING;
            default -> null;
        };
        if (change == null || !o.has("sidingId") || !o.has("departureIndex")) return;
        var key = new ConfirmedServices.Key(o.get("dimension").getAsString(), o.get("sidingId").getAsLong(), o.get("departureIndex").getAsInt());
        ConfirmedServices.Entry entry = SERVICES.confirm(key, change, subject, System.currentTimeMillis());
        if (entry != null) io.github.alexpitcher.borderlink.block.BoardFeed.source().ifPresent(s -> s.calls(server, key.dimension(), key.sidingId(), key.departureIndex(),
                calls -> SERVICES.calls(key, entry, calls.stream().map(RailwayLinkEvents::train).toList())));
    }

    public static BoardRules.Train train(TimetableSource.Raw r) {
        return new BoardRules.Train(r.platformId(), r.routeId(), r.expected(), r.departure(), r.deviation(), r.realtime(), r.terminating(), r.destination(), r.routeName(), r.routeNumber(), r.routeColour());
    }

    public static List<BoardRules.Confirmed> confirmed(List<BoardRules.Plat> platforms, long now, long afterMs) {
        return SERVICES.size() == 0 ? List.of() : SERVICES.at(id -> platforms.stream().anyMatch(p -> p.id() == id), now, afterMs);
    }

    public static void clear() { SERVICES.clear(); }
}
