package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.alexpitcher.borderlink.core.model.Flag;
import org.joml.Matrix4f;

import java.util.List;

/** Flat-colour drawing on an equipment display plane (units are font pixels). Shared by the reader and the kiosk. */
final class DisplayPlane {

    private DisplayPlane() {}

    static void rect(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float z, int argb, int light) {
        int a = argb >>> 24, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        vc.vertex(m, x0, y0, z).color(r, g, b, a).uv(0, 0).uv2(light).endVertex();
        vc.vertex(m, x0, y1, z).color(r, g, b, a).uv(0, 1).uv2(light).endVertex();
        vc.vertex(m, x1, y1, z).color(r, g, b, a).uv(1, 1).uv2(light).endVertex();
        vc.vertex(m, x1, y0, z).color(r, g, b, a).uv(1, 0).uv2(light).endVertex();
    }

    /** A national flag in the given box, with a dark hairline border so pale flags stay visible on a bright screen. */
    static void flag(VertexConsumer vc, Matrix4f m, Flag flag, float x, float y, float w, float h, float z, int light) {
        List<Integer> c = flag.colours();
        rect(vc, m, x - 0.5F, y - 0.5F, x + w + 0.5F, y + h + 0.5F, z, 0xFF05080A, light);
        float zz = z + 0.01F;
        switch (flag.pattern()) {
            case HORIZONTAL -> {
                for (int i = 0; i < c.size(); i++) rect(vc, m, x, y + h * i / c.size(), x + w, y + h * (i + 1) / c.size(), zz, 0xFF000000 | c.get(i), light);
            }
            case VERTICAL -> {
                for (int i = 0; i < c.size(); i++) rect(vc, m, x + w * i / c.size(), y, x + w * (i + 1) / c.size(), y + h, zz, 0xFF000000 | c.get(i), light);
            }
            default -> {
                rect(vc, m, x, y, x + w, y + h, zz, 0xFF000000 | c.get(0), light);
                float cx = x + w * 3 / 8, cy = y + h / 2, t = Math.max(1.2F, h / 4);
                cross(vc, m, x, y, w, h, cx, cy, t, zz + 0.01F, 0xFF000000 | c.get(1), light);
                if (c.size() > 2) cross(vc, m, x, y, w, h, cx, cy, Math.max(0.6F, t / 2), zz + 0.02F, 0xFF000000 | c.get(2), light);
            }
        }
    }

    private static void cross(VertexConsumer vc, Matrix4f m, float x, float y, float w, float h, float cx, float cy, float t, float z, int argb, int light) {
        rect(vc, m, x, cy - t / 2, x + w, cy + t / 2, z, argb, light);
        rect(vc, m, cx - t / 2, y, cx + t / 2, y + h, z, argb, light);
    }
}
