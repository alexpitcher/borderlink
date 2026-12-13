package io.github.alexpitcher.borderlink.item;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A passport is only a <em>reference</em> to a server-side registry record ({@code PassportId}). Everything the
 * server decides on (holder, status, expiry) comes from the registry, never from this stack. The cosmetic keys
 * ({@code Country}, {@code Serial}, {@code Holder}) are shown in the tooltip and carry no authority, so editing
 * them with commands or an NBT editor gains nothing.
 */
public final class ItemPassport extends Item {

    public static final String KEY_ID = "PassportId";
    public static final String KEY_COUNTRY = "Country";
    public static final String KEY_SERIAL = "Serial";
    public static final String KEY_HOLDER = "Holder";

    public ItemPassport(Properties properties) {
        super(properties);
    }

    public static Optional<UUID> passportId(ItemStack stack) {
        if (!(stack.getItem() instanceof ItemPassport)) return Optional.empty();
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(KEY_ID)) return Optional.empty();
        try {
            return Optional.of(NbtUtils.loadUUID(tag.get(KEY_ID)));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    public static ItemStack create(UUID passportId, String countryName, String serial, String holderName) {
        ItemStack stack = new ItemStack(io.github.alexpitcher.borderlink.Items.PASSPORT.get());
        CompoundTag tag = stack.getOrCreateTag();
        tag.put(KEY_ID, NbtUtils.createUUID(passportId));
        tag.putString(KEY_COUNTRY, countryName);
        tag.putString(KEY_SERIAL, serial);
        tag.putString(KEY_HOLDER, holderName);
        return stack;
    }

    /**
     * Right-click opens the booklet. The server decides what it shows ({@code Booklet}): the item only names a registry record, and only
     * that record's holder gets its pages. Anyone else holding the item (picked up, copied, traded) is told it is not theirs.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        var data = io.github.alexpitcher.borderlink.persist.BorderLinkData.get(sp.server);
        var result = io.github.alexpitcher.borderlink.core.booklet.Booklet.build(sp.getUUID(), passportId(stack).orElse(null), data.passports(),
                data.immigration().authorizations(), data.ledger(), data.definitions(), sp.server.overworld().getGameTime(), System.currentTimeMillis());
        if (result.ok()) io.github.alexpitcher.borderlink.net.BorderLinkNet.send(sp, new io.github.alexpitcher.borderlink.net.BorderLinkNet.BookletMessage(result.snapshot()));
        else sp.displayClientMessage(Component.translatable("borderlink.booklet.refused." + result.refusal().name().toLowerCase(java.util.Locale.ROOT)), true);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        CompoundTag tag = stack.getTag();
        if (tag == null) return;
        lines.add(Component.literal(tag.getString(KEY_COUNTRY)).withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal(tag.getString(KEY_SERIAL)).withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.literal(tag.getString(KEY_HOLDER)).withStyle(ChatFormatting.DARK_GRAY));
    }
}
