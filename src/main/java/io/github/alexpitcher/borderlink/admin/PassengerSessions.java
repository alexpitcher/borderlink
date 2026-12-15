package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.net.PassMessage;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who has a passport booklet or a kiosk open, and the checks every request must pass. The client never says who it is, where it
 * stands or which kiosk it is at. For the kiosk the server remembers the block, and on <em>every</em> request re-derives from live
 * state: the player is alive, in the same dimension and within reach, the block is still a passport kiosk, and the country that
 * kiosk belongs to <em>now</em> (a territory reassignment or rebinding takes effect immediately; a request made against the
 * country the screen was opened for is refused and the screen is refreshed). The booklet needs no block, but every request
 * re-checks that the passport is the player's own (see {@link PassengerApi}). Rate limited.
 *
 * <p>An issued, renewed or replaced passport is made durable ({@link BorderLinkData#flush}) <em>before</em> the item is handed over,
 * so a crash can leave a record without an item (recoverable at a kiosk with "replace lost") but never an item for a record that
 * does not exist.
 */
public final class PassengerSessions {

    static final double MAX_DISTANCE = 10.0;
    static final int MAX_PER_SECOND = 20;

    private enum Context { BOOK, KIOSK }

    private record Session(Context context, ResourceKey<Level> dimension, BlockPos pos, String country, long windowStart, int inWindow) {
        Session counted(long now) {
            return now - windowStart >= 20 ? new Session(context, dimension, pos, country, now, 1) : new Session(context, dimension, pos, country, windowStart, inWindow + 1);
        }

        Session withCountry(String c) { return new Session(context, dimension, pos, c, windowStart, inWindow); }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private PassengerSessions() {}

    // ------------------------------------------------------------------ opening

    /** Right-click with a passport. Opens only if the record exists and is this player's; anything else gets the same short refusal. */
    public static void openBook(ServerPlayer player, ItemStack stack) {
        BorderLinkData data = BorderLinkData.get(player.getServer());
        UUID id = ItemPassport.passportId(stack).orElse(null);
        PassengerApi.Ctx c = ctx(player, data, "", null);
        if (id == null || PassengerApi.ownPassport(c, id).isEmpty()) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("borderlink.pass.err.not_yours"), true);
            return;
        }
        SESSIONS.put(player.getUUID(), new Session(Context.BOOK, player.serverLevel().dimension(), BlockPos.ZERO, "", player.serverLevel().getGameTime(), 0));
        CompoundTag a = new CompoundTag();
        a.putUUID("passport", id);
        for (PassengerApi.Out o : PassengerApi.book(c, "book", a)) send(player, PassMessage.Kind.OPEN_BOOK, o.body());
    }

    /** Right-click on a passport kiosk. */
    public static void openKiosk(ServerPlayer player, BlockPos pos, String countryId) {
        ServerLevel level = player.serverLevel();
        SESSIONS.put(player.getUUID(), new Session(Context.KIOSK, level.dimension(), pos, countryId, level.getGameTime(), 0));
        BorderLinkData data = BorderLinkData.get(player.getServer());
        PassengerApi.Out view = PassengerApi.kiosk(ctx(player, data, countryId, pos), "k_home", new CompoundTag()).get(0);
        send(player, PassMessage.Kind.OPEN_KIOSK, view.body());
    }

    public static void close(UUID player) { SESSIONS.remove(player); }

    public static void clear() { SESSIONS.clear(); }

    public static boolean isOpen(UUID player) { return SESSIONS.containsKey(player); }

    // ------------------------------------------------------------------ requests

    public static void handle(ServerPlayer player, String op, CompoundTag args) {
        if (op.equals("close")) { close(player.getUUID()); return; }
        Session s = SESSIONS.get(player.getUUID());
        if (s == null) return;
        ServerLevel level = player.serverLevel();
        s = s.counted(level.getGameTime());
        SESSIONS.put(player.getUUID(), s);
        if (s.inWindow() > MAX_PER_SECOND) { send(player, PassMessage.Kind.ACK, tooFast()); return; }
        if (!player.isAlive() || player.isSpectator()) { end(player, "borderlink.pass.err.too_far"); return; }   // a spectator is not at the terminal
        BorderLinkData data = BorderLinkData.get(player.getServer());
        List<PassengerApi.Out> out;
        if (s.context() == Context.BOOK) {
            if (op.startsWith("k_")) return;   // a booklet session cannot drive the kiosk
            out = PassengerApi.book(ctx(player, data, "", null), op, args);
        } else {
            if (!op.startsWith("k_")) return;
            if (!level.dimension().equals(s.dimension()) || player.distanceToSqr(Vec3.atCenterOf(s.pos())) > MAX_DISTANCE * MAX_DISTANCE) { end(player, "borderlink.pass.err.too_far"); return; }
            if (!level.isLoaded(s.pos()) || !level.getBlockState(s.pos()).is(Blocks.PASSPORT_KIOSK.get())
                    || !(level.getBlockEntity(s.pos()) instanceof BlockEntityPassportKiosk be)) { end(player, "borderlink.pass.err.block_gone"); return; }
            String now = be.effectiveCountryId(level);
            if (now.isEmpty()) { end(player, "borderlink.pass.err.unbound"); return; }
            PassengerApi.Ctx c = ctx(player, data, now, s.pos());
            if (!now.equals(s.country())) {
                // The kiosk changed hands while the screen was open. Nothing the passenger confirmed against the old country may be
                // applied to the new one: refuse, say so, and show the fresh home screen.
                SESSIONS.put(player.getUUID(), s.withCountry(now));
                if (PassengerApi.isMutation(op)) {
                    out = new java.util.ArrayList<>();
                    out.add(PassengerApi.ack(false, "borderlink.pass.err.kiosk_changed", List.of()));
                    out.addAll(PassengerApi.kiosk(c, "k_home", new CompoundTag()));
                    deliver(player, out);
                    return;
                }
            }
            out = PassengerApi.kiosk(c, op, args);
        }
        deliver(player, out);
    }

    private static void deliver(ServerPlayer player, List<PassengerApi.Out> out) {
        PassengerApi.Out granted = out.stream().filter(o -> o.granted() != null).findFirst().orElse(null);
        boolean changed = granted != null;
        for (PassengerApi.Out o : out) if (o.kind() == PassengerApi.Kind.ACK && o.body().getBoolean("ok")) changed = true;
        if (changed) BorderLinkData.flush(player.getServer());   // durable first; only then does the passenger get a physical item
        if (granted != null) hand(player, granted.granted(), granted.replaced());
        for (PassengerApi.Out o : out) {
            PassMessage.Kind k = o.kind() == PassengerApi.Kind.ACK ? PassMessage.Kind.ACK : PassMessage.Kind.VIEW;
            CompoundTag body = o.body();
            if (o.receipt() != null && !io.github.alexpitcher.borderlink.item.ItemReceipt.handOver(player, o.receipt())) {
                body = PassengerApi.ack(true, "borderlink.pass.ok.receipt_have", List.of()).body();   // one event, one receipt: already carried
            }
            send(player, k, body);
        }
        if (!changed && !out.isEmpty() && out.get(0).kind() == PassengerApi.Kind.ACK) {
            Init.LOGGER.debug("[BorderLink] passenger request from {} refused: {}", player.getGameProfile().getName(), out.get(0).body().getString("key"));
        }
    }

    // ------------------------------------------------------------------ the item

    /**
     * Give the item for a record. A renewal or replacement takes the old item out of the inventory in the same step (the old record is
     * already invalid; this just spares the player a dead booklet). A full inventory drops the item at the player's feet; a lost or
     * undelivered item is recoverable at any kiosk of the country.
     */
    static void hand(ServerPlayer player, PassportRecord fresh, PassportRecord old) {
        Country country = BorderLinkData.get(player.getServer()).definitions().country(fresh.countryId()).orElse(null);
        ItemStack stack = ItemPassport.create(fresh, country);
        if (old != null) {
            var inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (ItemPassport.passportId(inv.getItem(i)).filter(old.id()::equals).isPresent()) {
                    inv.setItem(i, stack);
                    return;
                }
            }
        }
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    // ------------------------------------------------------------------ helpers

    private static PassengerApi.Ctx ctx(ServerPlayer player, BorderLinkData data, String kioskCountry, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        return new PassengerApi.Ctx(data, player.getUUID(), player.getGameProfile().getName(), System.currentTimeMillis(), level.getGameTime(), kioskCountry,
                level.dimension().location().toString(), pos == null ? 0 : pos.getX() + 0.5, pos == null ? 0 : pos.getZ() + 0.5, pos != null, level.getDayTime());
    }

    private static CompoundTag tooFast() { return PassengerApi.ack(false, "borderlink.pass.err.too_fast", List.of()).body(); }

    private static void send(ServerPlayer p, PassMessage.Kind kind, CompoundTag body) { BorderLinkNet.send(p, new PassMessage(kind, body)); }

    private static void end(ServerPlayer p, String key) {
        SESSIONS.remove(p.getUUID());
        CompoundTag t = new CompoundTag();
        t.putBoolean("ok", false);
        t.putString("key", key);
        t.put("args", new ListTag());
        send(p, PassMessage.Kind.CLOSE, t);
    }
}
