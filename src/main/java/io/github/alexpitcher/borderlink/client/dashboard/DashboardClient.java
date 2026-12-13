package io.github.alexpitcher.borderlink.client.dashboard;

import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.net.DashboardMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Client side of the dashboard channel. Only ever loaded on a client (see {@code BorderLinkNet}). */
public final class DashboardClient {

    private static DashboardScreen current;

    private DashboardClient() {}

    public static void receive(DashboardMessage m) {
        Minecraft mc = Minecraft.getInstance();
        switch (m.kind()) {
            case OPEN:
                m.snapshot().ifPresent(s -> {
                    current = new DashboardScreen(s);
                    mc.setScreen(current);
                    m.focus().ifPresent(current::focusGate);
                });
                break;
            case UPDATE:
                if (current != null && m.snapshot().isPresent()) current.onUpdate(m.snapshot().get(), m.reply().orElse(null));
                break;
            default: // CLOSE: the server ended the session; tell the admin why
                if (current != null) current.onServerClosed(m.reply().orElse(null));
        }
    }

    /** The open dashboard, if any (the dev showcase drives it through the screen's ordinary input methods). */
    public static DashboardScreen current() { return current; }

    static void send(Request r) {
        BorderLinkNet.CHANNEL.sendToServer(new BorderLinkNet.RequestMessage(r));
    }

    static void finished(DashboardScreen s) {
        if (current == s) current = null;
    }

    static Component message(boolean ok, String key, java.util.List<String> args) {
        return Component.translatable(key, args.toArray());
    }
}
