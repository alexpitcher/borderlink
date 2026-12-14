package io.github.alexpitcher.borderlink.client;

import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Configuration only. All routine commands and monitoring stay on the three physical surfaces. */
public final class ConsoleSetupScreen extends Screen {
    private record Choice(String key, String name) {}
    private final CompoundTag source;
    private final char[] layout;
    private final List<Choice> options;
    private final Set<String> selected = new LinkedHashSet<>();
    private int page;
    private static final int PAGE = 4;

    ConsoleSetupScreen(CompoundTag t) {
        super(tr("setup"));
        source = t;
        layout = t.getString("layout").toCharArray();
        options = t.getList("options", Tag.TAG_COMPOUND).stream().map(x -> (CompoundTag)x)
                .map(x -> new Choice(x.getString("key"),x.getString("name"))).toList();
        if (!t.getString("scope").isEmpty()) selected.addAll(List.of(t.getString("scope").split(",")));
        for (int i=0; i<options.size(); i++) if (selected.contains(options.get(i).key())) { page = i/PAGE; break; }
    }
    private static Component tr(String id) { return Component.translatable("borderlink.console."+id); }
    private Button button(Component label, int x, int y, int w, Runnable action) {
        return addRenderableWidget(Button.builder(label,b -> action.run()).bounds(x,y,w,20).build());
    }
    private void choose(String key) {
        String kind = key.split(":",2)[0];
        if (!selected.remove(key)) {
            if (!(kind.equals("gate") || kind.equals("checkpoint")) || selected.stream().anyMatch(k -> !k.startsWith(kind+":"))) selected.clear();
            if (selected.size() < 32) selected.add(key);
        }
        rebuildWidgets();
    }
    protected void init() {
        int w = Math.min(360,width-16), x = (width-w)/2, y = height/2-111;
        int third = (w-6)/3;
        for (int i=0;i<3;i++) {
            int index = i;
            button(tr("page"+layout[i]),x+i*(third+3),y+32,third,() -> {
                layout[index] = (char)('0'+(layout[index]-'0'+1)%3);
                rebuildWidgets();
            });
        }
        for (int i=0;i<PAGE && page*PAGE+i<options.size();i++) {
            Choice choice = options.get(page*PAGE+i);
            String label = tr(choice.key().split(":",2)[0]).getString();
            if (!choice.name().isEmpty()) label += ": "+choice.name();
            String prefix = selected.contains(choice.key()) ? "[x] " : "[ ] ";
            button(Component.literal(prefix+font.plainSubstrByWidth(label,w-34)),x,y+74+i*22,w,() -> choose(choice.key()));
        }
        button(Component.literal("<"),x,y+163,24,() -> { page--; rebuildWidgets(); }).active = page>0;
        button(Component.literal(">"),x+w-24,y+163,24,() -> { page++; rebuildWidgets(); }).active = (page+1)*PAGE<options.size();
        button(Component.translatable("gui.cancel"),x,y+192,w/2-2,this::onClose);
        button(Component.translatable("gui.done"),x+w/2+2,y+192,w/2-2,() -> {
            BorderLinkNet.CHANNEL.sendToServer(new BorderLinkNet.ConsoleSetup(BlockPos.of(source.getLong("pos")),source.getUUID("desk"),
                    String.valueOf(layout),String.join(",",selected)));
            onClose();
        }).active = !selected.isEmpty() && String.join(",",selected).length() <= 4096;
    }
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        int w = Math.min(360,width-16), x = (width-w)/2, y = height/2-111;
        g.drawCenteredString(font,title,width/2,y,0xffffff);
        for (int i=0;i<3;i++) g.drawCenteredString(font,tr("position"+i),x+w*(2*i+1)/6,y+19,0xb6c9d4);
        g.drawString(font,Component.translatable("borderlink.console.scope", selected.size()),x,y+60,0xffffff);
        g.drawCenteredString(font,(page+1)+" / "+Math.max(1,(options.size()+PAGE-1)/PAGE),width/2,y+170,0xffffff);
        if (options.isEmpty()) g.drawCenteredString(font,tr("empty"),width/2,y+108,0xffbb55);
        if (source.getBoolean("limited")) g.drawCenteredString(font,tr("limited"),width/2,y+214,0xffbb55);
        super.render(g,mx,my,partial);
    }
    public boolean isPauseScreen() { return false; }
}
