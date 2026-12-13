package io.github.alexpitcher.borderlink.client.imm;

import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.net.ImmMessage;
import io.github.alexpitcher.borderlink.net.ImmRequestMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/** Client side of the immigration channel. Only ever loaded on a client (see {@code BorderLinkNet}). */
public final class ImmClient {

    private static ImmigrationScreen admin;
    private static TravelScreen kiosk;

    private ImmClient() {}

    public static void receive(ImmMessage m) {
        Minecraft mc = Minecraft.getInstance();
        switch (m.kind()) {
            case OPEN_ADMIN -> { admin = new ImmigrationScreen(mc.screen, ImmView.parse(m.body())); mc.setScreen(admin); }
            case OPEN_KIOSK -> { kiosk = new TravelScreen(m.body()); mc.setScreen(kiosk); }
            case VIEW -> { if (admin != null && mc.screen == admin) admin.onView(ImmView.parse(m.body())); else if (kiosk != null && mc.screen == kiosk) kiosk.onView(m.body()); }
            case PREVIEW -> { if (admin != null) admin.onPreview(m.body()); }
            case ACK -> {
                Component text = Component.translatable(m.body().getString("key"), argsOf(m.body()));
                boolean ok = m.body().getBoolean("ok");
                if (mc.screen == admin && admin != null) admin.say(text, ok);
                else if (mc.screen == kiosk && kiosk != null) kiosk.say(text, ok);
            }
            case CLOSE -> {
                Component why = Component.translatable(m.body().getString("key"));
                admin = null;
                kiosk = null;
                mc.setScreen(null);
                if (mc.player != null) mc.player.displayClientMessage(why, true);
            }
        }
    }

    /** For the dev showcase: the open admin screen, if any. */
    public static ImmigrationScreen admin() { return admin; }

    /** For the dev showcase: the open kiosk screen, if any. */
    public static TravelScreen kiosk() { return kiosk; }

    /** For the dev showcase: ask the server for a fresh view of a country (what the screen does after any change it made itself). */
    public static void refresh(String countryId) {
        net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
        t.putString("country", countryId);
        send("view", t);
    }

    static void send(String op, CompoundTag args) { BorderLinkNet.CHANNEL.sendToServer(new ImmRequestMessage(op, args)); }

    static void finished(Object screen) {
        if (admin == screen) admin = null;
        if (kiosk == screen) kiosk = null;
    }

    static Object[] argsOf(CompoundTag t) {
        var l = t.getList("args", net.minecraft.nbt.Tag.TAG_STRING);
        Object[] out = new Object[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = l.getString(i);
        return out;
    }
}
