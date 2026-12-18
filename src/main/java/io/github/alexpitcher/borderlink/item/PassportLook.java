package io.github.alexpitcher.borderlink.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * How a passport item looks, derived only from the cosmetic data written at issuance (never trusted for anything but looks): cover
 * colour, flag, code and language. Everything is data-driven; there is no per-nationality branch anywhere. A stack without the data
 * (creative tab, a very old item) gets a neutral grey cover.
 *
 * @param cover   0xRRGGBB cover cloth colour
 * @param foil    0xRRGGBB foil/ink colour, chosen for contrast with the cover
 * @param ribbon  0xRRGGBB bookmark colour (the flag's second colour when it differs from the cover)
 * @param flag    flag colours (0xRRGGBB), possibly empty
 * @param pattern the flag pattern name (empty = none)
 */
public record PassportLook(
        int cover, int foil, int ribbon, String name, String code, String lang,
        String pattern, List<Integer> flag,
        String headerLine, String titleLine, String documentWord,
        io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem emblem, boolean biometric) {

    public static final int NEUTRAL = 0x5A6270, GOLD = 0xE2C063, DARK_FOIL = 0x3A2E14;

    public PassportLook(int cover, int foil, int ribbon, String name, String code, String lang, String pattern, List<Integer> flag) {
        this(cover, foil, ribbon, name, code, lang, pattern, flag, "", "", "",
                io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.FLAG, false);
    }

    public static PassportLook of(ItemStack stack) {
        return of(stack.getTag());
    }

    public static PassportLook of(CompoundTag tag) {
        if (tag == null || !tag.contains(ItemPassport.KEY_COVER)) return new PassportLook(NEUTRAL, GOLD, GOLD, "", "", "en", "", List.of());
        int cover = tag.getInt(ItemPassport.KEY_COVER) & 0xFFFFFF;
        List<Integer> flag = new ArrayList<>();
        for (int c : tag.getIntArray(ItemPassport.KEY_FLAG)) flag.add(c & 0xFFFFFF);
        if (flag.size() > 4) flag = new ArrayList<>(flag.subList(0, 4));
        int ribbon = flag.size() > 1 ? flag.get(1) : flag.isEmpty() ? GOLD : flag.get(0);
        if (distance(ribbon, cover) < 60) ribbon = flag.stream().filter(c -> distance(c, cover) >= 60).findFirst().orElse(foilFor(cover));
        String lang = tag.getString(ItemPassport.KEY_LANG).toLowerCase(Locale.ROOT);
        var emb = io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.FLAG;
        if (tag.contains(ItemPassport.KEY_EMBLEM)) {
            try { emb = io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.valueOf(tag.getString(ItemPassport.KEY_EMBLEM)); }
            catch (IllegalArgumentException ignored) {}
        }
        return new PassportLook(cover, foilFor(cover), ribbon, tag.getString(ItemPassport.KEY_COUNTRY), tag.getString(ItemPassport.KEY_CODE),
                lang.isEmpty() ? "en" : lang, tag.getString(ItemPassport.KEY_PATTERN), flag,
                tag.getString(ItemPassport.KEY_HEADER), tag.getString(ItemPassport.KEY_TITLE),
                tag.getString(ItemPassport.KEY_WORD), emb, tag.getBoolean(ItemPassport.KEY_BIOMETRIC));
    }

    /** Gold on a dark or saturated cover, dark ink on a light one. */
    public static int foilFor(int cover) { return luminance(cover) > 0.62 ? DARK_FOIL : GOLD; }

    static double luminance(int rgb) { return (0.299 * ((rgb >> 16) & 255) + 0.587 * ((rgb >> 8) & 255) + 0.114 * (rgb & 255)) / 255.0; }

    static int distance(int a, int b) {
        return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) + Math.abs((a & 255) - (b & 255));
    }

    /** The tint colour for the model's tint index (0 cover, 1 foil, 2 ribbon). */
    public int tint(int index) { return index == 0 ? cover : index == 1 ? foil : ribbon; }
}
