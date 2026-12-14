package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.gate.GateDiagnosis;
import io.github.alexpitcher.borderlink.core.gate.GateDiagnosis.Finding;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;

/** The chat lines for a gate's {@link GateDiagnosis}: a marker by severity, the finding, and (when there is one) the thing to do about it. */
public final class GateDiagnosisText {

    private GateDiagnosisText() {}

    public static List<Component> lines(String where, List<Finding> findings) {
        List<Component> out = new ArrayList<>();
        out.add(Component.translatable("borderlink.diag.header", where).withStyle(ChatFormatting.BOLD));
        for (Finding f : findings) {
            MutableComponent line = Component.literal(marker(f.severity()) + " ").withStyle(color(f.severity()))
                    .append(Component.translatable("borderlink.diag." + f.key(), f.args().toArray()).withStyle(ChatFormatting.WHITE));
            out.add(line);
            if (f.fix()) out.add(Component.literal("   \u2192 ").withStyle(ChatFormatting.DARK_GRAY).append(Component.translatable("borderlink.diag.fix." + f.key()).withStyle(ChatFormatting.GRAY)));
        }
        return out;
    }

    private static String marker(GateDiagnosis.Severity s) {
        return switch (s) { case ERROR -> "\u2716"; case WARN -> "!"; case INFO -> "\u2022"; case OK -> "\u2714"; };
    }

    private static ChatFormatting color(GateDiagnosis.Severity s) {
        return switch (s) { case ERROR -> ChatFormatting.RED; case WARN -> ChatFormatting.GOLD; case INFO -> ChatFormatting.GRAY; case OK -> ChatFormatting.GREEN; };
    }
}
