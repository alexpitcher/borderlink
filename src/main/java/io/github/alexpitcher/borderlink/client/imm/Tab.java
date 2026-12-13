package io.github.alexpitcher.borderlink.client.imm;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** One tab of the immigration screen. Tabs hold no state that is not in the screen's draft or the server's last view, so a resize rebuilds them freely. */
abstract class Tab {

    final ImmigrationScreen s;
    int x, y, w, h;

    Tab(ImmigrationScreen s) { this.s = s; }

    /** Lay out inside the rectangle, creating widgets through {@link ImmigrationScreen#add}. Called on every resize and whenever the data changes. */
    void init(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; }

    abstract void render(GuiGraphics g, int mx, int my);

    boolean click(double mx, double my, int button) { return false; }

    boolean wheel(double mx, double my, double delta) { return false; }

    /** The draft or the view changed. */
    void refresh() { s.rebuild(); }

    void onPreview(CompoundTag t) {}

    // ------------------------------------------------------------------ widget helpers

    Button button(Component label, int bx, int by, int bw, Runnable action) {
        return s.add(Button.builder(label, b -> action.run()).bounds(bx, by, bw, 16).build());
    }

    /** A button that shows its current value and calls {@code next} when pressed; it relabels itself. */
    Button cycle(Supplier<Component> label, int bx, int by, int bw, Runnable next) {
        Button[] self = new Button[1];
        self[0] = s.add(Button.builder(label.get(), b -> { next.run(); b.setMessage(label.get()); }).bounds(bx, by, bw, 16).build());
        return self[0];
    }

    EditBox number(int bx, int by, int bw, int value, int max, Consumer<Integer> onChange) {
        EditBox e = new EditBox(s.font(), bx, by, bw, 16, Component.empty());
        e.setMaxLength(Integer.toString(max).length());
        e.setFilter(t -> t.isEmpty() || t.chars().allMatch(Character::isDigit));
        e.setValue(Integer.toString(value));
        e.setResponder(t -> {
            if (t.isEmpty()) return;
            try { onChange.accept(Math.min(max, Integer.parseInt(t))); } catch (NumberFormatException ignored) { /* the filter only lets digits through; a value too long to parse is not applied */ }
        });
        return s.add(e);
    }

    EditBox text(int bx, int by, int bw, int maxLength, String value, Component hint, Consumer<String> onChange) {
        EditBox e = new EditBox(s.font(), bx, by, bw, 16, hint);
        e.setMaxLength(maxLength);
        e.setValue(value);
        e.setHint(hint.copy().withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        e.setResponder(onChange);
        return s.add(e);
    }

    <T extends AbstractWidget> T add(T w) { return s.add(w); }
}
