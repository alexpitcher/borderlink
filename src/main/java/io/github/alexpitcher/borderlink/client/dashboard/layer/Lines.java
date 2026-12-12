package io.github.alexpitcher.borderlink.client.dashboard.layer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/** Anti-alias-free thick lines for the map, batched so a whole network costs one draw call per colour change. */
final class Lines {

    private final Matrix4f pose;
    private final BufferBuilder buf;
    private boolean open;

    Lines(GuiGraphics g) {
        g.flush();          // everything queued so far (terrain, grid) must reach the screen before lines are drawn over it
        this.pose = g.pose().last().pose();
        this.buf = Tesselator.getInstance().getBuilder();
    }

    void begin() {
        if (open) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();   // the quads are drawn in either winding so a line is never culled for the direction it runs
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        open = true;
    }

    /** A segment of the given pixel width in ARGB. Zero-length segments are skipped. */
    void segment(double x1, double y1, double x2, double y2, float width, int argb) {
        double dx = x2 - x1, dy = y2 - y1;
        double len = Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-3) return;
        begin();
        float nx = (float) (-dy / len * width / 2), ny = (float) (dx / len * width / 2);
        int a = argb >>> 24, r = argb >> 16 & 255, gr = argb >> 8 & 255, b = argb & 255;
        buf.vertex(pose, (float) x1 + nx, (float) y1 + ny, 0).color(r, gr, b, a).endVertex();
        buf.vertex(pose, (float) x1 - nx, (float) y1 - ny, 0).color(r, gr, b, a).endVertex();
        buf.vertex(pose, (float) x2 - nx, (float) y2 - ny, 0).color(r, gr, b, a).endVertex();
        buf.vertex(pose, (float) x2 + nx, (float) y2 + ny, 0).color(r, gr, b, a).endVertex();
    }

    /** Flush what has been added. */
    void end() {
        if (!open) return;
        open = false;
        BufferUploader.drawWithShader(buf.end());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }
}
