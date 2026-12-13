package io.github.alexpitcher.borderlink.client.bms;

import io.github.alexpitcher.borderlink.client.dashboard.Palette;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Per-administrator notification choices: which events appear in chat while this administrator is online. */
final class SettingsPane extends Pane {

    private Set<BmsState.NotifyKind> kinds = EnumSet.noneOf(BmsState.NotifyKind.class);
    private final Map<BmsState.NotifyKind, Button> buttons = new EnumMap<>(BmsState.NotifyKind.class);

    SettingsPane(BmsScreen s) { super(s); }

    @Override
    void init(int x, int y, int w, int h) {
        super.init(x, y, w, h);
        buttons.clear();
        int by = y + 36;
        for (BmsState.NotifyKind k : BmsState.NotifyKind.values()) {
            Button b = s.add(Button.builder(label(k), btn -> toggle(k)).bounds(x, by, Math.min(260, w), 18).build());
            buttons.put(k, b);
            by += 22;
        }
    }

    private Component label(BmsState.NotifyKind k) {
        return Component.translatable("borderlink.bms.notify.option." + k.name().toLowerCase(java.util.Locale.ROOT), Component.translatable(kinds.contains(k) ? "borderlink.bms.on" : "borderlink.bms.off"));
    }

    private void toggle(BmsState.NotifyKind k) {
        Set<BmsState.NotifyKind> next = kinds.isEmpty() ? EnumSet.noneOf(BmsState.NotifyKind.class) : EnumSet.copyOf(kinds);
        if (!next.add(k)) next.remove(k);
        s.request(new BmsRequest.SetNotifications(next));
    }

    @Override
    void onOpen() { s.request(new BmsRequest.GetNotifications()); }

    @Override
    boolean onResponse(BmsResponse r) {
        if (!(r instanceof BmsResponse.Notifications n)) return false;
        kinds = n.kinds().isEmpty() ? EnumSet.noneOf(BmsState.NotifyKind.class) : EnumSet.copyOf(n.kinds());
        buttons.forEach((k, b) -> b.setMessage(label(k)));
        return true;
    }

    @Override
    void render(GuiGraphics g, int mx, int my) {
        var font = s.font();
        g.drawString(font, Component.translatable("borderlink.bms.notify.heading"), x, y + 4, Palette.TEXT, false);
        g.drawWordWrap(font, Component.translatable("borderlink.bms.notify.help"), x, y + 16, Math.min(w, 420), Palette.TEXT_DIM);
        int ey = y + 36 + 22 * BmsState.NotifyKind.values().length + 10;
        g.drawString(font, Component.translatable("borderlink.bms.export.heading"), x, ey, Palette.TEXT, false);
        g.drawWordWrap(font, Component.translatable("borderlink.bms.export.help"), x, ey + 12, Math.min(w, 420), Palette.TEXT_DIM);
    }
}
