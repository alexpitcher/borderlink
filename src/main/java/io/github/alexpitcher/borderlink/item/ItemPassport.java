package io.github.alexpitcher.borderlink.item;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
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

    /** Cosmetic only (cover colour, national code, flag, cover titles/emblem) so a held passport looks like its country without asking the server. */
    public static final String KEY_COVER = "Cover", KEY_CODE = "Code", KEY_PATTERN = "Pattern", KEY_FLAG = "Flag", KEY_LANG = "Lang",
            KEY_HEADER = "CoverHeader", KEY_TITLE = "CoverTitle", KEY_WORD = "CoverWord", KEY_EMBLEM = "CoverEmblem", KEY_BIOMETRIC = "Biometric";

    /** The item for a record of {@code country} (null if the country has since been removed: the item is then plain). */
    public static ItemStack create(io.github.alexpitcher.borderlink.core.model.PassportRecord r, io.github.alexpitcher.borderlink.core.model.Country country) {
        ItemStack stack = create(r.id(), country == null ? r.countryId() : country.displayName(), r.serial(), r.holderName());
        if (country != null) {
            CompoundTag tag = stack.getOrCreateTag();
            var pd = country.passportDesign();
            tag.putInt(KEY_COVER, country.effectivePassportCover());
            tag.putString(KEY_CODE, country.code());
            tag.putString(KEY_PATTERN, country.flag().pattern().name());
            tag.putIntArray(KEY_FLAG, country.flag().colours().stream().mapToInt(Integer::intValue).toArray());
            tag.putString(KEY_LANG, country.languages().isEmpty() ? "en" : country.languages().get(0));
            if (!pd.headerLine().isEmpty()) tag.putString(KEY_HEADER, pd.headerLine());
            if (!pd.titleLine().isEmpty()) tag.putString(KEY_TITLE, pd.titleLine());
            if (!pd.documentWord().isEmpty()) tag.putString(KEY_WORD, pd.documentWord());
            if (pd.emblem() != io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.FLAG) {
                tag.putString(KEY_EMBLEM, pd.emblem().name());
            }
            if (pd.biometricSymbol()) tag.putBoolean(KEY_BIOMETRIC, true);
        }
        return stack;
    }

    /**
     * A copy that carries only what makes a passport look like its country's (cover, flag, language, country name): no passport id,
     * serial or holder. This is what an officer's animation shows; it can be sent to every nearby client and is worthless as a document.
     */
    public static ItemStack cosmeticCopy(ItemStack real) {
        ItemStack copy = new ItemStack(io.github.alexpitcher.borderlink.Items.PASSPORT.get());
        CompoundTag from = real.getTag();
        if (from == null) return copy;
        CompoundTag tag = copy.getOrCreateTag();
        for (String key : new String[]{KEY_COUNTRY, KEY_COVER, KEY_CODE, KEY_PATTERN, KEY_FLAG, KEY_LANG,
                KEY_HEADER, KEY_TITLE, KEY_WORD, KEY_EMBLEM, KEY_BIOMETRIC}) {
            if (from.contains(key)) tag.put(key, from.get(key).copy());
        }
        return copy;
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

    /** Right-click opens the booklet. Server side only; the server decides whether this player may read this passport. */
    @Override
    public net.minecraft.world.InteractionResultHolder<ItemStack> use(Level level, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof net.minecraft.server.level.ServerPlayer sp) {
            io.github.alexpitcher.borderlink.admin.PassengerSessions.openBook(sp, stack);
        }
        return net.minecraft.world.InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> consumer) {
        consumer.accept(io.github.alexpitcher.borderlink.client.render.PassportItemExtensions.INSTANCE);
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
