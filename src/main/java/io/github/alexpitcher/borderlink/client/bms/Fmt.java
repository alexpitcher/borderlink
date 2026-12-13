package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** Text and colour helpers for the BMS screens. Times are shown in UTC, always labelled, never converted silently. */
final class Fmt {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM-dd").withZone(ZoneOffset.UTC);

    private Fmt() {}

    static Component time(long millis) {
        return millis < 0 ? Component.translatable("borderlink.bms.unknown_time") : Component.literal(DATE_TIME.format(Instant.ofEpochMilli(millis)) + " UTC");
    }

    private static final DateTimeFormatter COMPACT = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneOffset.UTC);

    /** Table form of a UTC time (the year and the zone are in the detail panel). */
    static String compactTime(long millis) { return millis < 0 ? "—" : COMPACT.format(Instant.ofEpochMilli(millis)); }

    static String shortTime(long millis) { return millis < 0 ? "—" : DATE_TIME.format(Instant.ofEpochMilli(millis)); }

    static String day(long millis) { return DAY.format(Instant.ofEpochMilli(millis)); }

    static int colour(Outcome o) {
        return switch (o) { case CLEARED -> Palette.OK; case REFUSED -> Palette.BAD; case INTERRUPTED -> Palette.WARN; case ABANDONED -> 0xFFC0A060; };
    }

    static Component outcome(Outcome o) { return Component.translatable("borderlink.bms.outcome." + o.name().toLowerCase(java.util.Locale.ROOT)); }

    static Component clearance(BorderEvent e) { return Component.translatable("borderlink.bms.clearance." + (e.directionKnown() ? e.clearance().name().toLowerCase(java.util.Locale.ROOT) : "unknown")); }

    /** The reason of a refused/interrupted/abandoned event, translated; empty for a cleared one. */
    static Component reason(BorderEvent e) {
        if (e.reason().isEmpty()) return Component.empty();
        return Component.translatableWithFallback("borderlink.bms.reason." + e.reason(), e.reason());
    }

    static String country(Map<String, String> names, String id) { return id.isEmpty() ? "—" : names.getOrDefault(id, id); }

    static net.minecraft.util.FormattedCharSequence clip(net.minecraft.client.gui.Font font, Component c, int width) {
        return net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(c, Math.max(4, width)));
    }

    static String orDash(String s) { return s == null || s.isEmpty() ? "—" : s; }
}
