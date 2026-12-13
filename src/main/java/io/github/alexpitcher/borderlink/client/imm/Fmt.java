package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.core.immigration.Access;
import io.github.alexpitcher.borderlink.core.immigration.Agreement;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Authorization;
import io.github.alexpitcher.borderlink.core.immigration.PolicySummary;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Text helpers for the immigration screens. Real (UTC) times are always labelled; nothing is converted to the game clock. */
public final class Fmt {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC);

    private Fmt() {}

    static String time(long millis) { return millis <= 0 ? "—" : DATE_TIME.format(Instant.ofEpochMilli(millis)) + " UTC"; }

    static String date(long millis) { return millis <= 0 ? "—" : DATE.format(Instant.ofEpochMilli(millis)); }

    static FormattedCharSequence clip(Font font, Component c, int width) {
        return net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(c, Math.max(4, width)));
    }

    static Component access(Access a) { return Component.translatable("borderlink.imm.access." + a.key()); }

    static Component kind(AuthKind k) { return Component.translatable("borderlink.imm.kind." + k.key()); }

    static Component preset(String name) { return Component.translatable("borderlink.imm.preset." + name.toLowerCase(Locale.ROOT)); }

    static Component entries(int n) {
        return n == 0 ? Component.translatable("borderlink.imm.entries_unlimited") : n == 1 ? Component.translatable("borderlink.imm.entries_single") : Component.translatable("borderlink.imm.entries_n", n);
    }

    static Component days(int d, String zeroKey) { return d == 0 ? Component.translatable(zeroKey) : Component.translatable("borderlink.imm.days", d); }

    /** A token from {@link PolicySummary}: {@code @access.x} style words are translated, everything else is shown as it is. */
    static Object arg(String a) { return a.startsWith("@") ? Component.translatable("borderlink.imm." + a.substring(1)) : a; }

    /**
     * One line of {@link PolicySummary}. Rule lines gain a bracketed note for the stay (visa-free) and transit allowance when they are set; offer lines
     * spell out the validity, stay and entries. Everything is translated here, so a language only has to supply messages, never sentence fragments built in code.
     */
    public static Component line(PolicySummary.Line l) {
        String k = l.key();
        List<String> a = l.args();
        if (k.endsWith(".row_group") || k.endsWith(".row_country") || k.endsWith(".fallback")) {
            boolean row = !k.endsWith(".fallback");
            int at = row ? 1 : 0;
            String access = a.get(at);
            String stay = a.get(at + 1), transit = a.get(at + 2);
            List<Component> notes = new java.util.ArrayList<>();
            if (access.equals("@access.visa_free")) notes.add(stay.isEmpty() ? Component.translatable("borderlink.imm.stay_unlimited") : Component.translatable("borderlink.imm.stay_days", stay));
            else if (access.equals("@access.free_movement") && !stay.isEmpty()) notes.add(Component.translatable("borderlink.imm.stay_days", stay));
            if (!transit.isEmpty()) notes.add(Component.translatable("borderlink.imm.transit_hours", transit));
            Component base = row ? Component.translatable(k, a.get(0), arg(access)) : Component.translatable(k, arg(access));
            if (notes.isEmpty()) return base;
            net.minecraft.network.chat.MutableComponent out = base.copy().append(" (");
            for (int i = 0; i < notes.size(); i++) out.append(i == 0 ? notes.get(i) : Component.literal("; ").append(notes.get(i)));
            return out.append(")");
        }
        if (k.endsWith(".offer") || k.endsWith(".offer_listed")) {
            Component stay = a.get(2).isEmpty() ? Component.translatable("borderlink.imm.stay_unlimited") : Component.translatable("borderlink.imm.stay_days", a.get(2));
            Component entries = entries(Integer.parseInt(a.get(3)));
            return a.size() > 4 ? Component.translatable(k, arg(a.get(0)), a.get(1), stay, entries, a.get(4)) : Component.translatable(k, arg(a.get(0)), a.get(1), stay, entries);
        }
        return Component.translatable(k, a.stream().map(Fmt::arg).toArray());
    }

    static Component provision(io.github.alexpitcher.borderlink.core.immigration.Provision p, java.util.function.Function<String, String> name) {
        String key = "borderlink.imm.prov." + p.type().name().toLowerCase(Locale.ROOT) + (p.stayDays() == 0 && p.type() == io.github.alexpitcher.borderlink.core.immigration.ProvisionType.VISA_FREE ? "_unlimited" : "");
        return switch (p.type()) {
            case FREE_MOVEMENT, ETA_REQUIRED -> Component.translatable(key, name.apply(p.granter()), name.apply(p.beneficiary()));
            case VISA_FREE -> Component.translatable(key, name.apply(p.granter()), name.apply(p.beneficiary()), p.stayDays());
            case TRANSIT -> Component.translatable(key, name.apply(p.granter()), name.apply(p.beneficiary()), p.transitHours());
            case RECOGNISE_PERMITS -> Component.translatable(key, name.apply(p.granter()), name.apply(p.beneficiary()),
                    p.kinds().stream().map(k -> kind(k).getString()).collect(java.util.stream.Collectors.joining(", ")));
        };
    }

    static Component status(Authorization.Status s) { return Component.translatable("borderlink.imm.auth_status." + s.name().toLowerCase(Locale.ROOT)); }

    static Component status(Agreement.Status s) { return Component.translatable("borderlink.imm.agreement_status." + s.name().toLowerCase(Locale.ROOT)); }

    static int colour(Authorization.Status s) {
        return switch (s) { case ACTIVE -> 0xFF4CD964; case NOT_YET_VALID -> 0xFF4FA3FF; case EXPIRED -> 0xFF8C96A3; case EXHAUSTED -> 0xFF8C96A3; case REVOKED -> 0xFFFF5A5A; };
    }

    static int colour(Agreement.Status s) {
        return switch (s) { case ACTIVE -> 0xFF4CD964; case PROPOSED -> 0xFFFFB020; case SCHEDULED -> 0xFF4FA3FF; case EXPIRED -> 0xFF8C96A3; case CANCELLED, REJECTED -> 0xFFFF5A5A; };
    }

    static List<Component> wrap(Font font, Component text, int width) {
        return font.getSplitter().splitLines(text, Math.max(20, width), net.minecraft.network.chat.Style.EMPTY).stream()
                .map(s -> (Component) Component.literal(s.getString())).toList();
    }
}
