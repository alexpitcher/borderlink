package io.github.alexpitcher.borderlink.client.pass;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.UUID;

/**
 * Original, procedural border stamps: drawn from the record they stand for, nothing is a copied texture. The ink is the issuing
 * authority's own colour; the frame (entry: squared double rule, departure: notched pill, a third variant: banner) and the slight
 * rotation come from a hash of the clearance's event id, so the same crossing always looks the same and two crossings differ. An
 * unknown time prints as "time not recorded" and a missing checkpoint name is simply left out; nothing is invented.
 */
final class StampArt {

    static final int W = 92, H = 50;

    private StampArt() {}

    static void draw(GuiGraphics g, Font font, CompoundTag stamp, int x, int y, boolean hover) {
        UUID id = stamp.hasUUID("id") ? stamp.getUUID("id") : new UUID(0, 0);
        int h = Long.hashCode(id.getMostSignificantBits() * 31 + id.getLeastSignificantBits());
        boolean entry = stamp.getString("clearance").equals("ENTRY");
        int ink = PassUi.mix(PassUi.argb(stamp.getInt("authority_colour")), 0xFF14202C, 0.35f);
        int faded = (0xC8 << 24) | (ink & 0xFFFFFF);
        float rot = (((h >>> 3) & 15) - 7.5f) * 0.55f;      // about ±4 degrees
        int variant = Math.floorMod(h, 3);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x + W / 2f, y + H / 2f, 0);
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(rot));
        pose.translate(-W / 2f, -H / 2f, 0);
        if (hover) g.fill(-2, -2, W + 2, H + 2, 0x22000000 | 0x4FA3FF);
        frame(g, variant, entry, faded);
        // the arrow: in for an entry, out for a departure
        int ax = W - 14, ay = 8;
        if (entry) { g.fill(ax, ay, ax + 8, ay + 2, faded); g.fill(ax + 5, ay - 2, ax + 7, ay + 4, faded); g.fill(ax + 7, ay - 1, ax + 9, ay + 3, faded); }
        else { g.fill(ax, ay, ax + 8, ay + 2, faded); g.fill(ax + 1, ay - 2, ax + 3, ay + 4, faded); g.fill(ax - 1, ay - 1, ax + 1, ay + 3, faded); }
        String code = stamp.getString("authority_code").isEmpty() ? "??" : stamp.getString("authority_code");
        pose.pushPose();
        pose.translate(6, 5, 0);
        pose.scale(1.4f, 1.4f, 1);
        g.drawString(font, code, 0, 0, faded, false);
        pose.popPose();
        Component kind = Component.translatable(entry ? "borderlink.stamp.entry" : "borderlink.stamp.departure");
        small(g, font, kind, 6, 21, faded, W - 12);
        String cp = stamp.getString("checkpoint");
        if (!cp.isEmpty()) small(g, font, Component.literal(cp), 6, 29, faded, W - 12);
        small(g, font, stamp.getLong("at") < 0 ? Component.translatable("borderlink.pass.time_unknown") : Component.literal(PassUi.utcDate(stamp.getLong("at"))), 6, 38, faded, W - 12);
        pose.popPose();
    }

    private static void small(GuiGraphics g, Font font, Component c, int x, int y, int colour, int maxW) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(0.75f, 0.75f, 1);
        g.drawString(font, PassUi.clip(font, c, (int) (maxW / 0.75f)), 0, 0, colour, false);
        pose.popPose();
    }

    private static void frame(GuiGraphics g, int variant, boolean entry, int c) {
        switch (variant) {
            case 0 -> {   // squared double rule
                rule(g, 0, 0, W, H, c);
                rule(g, 3, 3, W - 6, H - 6, c);
            }
            case 1 -> {   // notched pill
                g.fill(4, 0, W - 4, 1, c); g.fill(4, H - 1, W - 4, H, c);
                g.fill(0, 4, 1, H - 4, c); g.fill(W - 1, 4, W, H - 4, c);
                for (int i = 0; i < 4; i++) { g.fill(4 - i, i, 5 - i, i + 1, c); g.fill(W - 5 + i, i, W - 4 + i, i + 1, c); g.fill(4 - i, H - 1 - i, 5 - i, H - i, c); g.fill(W - 5 + i, H - 1 - i, W - 4 + i, H - i, c); }
                rule(g, 4, 4, W - 8, H - 8, (c & 0x00FFFFFF) | (0x70 << 24));
            }
            default -> {  // banner: heavy top bar and a thin frame
                g.fill(0, 0, W, 3, c);
                g.fill(0, 3, 1, H, c); g.fill(W - 1, 3, W, H, c); g.fill(0, H - 1, W, H, c);
            }
        }
    }

    private static void rule(GuiGraphics g, int x, int y, int w, int h, int c) {
        g.fill(x, y, x + w, y + 1, c); g.fill(x, y + h - 1, x + w, y + h, c);
        g.fill(x, y, x + 1, y + h, c); g.fill(x + w - 1, y, x + w, y + h, c);
    }
}
