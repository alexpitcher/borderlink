package io.github.alexpitcher.borderlink.item;

import io.github.alexpitcher.borderlink.Items;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * A paper souvenir of one confirmed crossing, printed by the holder from the booklet's receipt (#137). It is cosmetic only: a snapshot of the
 * receipt's fields as they were when it was printed. Nothing reads it back: no gate, reader, policy or kiosk accepts it, and editing it with
 * commands or an NBT editor gains nothing, the same as the passport's display keys. The server only prints one for an event in the
 * <em>requesting player's own</em> ledger, so nobody can print another player's crossing, and printing the same event again while one is held
 * gives nothing new.
 */
public final class ItemReceipt extends Item {

    public static final String KEY_RECEIPT = "Receipt";
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);

    public ItemReceipt(Properties properties) {
        super(properties);
    }

    public static ItemStack create(CompoundTag stamp) {
        ItemStack stack = new ItemStack(Items.BORDER_RECEIPT.get());
        stack.getOrCreateTag().put(KEY_RECEIPT, ReceiptSnapshot.of(stamp));
        return stack;
    }

    public static Optional<UUID> eventId(ItemStack stack) {
        if (!(stack.getItem() instanceof ItemReceipt) || stack.getTag() == null || !stack.getTag().contains(KEY_RECEIPT)) return Optional.empty();
        CompoundTag r = stack.getTag().getCompound(KEY_RECEIPT);
        return r.hasUUID("id") ? Optional.of(r.getUUID("id")) : Optional.empty();
    }

    /** Give the receipt for this event unless the player already carries it. True if one was handed over. */
    public static boolean handOver(ServerPlayer player, CompoundTag stamp) {
        UUID id = stamp.hasUUID("id") ? stamp.getUUID("id") : null;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (id != null && eventId(inv.getItem(i)).filter(id::equals).isPresent()) return false;
        }
        ItemStack stack = create(stamp);
        if (!inv.add(stack)) player.drop(stack, false);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        if (stack.getTag() == null || !stack.getTag().contains(KEY_RECEIPT)) return;
        CompoundTag r = stack.getTag().getCompound(KEY_RECEIPT);
        boolean entry = r.getString("clearance").equals("ENTRY");
        String from = r.getString("from_name"), to = r.getString("to_name");
        Component kind = Component.translatable(entry ? "borderlink.stamp.entry" : "borderlink.stamp.departure");
        tooltip.add((from.isEmpty() && to.isEmpty() ? kind : kind.copy().append(": " + (from.isEmpty() ? "?" : from) + " -> " + (to.isEmpty() ? "?" : to))).copy().withStyle(ChatFormatting.GRAY));
        line(tooltip, "borderlink.pass.receipt.checkpoint", r.getString("checkpoint"));
        line(tooltip, "borderlink.pass.receipt.authority", r.getString("authority_name"));
        long at = r.getLong("at");
        line(tooltip, "borderlink.pass.receipt.time", at < 0 ? null : DATE_TIME.format(Instant.ofEpochMilli(at)) + " UTC");
        line(tooltip, "borderlink.pass.receipt.passport", r.getString("serial"));
        long stay = r.getLong("stay_until");
        line(tooltip, "borderlink.pass.receipt.stay_until", stay > 0 ? DATE_TIME.format(Instant.ofEpochMilli(stay)) + " UTC" : null);
        if (r.hasUUID("id")) tooltip.add(Component.translatable("borderlink.pass.receipt.ref", r.getUUID("id").toString().substring(0, 8)).withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("borderlink.item.receipt.souvenir").withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
    }

    private static void line(List<Component> tooltip, String labelKey, @Nullable String value) {
        if (value == null || value.isEmpty()) return;
        tooltip.add(Component.translatable(labelKey).copy().withStyle(ChatFormatting.DARK_GRAY).append(Component.literal("  " + value).withStyle(ChatFormatting.GRAY)));
    }
}
