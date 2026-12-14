package io.github.alexpitcher.borderlink.client.security;

import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import net.minecraft.client.Minecraft;

/** Client end of the security device screen. Only the screen opened for the device the server named is updated; "close" ends it. */
public final class SecurityClient {

    private static SecurityScreen screen;

    private SecurityClient() {}

    public static void receive(BorderLinkNet.SecurityMessage m) {
        Minecraft mc = Minecraft.getInstance();
        switch (m.kind()) {
            case "open" -> { screen = new SecurityScreen(m.body()); mc.setScreen(screen); }
            case "view" -> { if (screen != null && mc.screen == screen) screen.update(m.body()); }
            case "close" -> { if (screen != null && mc.screen == screen) mc.setScreen(null); screen = null; }
            default -> { }
        }
    }

    static void closed(SecurityScreen s) { if (screen == s) screen = null; }
}
