package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.core.immigration.Access;
import io.github.alexpitcher.borderlink.core.immigration.AuthKind;
import io.github.alexpitcher.borderlink.core.immigration.Group;
import io.github.alexpitcher.borderlink.core.immigration.ImmigrationPolicy;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/** Turns one step of an {@code AccessResolver} explanation into a sentence. Arguments are positional per step key (see the resolver). */
final class StepText {

    private StepText() {}

    static Component of(String key, List<String> a, ImmigrationPolicy policy) {
        String k = "borderlink.imm.step." + key;
        return switch (key) {
            case "country_rule", "fallback", "authorization_missing" -> Component.translatable(k, access(a.get(0)));
            case "group_rule" -> Component.translatable(k, group(policy, a.get(0)), access(a.get(1)));
            case "group_conflict" -> Component.translatable(k, group(policy, a.get(0)), group(policy, a.get(1)));
            case "agreement" -> Component.translatable(k, a.get(0), access(a.get(1)));
            case "authorization" -> Component.translatable(k, kind(a.get(0)), Fmt.date(parse(a.get(1))));
            case "authorization_unusable" -> Component.translatable(k, kind(a.get(0)), Component.translatable("borderlink.imm.auth_status." + a.get(1)));
            case "transit" -> Component.translatable(k, a.get(0));
            case "restricted" -> Component.translatable(k, a.get(0));
            default -> Component.translatable(k);
        };
    }

    private static Component access(String key) {
        try { return Fmt.access(Access.valueOf(key.toUpperCase(Locale.ROOT))); } catch (IllegalArgumentException e) { return Component.literal(key); }
    }

    private static Component kind(String key) {
        try { return Fmt.kind(AuthKind.valueOf(key.toUpperCase(Locale.ROOT))); } catch (IllegalArgumentException e) { return Component.literal(key); }
    }

    private static Component group(ImmigrationPolicy p, String id) {
        Group g = p.group(id);
        return Component.literal(g == null ? id : g.name());
    }

    private static long parse(String s) {
        try { return Long.parseLong(s); } catch (NumberFormatException e) { return 0; }
    }
}
