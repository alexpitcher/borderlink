package io.github.alexpitcher.borderlink.client.pass;

import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.net.PassMessage;
import io.github.alexpitcher.borderlink.net.PassRequestMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/** Client side of the passenger channel (booklet and kiosk). Only ever loaded on a client (see {@code BorderLinkNet}). */
public final class PassClient {

    private static PassportScreen book;
    private static KioskScreen kiosk;

    private PassClient() {}

    public static void receive(PassMessage m) {
        Minecraft mc = Minecraft.getInstance();
        switch (m.kind()) {
            case OPEN_BOOK -> { book = new PassportScreen(m.body()); kiosk = null; mc.setScreen(book); }
            case OPEN_KIOSK -> { kiosk = new KioskScreen(m.body()); book = null; mc.setScreen(kiosk); }
            case VIEW -> {
                if (book != null && mc.screen == book) book.onView(m.body());
                else if (kiosk != null && mc.screen == kiosk) kiosk.onView(m.body());
            }
            case ACK -> {
                if (book != null && mc.screen == book) book.onAck(m.body());
                else if (kiosk != null && mc.screen == kiosk) kiosk.onAck(m.body());
            }
            case CLOSE -> {
                book = null;
                kiosk = null;
                mc.setScreen(null);
                if (mc.player != null) mc.player.displayClientMessage(Component.translatable(m.body().getString("key")), true);
            }
        }
    }

    /** For the dev showcase: the open screens, if any. */
    public static PassportScreen book() { return book; }

    public static KioskScreen kiosk() { return kiosk; }

    static void send(String op, CompoundTag args) { BorderLinkNet.CHANNEL.sendToServer(new PassRequestMessage(op, args)); }

    static void finished(Object screen) {
        if (book == screen) book = null;
        if (kiosk == screen) kiosk = null;
    }

    static Object[] argsOf(CompoundTag t) {
        var l = t.getList("args", net.minecraft.nbt.Tag.TAG_STRING);
        Object[] out = new Object[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = l.getString(i);
        return out;
    }
}
