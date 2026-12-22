package io.github.alexpitcher.borderlink.client.dashboard;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.DashboardService;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardModel;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.EquipmentInfo;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Dev-only screenshots of the departure gate's foreign picker in the gate setup screen (#264): a departure to one country, then to
 * "any country". Runs with {@code ./gradlew runClient -Ppicker}; writes {@code run/screenshots/picker_*.png}.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class PickerShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.picker");
    private static final String OW = "minecraft:overworld";
    private static final String COUNTRY = "borderlink_example:borealis";
    private static final String FOREIGN = "borderlink_example:aurelia";

    private interface Step { boolean run(Minecraft mc, MinecraftServer s, long ms); }

    private static final List<Step> STEPS = new ArrayList<>();
    private static int step = -1, tick, joinedAt = -1;
    private static long stepStart;
    private static boolean worldRequested;
    private static UUID gateId;
    private static DashboardSnapshot snapshot;

    private PickerShowcase() {}

    static {
        server((mc, s) -> setUp(s));
        settle(600);
        openPicker(false, "picker_01_departure_to_aurelia");
        openPicker(true, "picker_02_departure_to_any_country");
        server((mc, s) -> Init.LOGGER.info("[PickerShowcase] done"));
        step((mc, s, ms) -> { mc.stop(); return true; });
    }

    /** Server side: a claimed country with a departure gate on its edge, configured to {@code foreign} (or any country). */
    private static void setUp(MinecraftServer s) {
        BorderLinkData data = BorderLinkData.get(s);
        var admin = admin(s);
        data.setDefinitions(ExampleData.load().definitions());
        var presets = presets(data);
        var added = TerritoryService.addCountry(data, presets, admin, COUNTRY, s.overworld().getGameTime());
        // the example data may already have the country in this world; that is fine, it only has to be there
        if (!added.ok() && added.failure() != TerritoryService.Failure.COUNTRY_EXISTS) throw new IllegalStateException("could not add the country: " + added.failure());
        var claimed = TerritoryService.applyEdits(data, admin, data.territory().map().revision(),
                List.of(new Edit.Add(COUNTRY, OW, Rect.ofCorners(0, 0, 40, 40))), s.overworld().getGameTime());
        if (!claimed.ok()) throw new IllegalStateException("could not claim the territory: " + claimed.failure());
        var gate = data.territory().equipment().register(null, BuiltinEquipmentTypes.GATE, OW, 10, 64, 10, UUID::randomUUID);
        gateId = gate.id();
    }

    /** Opens the gate setup screen for the gate on the client, after the server has configured it. */
    private static void openPicker(boolean any, String name) {
        server((mc, s) -> {
            BorderLinkData data = BorderLinkData.get(s);
            String foreign = any ? GateSetting.ANY_COUNTRY : FOREIGN;
            var set = TerritoryService.configureGate(data, admin(s), gateId, io.github.alexpitcher.borderlink.core.territory.Direction.DEPARTURE,
                    foreign, "", LaneMode.ALL, s.overworld().getGameTime());
            if (!set.ok()) throw new IllegalStateException("could not configure the gate: " + set.failure());
            snapshot = DashboardService.snapshot(data, presets(data), admin(s), OW, 10, 10, List.of(), e -> true);
        });
        step((mc, s, ms) -> {
            // the screen is opened on the client thread, from the snapshot the server just made
            EquipmentInfo info = snapshot.equipment().stream().filter(e -> e.id().equals(gateId)).findFirst().orElseThrow();
            mc.execute(() -> mc.setScreen(new GateScreen(null, new DashboardModel(snapshot), info)));
            return ms > 400;
        });
        settle(1200);
        shot(name);
    }

    /**
     * A preset catalog for the example countries, built from their definitions. The runtime's datapack presets are not reliably loaded
     * in this showcase's world (UNKNOWN_PRESET on CI), and the picker needs only the countries themselves.
     */
    private static io.github.alexpitcher.borderlink.core.preset.PresetCatalog presets(BorderLinkData data) {
        var builder = io.github.alexpitcher.borderlink.core.preset.PresetCatalog.builder();
        for (String id : List.of(COUNTRY, FOREIGN)) {
            var country = data.definitions().country(id).orElseThrow(() -> new IllegalStateException("no example country " + id));
            builder.datapack(new io.github.alexpitcher.borderlink.core.preset.CountryPreset(country, "datapack"));
        }
        return builder.build();
    }

    private static TerritoryService.Actor admin(MinecraftServer s) {
        ServerPlayer pl = s.getPlayerList().getPlayers().get(0);
        return new TerritoryService.Actor(pl.getUUID(), pl.getGameProfile().getName(), true);
    }

    // ------------------------------------------------------------------------------------------ step builders

    private static void step(Step st) { STEPS.add(st); }

    private static void server(BiConsumer<Minecraft, MinecraftServer> a) {
        boolean[] done = {false};
        step((mc, s, ms) -> {
            if (!done[0]) { done[0] = true; s.execute(() -> a.accept(mc, s)); }
            return ms > 150;
        });
    }

    private static void settle(long millis) { step((mc, s, ms) -> ms >= millis); }

    private static void shot(String name) {
        boolean[] done = {false};
        step((mc, s, ms) -> {
            if (!done[0]) {
                done[0] = true;
                Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[PickerShowcase] {}", c.getString()));
            }
            return ms > 250;
        });
    }

    // ------------------------------------------------------------------------------------------ the world and the tick

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (mc.level == null) {
            // the title screen, or (on a CI runner, which opens the accessibility onboarding first) whatever screen sits over it
            if (!worldRequested && tick > 60 && (mc.screen instanceof TitleScreen || (tick > 600 && mc.screen != null && mc.getOverlay() == null))) {
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel("bl_picker",
                        new LevelSettings("bl_picker", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(7L, false, false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 160) return;
        MinecraftServer server = mc.getSingleplayerServer();
        long now = System.currentTimeMillis();
        if (step < 0) { step = 0; stepStart = now; }
        if (step >= STEPS.size()) return;
        if (STEPS.get(step).run(mc, server, now - stepStart)) { step++; stepStart = now; }
    }
}
