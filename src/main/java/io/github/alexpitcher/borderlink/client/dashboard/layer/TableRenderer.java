package io.github.alexpitcher.borderlink.client.dashboard.layer;

import static io.github.alexpitcher.borderlink.core.dashboard.TableMap.SIZE;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityCountryAdmin;
import io.github.alexpitcher.borderlink.compat.TransitSources;
import io.github.alexpitcher.borderlink.core.dashboard.MapView;
import io.github.alexpitcher.borderlink.core.dashboard.TableMap;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import java.awt.image.BufferedImage;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** One quad per visible deck. Keep the map north-up while rotating the screen footprint with the model. */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class TableRenderer implements BlockEntityRenderer<BlockEntityCountryAdmin> {
    private static final Map<BlockEntityCountryAdmin, Screen> SCREENS = new IdentityHashMap<>();
    private static long tick;
    private static long lastRefresh = -1;
    private static long lastRead = -20;
    private static TransitMap transit = TransitMap.EMPTY;
    private static Level world;

    public TableRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public int getViewDistance() { return 24; }

    @SubscribeEvent
    public static void cleanup(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tick++;
        Minecraft mc = Minecraft.getInstance();
        if (world != mc.level) {
            world = mc.level;
            transit = TransitMap.EMPTY;
            lastRead = tick - 20;
        }
        SCREENS.entrySet().removeIf(entry -> {
            var table = entry.getKey();
            Screen screen = entry.getValue();
            if (table.getLevel() == world && !table.isRemoved() && tick - screen.seen < 100) return false;
            mc.getTextureManager().release(screen.id);
            return true;
        });
    }

    @Override
    public void render(BlockEntityCountryAdmin table, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Level level = table.getLevel();
        if (level == null || level != world) return;
        Screen screen = SCREENS.computeIfAbsent(table, Screen::new);
        screen.seen = tick;
        // Stagger periodic terrain scans across ticks when several tables share a room.
        if (screen.areas != table.areas() || (tick >= screen.next && lastRefresh != tick)) {
            lastRefresh = tick;
            String dim = level.dimension().location().toString();
            if (tick - lastRead >= 20) {
                transit = TransitSources.detect().source().map(source -> source.read(dim)).orElse(TransitMap.EMPTY);
                lastRead = tick;
            }
            screen.refresh((ClientLevel) level, table.areas(), dim);
            screen.next = tick + 40;
        }

        var facing = table.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        float x = 8 - facing.getStepX() * 0.75f, z = 8 - facing.getStepZ() * 0.75f;
        float dx = facing.getStepX() == 0 ? 6.5f : 5.75f, dz = 12.25f - dx;
        VertexConsumer buffer = buffers.getBuffer(RenderType.text(screen.id));
        Matrix4f matrix = pose.last().pose();
        vertex(buffer, matrix, x - dx, z - dz, 0, 0);
        vertex(buffer, matrix, x - dx, z + dz, 0, 1);
        vertex(buffer, matrix, x + dx, z + dz, 1, 1);
        vertex(buffer, matrix, x + dx, z - dz, 1, 0);
    }

    private static void vertex(VertexConsumer buffer, Matrix4f matrix, float x, float z, float u, float v) {
        buffer.vertex(matrix, x / 16, 11.72f / 16, z / 16).color(255, 255, 255, 255)
                .uv(u, v).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    private static final class Screen {
        final DynamicTexture texture = new DynamicTexture(new NativeImage(SIZE, SIZE, true));
        final ResourceLocation id = Minecraft.getInstance().getTextureManager().register("borderlink_table", texture);
        final BufferedImage pixels = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        final MapView view;
        long seen, next;
        int[] areas;

        Screen(BlockEntityCountryAdmin table) {
            BlockPos pos = table.getBlockPos();
            view = TableMap.view(pos.getX(), pos.getZ());
        }

        void refresh(ClientLevel level, int[] regions, String dimension) {
            areas = regions;
            var cursor = new BlockPos.MutableBlockPos();
            for (int row = 0; row < SIZE; row++) {
                int z = view.blockZ(row + 0.5);
                for (int col = 0; col < SIZE; col++) {
                    int x = view.blockX(col + 0.5);
                    var chunk = level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
                    int rgb = 0x101c28;
                    if (chunk != null) {
                        int y = TerrainLayer.surfaceY(chunk, cursor, x & 15, z & 15);
                        cursor.set(x, y, z);
                        var colour = chunk.getBlockState(cursor).getMapColor(level, cursor);
                        if (colour != MapColor.NONE) rgb = colour.col;
                    }
                    pixels.setRGB(col, row, rgb);
                }
            }
            TableOverlay.paint(pixels, view, regions, transit, dimension);
            NativeImage image = texture.getPixels();
            if (image == null) return;
            boolean changed = false;
            for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
                int rgb = pixels.getRGB(x, y);
                int abgr = 0xff000000 | (rgb & 255) << 16 | (rgb & 0xff00) | (rgb >> 16 & 255);
                if (image.getPixelRGBA(x, y) == abgr) continue;
                image.setPixelRGBA(x, y, abgr);
                changed = true;
            }
            if (changed) texture.upload();
        }
    }
}
