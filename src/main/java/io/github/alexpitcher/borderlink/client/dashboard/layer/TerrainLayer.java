package io.github.alexpitcher.borderlink.client.dashboard.layer;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.alexpitcher.borderlink.core.dashboard.MapView;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * The ground as the client has it, one 16x16 texture per loaded chunk, coloured like a vanilla map (block map colours,
 * shaded by height, water darkened by depth). It needs no other mod, so the territory editor has real ground under it with
 * or without Minecraft Transit Railway, and it shows exactly the chunks the client has loaded: it never asks the server for
 * more.
 *
 * <p>Approach after MTR's dashboard map (one dynamic texture per chunk, rebuilt every couple of seconds near the player);
 * the colouring and the code are this mod's own.
 */
final class TerrainLayer implements MapLayer {

    private static final int MAX_CHUNKS_IN_VIEW = 3000;
    private static final int BUILDS_PER_FRAME = 6;
    private static final int REFRESH_TICKS = 120;

    private record Tile(DynamicTexture texture, ResourceLocation id, long builtAt) {}

    private final Long2ObjectOpenHashMap<Tile> tiles = new Long2ObjectOpenHashMap<>();
    private String dimension = "";
    private long frame;
    private boolean zoomedOut;
    private int drawn;

    @Override public String id() { return "terrain"; }
    @Override public String nameKey() { return "borderlink.dash.layer.terrain"; }
    @Override public int swatch() { return 0xFF6AA84F; }
    @Override public boolean defaultOn() { return true; }

    @Override
    public String note() { return zoomedOut ? "zoom" : drawn == 0 ? "" : Integer.toString(drawn); }

    @Override
    public void tick(MapView view, String dim) {
        frame++;
        if (!dim.equals(dimension)) { close(); dimension = dim; }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        zoomedOut = false;
        if (level == null || !level.dimension().location().toString().equals(dim)) return;
        int minCx = Math.floorDiv((int) Math.floor(view.toWorldX(view.viewX())), 16), maxCx = Math.floorDiv((int) Math.floor(view.toWorldX(view.viewX() + view.viewWidth())), 16);
        int minCz = Math.floorDiv((int) Math.floor(view.toWorldZ(view.viewY())), 16), maxCz = Math.floorDiv((int) Math.floor(view.toWorldZ(view.viewY() + view.viewHeight())), 16);
        long count = (long) (maxCx - minCx + 1) * (maxCz - minCz + 1);
        if (count > MAX_CHUNKS_IN_VIEW) { zoomedOut = true; return; }
        int builds = 0;
        int centreCx = Math.floorDiv((int) Math.floor(view.centreX()), 16), centreCz = Math.floorDiv((int) Math.floor(view.centreZ()), 16);
        for (int cz = minCz; cz <= maxCz && builds < BUILDS_PER_FRAME; cz++) {
            for (int cx = minCx; cx <= maxCx && builds < BUILDS_PER_FRAME; cx++) {
                long key = ChunkPos.asLong(cx, cz);
                Tile t = tiles.get(key);
                if (t != null && frame - t.builtAt < REFRESH_TICKS) continue;
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                // chunks near the middle of the view refresh first; far ones only when they have never been drawn
                if (t != null && Math.abs(cx - centreCx) + Math.abs(cz - centreCz) > 12) continue;
                build(level, chunk, key, t);
                builds++;
            }
        }
    }

    private void build(ClientLevel level, LevelChunk chunk, long key, Tile old) {
        Tile tile = old;
        if (tile == null) {
            DynamicTexture tex = new DynamicTexture(new NativeImage(NativeImage.Format.RGBA, 16, 16, false));
            ResourceLocation id = Minecraft.getInstance().getTextureManager().register("borderlink_terrain", tex);
            tile = new Tile(tex, id, frame);
        } else {
            tile = new Tile(old.texture, old.id, frame);
        }
        NativeImage img = tile.texture.getPixels();
        if (img == null) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int[][] heights = new int[16][16];
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) heights[x][z] = surfaceY(chunk, pos, x, z);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int y = heights[x][z];
                pos.set(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z);
                BlockState state = chunk.getBlockState(pos);
                MapColor mc = state.getMapColor(level, pos);
                int rgb = mc == MapColor.NONE ? 0x101820 : mc.col;
                double shade = 1.0;
                if (state.getFluidState().isEmpty()) {
                    int nw = x > 0 && z > 0 ? heights[x - 1][z - 1] : y;
                    shade = 1.0 + Math.max(-0.2, Math.min(0.2, (y - nw) * 0.06));
                } else {
                    int depth = 0;
                    pos.setY(y - 1);
                    while (depth < 24 && pos.getY() > level.getMinBuildHeight() && !chunk.getBlockState(pos).getFluidState().isEmpty()) { depth++; pos.setY(pos.getY() - 1); }
                    shade = Math.max(0.55, 1.0 - depth * 0.035);
                }
                img.setPixelRGBA(x, z, abgr(rgb, shade));
            }
        }
        tile.texture.upload();
        tiles.put(key, tile);
    }

    private static int surfaceY(LevelChunk chunk, BlockPos.MutableBlockPos pos, int x, int z) {
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);       // already the top block's Y, not one above it
        int minY = chunk.getMinBuildHeight();
        for (int i = 0; i < 24 && y > minY; i++) {                         // see through glass, leaves-free air, plants
            pos.set(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z);
            BlockState s = chunk.getBlockState(pos);
            if (!s.isAir() && s.getMapColor(chunk.getLevel(), pos) != MapColor.NONE) break;
            y--;
        }
        return Math.max(minY, y);
    }

    private static int abgr(int rgb, double shade) {
        int r = (int) Math.min(255, (rgb >> 16 & 255) * shade), g = (int) Math.min(255, (rgb >> 8 & 255) * shade), b = (int) Math.min(255, (rgb & 255) * shade);
        return 0xFF000000 | b << 16 | g << 8 | r;
    }

    @Override
    public void render(GuiGraphics g, MapView view, String dim) {
        drawn = 0;
        if (zoomedOut || tiles.isEmpty()) return;
        int vx0 = view.viewX(), vy0 = view.viewY(), vx1 = vx0 + view.viewWidth(), vy1 = vy0 + view.viewHeight();
        for (var e : tiles.long2ObjectEntrySet()) {
            long key = e.getLongKey();
            int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
            int x0 = (int) Math.round(view.toScreenX(cx * 16.0)), x1 = (int) Math.round(view.toScreenX(cx * 16.0 + 16));
            int y0 = (int) Math.round(view.toScreenY(cz * 16.0)), y1 = (int) Math.round(view.toScreenY(cz * 16.0 + 16));
            if (x1 < vx0 || x0 > vx1 || y1 < vy0 || y0 > vy1 || x1 <= x0 || y1 <= y0) continue;
            g.blit(e.getValue().id, x0, y0, x1 - x0, y1 - y0, 0, 0, 16, 16, 16, 16);
            drawn++;
        }
    }

    @Override
    public void close() {
        var tm = Minecraft.getInstance().getTextureManager();
        for (Tile t : tiles.values()) tm.release(t.id);
        tiles.clear();
    }
}
