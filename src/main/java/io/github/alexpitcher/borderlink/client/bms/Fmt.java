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

    static String country(Map<String, String> names, String id) { return io.github.alexpitcher.borderlink.core.territory.GateSetting.ANY_COUNTRY.equals(id) ? net.minecraft.client.resources.language.I18n.get("borderlink.dash.gate.any_country") : id.isEmpty() ? "—" : names.getOrDefault(id, id); }

    static net.minecraft.util.FormattedCharSequence clip(net.minecraft.client.gui.Font font, Component c, int width) {
        return net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(c, Math.max(4, width)));
    }

    static String orDash(String s) { return s == null || s.isEmpty() ? "—" : s; }

    /**
     * A recorded admission basis ({@code visa_free:group:union}, {@code authorization:eta:country:x:fr}, {@code own_national} ...) in words.
     * Unknown shapes fall back to the raw key so nothing is hidden.
     */
    static Component basis(String key) {
        if (key == null || key.isEmpty()) return Component.literal("—");
        if (key.equals("own_national") || key.equals("resident")) return Component.translatable("borderlink.bms.basis." + key);
        String head, tail;
        if (key.startsWith("authorization:")) {
            String rest = key.substring("authorization:".length());
            int i = rest.indexOf(':');
            head = i < 0 ? rest : rest.substring(0, i);
            tail = i < 0 ? "" : rest.substring(i + 1);
            return withSource(Component.translatable("borderlink.bms.basis.authorization", Component.translatable("borderlink.imm.kind." + head)), tail);
        }
        int i = key.indexOf(':');
        head = i < 0 ? key : key.substring(0, i);
        tail = i < 0 ? "" : key.substring(i + 1);
        if (head.equals("transit")) return withSource(Component.translatable("borderlink.bms.basis.transit"), tail);
        return switch (head) {
            case "free_movement", "visa_free", "eta_required", "visa_required" -> withSource(Component.translatable("borderlink.imm.access." + head), tail);
            default -> Component.literal(key);
        };
    }

    private static Component withSource(Component what, String source) {
        if (source.startsWith("group:")) return Component.translatable("borderlink.bms.basis.via_group", what, source.substring(6));
        if (source.startsWith("country:")) return Component.translatable("borderlink.bms.basis.via_country", what);
        if (source.startsWith("agreement:")) return Component.translatable("borderlink.bms.basis.via_agreement", what);
        if (source.equals("fallback")) return Component.translatable("borderlink.bms.basis.via_fallback", what);
        return what;
    }

    static Component authStatus(io.github.alexpitcher.borderlink.core.immigration.Authorization.Status st) {
        return Component.translatable("borderlink.imm.auth_status." + st.name().toLowerCase(java.util.Locale.ROOT));
    }

    static int authColour(io.github.alexpitcher.borderlink.core.immigration.Authorization.Status st) {
        return switch (st) {
            case ACTIVE -> Palette.OK;
            case NOT_YET_VALID -> Palette.WARN;
            default -> Palette.BAD;
        };
    }

    static Component entriesUsed(int used, int entries) {
        return entries == 0 ? Component.translatable("borderlink.bms.auth.unlimited", used) : Component.literal(used + "/" + entries);
    }
}
