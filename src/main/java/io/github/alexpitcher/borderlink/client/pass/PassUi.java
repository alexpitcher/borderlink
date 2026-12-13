package io.github.alexpitcher.borderlink.client.pass;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Text, time and drawing helpers shared by the booklet and the kiosk. Real (UTC) times are always labelled; nothing is converted to the game clock. */
final class PassUi {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC);

    static final int OK = 0xFF2E8B57, WARN = 0xFFC77700, BAD = 0xFFB3261E, NEUTRAL = 0xFF6B7280;

    private PassUi() {}

    /** A UTC instant, or the honest "time not recorded" for an unknown one (never a guess). */
    static Component utc(long millis) {
        return millis < 0 ? Component.translatable("borderlink.pass.time_unknown") : Component.literal(DATE_TIME.format(Instant.ofEpochMilli(millis)) + " UTC");
    }

    static String utcDate(long millis) { return millis <= 0 ? "—" : DATE.format(Instant.ofEpochMilli(millis)); }

    static FormattedCharSequence clip(Font font, Component c, int width) {
        return net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(c, Math.max(4, width)));
    }

    static List<net.minecraft.util.FormattedCharSequence> wrap(Font font, Component text, int width) {
        return font.split(text, Math.max(20, width));
    }

    static Component tr(CompoundTag t, String keyField, String argsField) {
        return Component.translatable(t.getString(keyField), args(t, argsField));
    }

    static Object[] args(CompoundTag t, String field) {
        var l = t.getList(field, Tag.TAG_STRING);
        Object[] out = new Object[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = l.getString(i);
        return out;
    }

    static int statusColour(String status) {
        return switch (status) { case "valid", "active" -> OK; case "expired", "exhausted" -> WARN; case "revoked" -> BAD; case "not_yet_valid" -> 0xFF2563EB; default -> NEUTRAL; };
    }

    static Component statusText(String status) { return Component.translatable("borderlink.pass.status." + status); }

    static Component kind(String kind) { return Component.translatable("borderlink.imm.kind." + kind.toLowerCase(Locale.ROOT)); }

    static int argb(int rgb) { return 0xFF000000 | (rgb & 0xFFFFFF); }

    static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t), bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** Readable ink on a given background. */
    static int ink(int bg) {
        double l = (0.299 * ((bg >> 16) & 255) + 0.587 * ((bg >> 8) & 255) + 0.114 * (bg & 255)) / 255.0;
        return l > 0.6 ? 0xFF1B1B1B : 0xFFF4F1E8;
    }

    /** A rounded-corner-ish filled rectangle (corners notched by one pixel), the booklet's and terminal's basic surface. */
    static void panel(GuiGraphics g, int x, int y, int w, int h, int fill, int edge) {
        g.fill(x + 1, y, x + w - 1, y + h, edge);
        g.fill(x, y + 1, x + w, y + h - 1, edge);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    /** The lang key of a language-dependent text for a country: {@code base + "." + code}; the caller falls back to the plain key. */
    static Component localised(String key, Object... a) { return Component.translatable(key, a); }
}
