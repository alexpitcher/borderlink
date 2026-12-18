package io.github.alexpitcher.borderlink.client.timetable;

import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.net.TimetableMessage;
import io.github.alexpitcher.borderlink.net.TimetableRequestMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/** Client side of the Railway Services channel. Only ever loaded on a client (see {@code BorderLinkNet}). */
public final class TimetableClient {

    private static TimetableScreen screen;

    private TimetableClient() {}

    public static void receive(TimetableMessage m) {
        Minecraft mc = Minecraft.getInstance();
        switch (m.kind()) {
            case OPEN -> { screen = new TimetableScreen(mc.screen, TimetableView.parse(m.body())); mc.setScreen(screen); }
            case VIEW -> { if (screen != null && mc.screen == screen) screen.onView(TimetableView.parse(m.body())); }
            case ACK -> { if (screen != null && mc.screen == screen) screen.say(Component.translatable(m.body().getString("key"), argsOf(m.body())), m.body().getBoolean("ok")); }
            case CLOSE -> {
                Component why = Component.translatable(m.body().getString("key"));
                screen = null;
                mc.setScreen(null);
                if (mc.player != null) mc.player.displayClientMessage(why, true);
            }
        }
    }

    /** Asks the server to open the screen from the dashboard the player has open. */
    public static void open() { BorderLinkNet.CHANNEL.sendToServer(new TimetableRequestMessage("open", new CompoundTag())); }

    static void send(String op, CompoundTag args) { BorderLinkNet.CHANNEL.sendToServer(new TimetableRequestMessage(op, args)); }

    static void finished(Object s) { if (screen == s) screen = null; }

    private static Object[] argsOf(CompoundTag t) {
        var l = t.getList("args", Tag.TAG_STRING);
        Object[] out = new Object[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = l.getString(i);
        return out;
    }
}
