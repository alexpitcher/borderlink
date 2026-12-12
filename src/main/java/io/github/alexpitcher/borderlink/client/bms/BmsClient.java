package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.net.BmsMessage;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import net.minecraft.client.Minecraft;

/** Client side of the Border Management System channel. Only ever loaded on a client (see {@code BorderLinkNet}). */
public final class BmsClient {

    private static BmsScreen current;

    private BmsClient() {}

    public static void receive(BmsMessage m) {
        switch (m.kind()) {
            case OPEN -> {
                current = new BmsScreen();
                Minecraft.getInstance().setScreen(current);
            }
            case RESPONSE -> { if (current != null && m.response().isPresent()) current.onResponse(m.response().get()); }
            case CLOSE -> { if (current != null) current.onServerClosed(m.response().orElse(null)); }
        }
    }

    /** The open screen, if any (the dev showcase drives it through its ordinary input methods). */
    public static BmsScreen current() { return current; }

    static void send(BmsRequest r) { BorderLinkNet.CHANNEL.sendToServer(new BorderLinkNet.BmsRequestMessage(r)); }

    static void finished(BmsScreen s) { if (current == s) current = null; }

    static boolean isAck(BmsResponse r) { return r instanceof BmsResponse.Ack; }
}
