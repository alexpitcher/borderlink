package io.github.alexpitcher.borderlink.client;

import io.github.alexpitcher.borderlink.core.model.Look;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows the national arrival welcome: the country's own languages first (so a French arrival reads French first), as one
 * action-bar line. Text only; the chime comes from the server. Custom countries use their own languages and name.
 */
public final class WelcomeClient {

    private WelcomeClient() {}

    /** The lines, one per language (at most 2), country language first. Pure apart from the translation lookup. */
    public static List<String> lines(Look look) {
        List<String> out = new ArrayList<>();
        for (String code : look.terminalLanguages()) {
            String line = TerminalText.INSTANCE.translate(code, "borderlink.welcome", List.of(look.name()));
            if (!out.contains(line)) out.add(line);
            if (out.size() == 2) break;
        }
        return out;
    }

    public static void show(Look look) {
        if (look == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui == null) return;
        mc.gui.setOverlayMessage(Component.literal(String.join("  ·  ", lines(look))), false);
    }
}
