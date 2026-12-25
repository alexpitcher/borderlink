package io.github.alexpitcher.borderlink.client.board;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityStationBoard;
import io.github.alexpitcher.borderlink.core.board.BoardContent;
import io.github.alexpitcher.borderlink.core.board.BoardPainter;
import io.github.alexpitcher.borderlink.core.board.BoardStyle;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;

/**
 * The picture of every board in view: one texture each, with mipmaps so that it shrinks cleanly at a distance. Painting and shrinking happen on a worker
 * thread; the game thread only uploads, and only when the picture really changed. A board out of view for a while gives its texture back.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class BoardTextures {

    private static final int LEVELS = 5;
    private static final long FORGET_MS = 10_000;
    private static final Map<BlockEntityStationBoard, Entry> ENTRIES = new IdentityHashMap<>();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "BorderLink board painter");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final Map<String, Font> FONTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static BoardPainter painter;
    private static int counter;
    /** How many pictures were painted and uploaded, for the development log. */
    public static int painted, uploaded;

    private static final class Entry {
        final ResourceLocation id = new ResourceLocation(Init.MOD_ID, "station_board/" + counter++);
        final Picture texture = new Picture();
        CompletableFuture<Result> job;
        int[] shown;
        BoardContent content;
        long paintedAt, seen;
    }

    /** {@code levels} null when nothing changed. */
    private record Result(int[] pixels, NativeImage[] levels) {}

    private BoardTextures() {}

    /** The board's texture, or null until its first picture is ready. Render thread. */
    public static ResourceLocation of(BlockEntityStationBoard be, double distance) {
        long now = System.currentTimeMillis();
        Entry e = ENTRIES.computeIfAbsent(be, k -> new Entry());
        e.seen = now;
        if (e.job != null && e.job.isDone()) {
            Result r = e.job.exceptionally(x -> { Init.LOGGER.warn("A station board could not be painted", x); return null; }).join();
            e.job = null;
            if (r != null && r.levels != null) {
                boolean first = e.shown == null;
                e.texture.upload(r.levels);
                e.shown = r.pixels;
                uploaded++;
                if (first) Minecraft.getInstance().getTextureManager().register(e.id, e.texture);
            }
        }
        // clocks and countdowns move by themselves: once a second where seconds are shown and readable, else every other second
        long every = distance > 48 ? 5_000 : be.style().seconds ? 1_000 : 2_000;
        if (e.job == null && (e.content != be.content() || now / every != e.paintedAt / every)) {
            e.content = be.content();
            e.paintedAt = now;
            painted++;
            BoardStyle style = be.style();
            BoardContent content = be.content();
            long at = be.now();
            int[] before = e.shown;
            e.job = CompletableFuture.supplyAsync(() -> paint(style, content, at, before), WORKER);
        }
        return e.shown == null ? null : e.id;
    }

    private static Result paint(BoardStyle style, BoardContent content, long now, int[] before) {
        if (painter == null) painter = new BoardPainter(s -> FONTS.computeIfAbsent(s.fontFile(), BoardTextures::font), ZoneId.systemDefault());
        BufferedImage im = painter.paint(style, content, now);
        int w = im.getWidth(), h = im.getHeight();
        int[] px = im.getRGB(0, 0, w, h, null, 0, w);
        if (Arrays.equals(px, before)) return new Result(px, null);
        NativeImage[] out = new NativeImage[LEVELS + 1];
        int[] level = px;
        for (int l = 0; l <= LEVELS; l++) {
            if (l > 0) { level = half(level, w, h); w = Math.max(1, w / 2); h = Math.max(1, h / 2); }
            NativeImage n = new NativeImage(w, h, false);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int c = level[y * w + x];
                n.setPixelRGBA(x, y, 0xFF000000 | (c & 0xFF) << 16 | c & 0xFF00 | c >> 16 & 0xFF);
            }
            out[l] = n;
        }
        return new Result(px, out);
    }

    /** Each pixel is the mean of the four it replaces, in linear light so that thin bright text on a dark board does not fade away. */
    static int[] half(int[] px, int w, int h) {
        int nw = Math.max(1, w / 2), nh = Math.max(1, h / 2);
        int[] out = new int[nw * nh];
        for (int y = 0; y < nh; y++) for (int x = 0; x < nw; x++) {
            int c = 0;
            int x1 = Math.min(w - 1, 2 * x + 1), y0 = 2 * y * w, y1 = Math.min(h - 1, 2 * y + 1) * w;
            for (int s = 0; s <= 16; s += 8) {
                float sum = 0;
                for (int i : new int[] {y0 + 2 * x, y0 + x1, y1 + 2 * x, y1 + x1}) { int v = px[i] >> s & 255; sum += v * v; }
                c |= Math.min(255, Math.round((float) Math.sqrt(sum / 4))) << s;
            }
            out[y * nw + x] = c;
        }
        return out;
    }

    private static Font font(String file) {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(new ResourceLocation(Init.MOD_ID, "font/" + file))) {
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception e) {
            Init.LOGGER.warn("The station boards' typeface {} could not be read; using the system's", file, e);
            return new Font(Font.SANS_SERIF, Font.BOLD, 1);
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent ev) {
        if (ev.phase != TickEvent.Phase.END || ENTRIES.isEmpty()) return;
        long now = System.currentTimeMillis();
        boolean none = Minecraft.getInstance().level == null;
        ENTRIES.values().removeIf(e -> {
            if (!none && now - e.seen < FORGET_MS) return false;
            if (e.job != null) e.job.thenAccept(r -> { if (r != null && r.levels != null) for (NativeImage n : r.levels) n.close(); });
            if (e.shown != null) Minecraft.getInstance().getTextureManager().release(e.id);      // also deletes the texture
            return true;
        });
    }

    private static final class Picture extends AbstractTexture {
        private boolean ready;

        @Override
        public void load(ResourceManager manager) {}

        void upload(NativeImage[] levels) {
            RenderSystem.assertOnRenderThread();
            if (!ready) {
                TextureUtil.prepareImage(getId(), LEVELS, levels[0].getWidth(), levels[0].getHeight());
                bind();
                if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic)                      // boards are mostly seen from the side
                    GL11.glTexParameterf(GL11.GL_TEXTURE_2D, EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT, 4);
                ready = true;
            }
            bind();
            for (int l = 0; l < levels.length; l++) {
                levels[l].upload(l, 0, 0, 0, 0, levels[l].getWidth(), levels[l].getHeight(), true, true, true, true);
            }
        }
    }
}
