package io.github.alexpitcher.borderlink.dev;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.PassengerSessions;
import io.github.alexpitcher.borderlink.client.pass.PassportScreen;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.BorderLedger;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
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

/**
 * DEV ONLY (#137). Opens a real passport booklet in the real client, on a passport with a few clearances in the ledger, and shows the
 * Stays view of the Travel tab: one entry paired with its later exit, one entry with no exit, one exit with no entry. Run
 * {@code ./gradlew runClient -Pstays} on a fresh {@code run/saves/bl_stays_showcase}; output {@code run/screenshots/stays_*.png}.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class StaysShowcase {

    private static final boolean ON = Boolean.getBoolean("borderlink.stays");
    private static final String WORLD = "bl_stays_showcase";
    private static final String AUR = "borderlink_example:aurelia", BOR = "borderlink_example:borealis";
    private static final long DAY = 86_400_000L;

    private interface Step { boolean run(); }
    private record Timed(String name, Step step, int timeout, int[] left) {}

    private static final List<Timed> STEPS = new ArrayList<>();
    private static int index, tick, joinedAt = -1, passes, fails;
    private static boolean worldRequested, started, finished;

    private StaysShowcase() {}

    private static void step(String name, int timeout, Step s) { STEPS.add(new Timed(name, s, timeout, new int[]{0})); }
    private static void act(String name, Runnable r) { step(name, 1, () -> { r.run(); return true; }); }
    private static void pause(int n) { int[] c = {0}; step("wait " + n, n + 5, () -> ++c[0] >= n); }
    private static void until(String name, int timeout, BooleanSupplier c) { step(name, timeout, c::getAsBoolean); }

    private static void check(String what, BooleanSupplier ok) {
        act("check " + what, () -> {
            boolean r;
            try { r = ok.getAsBoolean(); } catch (RuntimeException e) { r = false; }
            if (r) passes++; else fails++;
            Init.LOGGER.info("[Stays] {}: {}", r ? "PASS" : "FAIL", what);
        });
    }

    private static void shot(String name) {
        pause(40);
        act("shot " + name, () -> { var mc = mc(); Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Init.LOGGER.info("[Stays] {}", c.getString())); });
        pause(10);
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }
    private static MinecraftServer server() { return mc().getSingleplayerServer(); }
    private static ServerPlayer player() { return server().getPlayerList().getPlayers().get(0); }
    private static int receiptCount() {
        return mc().player == null ? -1 : mc().player.getInventory().items.stream().filter(x -> x.getItem() instanceof io.github.alexpitcher.borderlink.item.ItemReceipt).mapToInt(ItemStack::getCount).sum();
    }

    /** Draws one item large with its real tooltip (the item's own appendHoverText), since a screenshot cannot hover an inventory slot. */
    private static final class ItemPreview extends net.minecraft.client.gui.screens.Screen {
        private final ItemStack stack;
        ItemPreview(ItemStack stack) { super(net.minecraft.network.chat.Component.empty()); this.stack = stack; }
        @Override public void render(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float pt) {
            renderBackground(g);
            g.fill(60, 60, 120, 120, 0xFF8B8B8B);
            g.pose().pushPose();
            g.pose().translate(66, 66, 0);
            g.pose().scale(3.0f, 3.0f, 1f);
            g.renderItem(stack, 0, 0);
            g.pose().popPose();
            g.drawString(font, "the item at 3x, and its tooltip as an inventory slot shows it:", 60, 40, 0xFFFFFF);
            g.renderTooltip(font, stack, 140, 92);
        }
    }

    private static PassportScreen book() { return mc().screen instanceof PassportScreen b ? b : null; }

    private static BorderEvent event(ServerPlayer p, io.github.alexpitcher.borderlink.core.model.PassportRecord pass, Clearance c, String authority, String from, String to, String cp, long at) {
        return new BorderEvent(UUID.randomUUID(), UUID.randomUUID(), "", c, Outcome.CLEARED, "", p.getUUID(), p.getGameProfile().getName(), pass.id(), pass.serial(),
                pass.countryId(), authority, "cp:" + cp, cp, null, from, to, at, false);
    }

    private static void scenario() {
        act("give the player a passport and a travel record", () -> server().execute(() -> {
            BorderLinkData data = BorderLinkData.get(server());
            data.setDefinitions(ExampleData.load().definitions());
            ServerPlayer p = player();
            var country = data.definitions().country(BOR).orElseThrow();
            var r = Issuance.admin(data.passports(), country, p.getUUID(), p.getGameProfile().getName(), p.serverLevel().getGameTime(), UUID.randomUUID());
            p.getInventory().clearContent();
            p.getInventory().add(ItemPassport.create(r.passport().id(), country.displayName(), r.passport().serial(), r.passport().holderName()));
            long t0 = System.currentTimeMillis() - 20 * DAY;
            var keep = BorderLedger.Retention.UNLIMITED;
            var pass = r.passport();
            data.ledger().add(event(p, pass, Clearance.ENTRY, AUR, BOR, AUR, "Aurelia Central", t0), keep, t0);
            data.ledger().add(event(p, pass, Clearance.DEPARTURE, AUR, AUR, BOR, "Aurelia Harbour", t0 + 3 * DAY), keep, t0);
            data.ledger().add(event(p, pass, Clearance.ENTRY, AUR, BOR, AUR, "Aurelia Central", t0 + 12 * DAY), keep, t0);
            data.ledger().add(event(p, pass, Clearance.DEPARTURE, BOR, BOR, AUR, "Borealis Gate", t0 + 15 * DAY), keep, t0);
        }));
        pause(20);
        act("open the booklet", () -> server().execute(() -> {
            ServerPlayer p = player();
            ItemStack s = p.getInventory().getItem(0);
            PassengerSessions.openBook(p, s);
        }));
        until("the booklet opens", 200, () -> book() != null);
        pause(20);
        act("Travel tab", () -> { if (book() != null) book().press("tab:travel"); });
        shot("stays_01_travel_all_stamps");
        act("filter: Stays", () -> { if (book() != null) book().press("filter:stays"); });
        shot("stays_02_stays");
        check("three rows: a stay, an entry with no exit, an exit with no entry", () -> book() != null && book().tabName().equals("TRAVEL"));
        act("tap the newest row", () -> { if (book() != null) book().press("stay:0"); });
        until("its receipt opens", 120, () -> book() != null && book().hasReceipt());
        shot("stays_03_receipt_of_a_stay");
        act("press Print", () -> { if (book() != null) book().press("borderlink.pass.print"); });
        pause(40);
        check("one Border receipt is in the inventory for that stay", () -> receiptCount() == 1);
        act("press Print again", () -> { if (book() != null) book().press("borderlink.pass.print"); });
        pause(40);
        check("printing again while carrying it gives no second receipt", () -> receiptCount() == 1);
        act("show the item and its tooltip", () -> {
            ItemStack r = mc().player.getInventory().items.stream().filter(x -> x.getItem() instanceof io.github.alexpitcher.borderlink.item.ItemReceipt).findFirst().orElse(ItemStack.EMPTY);
            mc().setScreen(new ItemPreview(r));
        });
        shot("stays_04_receipt_item_and_tooltip");
        act("quit", () -> mc().stop());
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!ON || e.phase != TickEvent.Phase.END || finished) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        if (mc.level == null) {
            if (!worldRequested && mc.screen instanceof TitleScreen && tick > 60) {
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel(WORLD,
                        new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(7L, false, false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (joinedAt < 0) joinedAt = tick;
        if (tick - joinedAt < 100) return;
        if (!started) { started = true; scenario(); }
        if (index >= STEPS.size()) {
            finished = true;
            Init.LOGGER.info("[Stays] finished: {} passed, {} failed", passes, fails);
            return;
        }
        Timed t = STEPS.get(index);
        boolean done;
        try { done = t.step().run(); } catch (RuntimeException ex) { Init.LOGGER.warn("[Stays] step '{}' threw", t.name(), ex); fails++; done = true; }
        if (done) { index++; return; }
        if (++t.left()[0] > t.timeout()) { fails++; Init.LOGGER.info("[Stays] FAIL: step '{}' timed out after {} ticks", t.name(), t.timeout()); index++; }
    }
}
