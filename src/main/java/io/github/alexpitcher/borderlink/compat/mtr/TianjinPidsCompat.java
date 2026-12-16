package io.github.alexpitcher.borderlink.compat.mtr;

import io.github.alexpitcher.borderlink.Init;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Keeps a click on a Tianjin Metro PIDS from crashing the game when the block's data block entity is missing (#211).
 *
 * <p>Tianjin Metro 1.1.2's {@code BlockPIDSTianjin.onUse2} reads the entity at the multiblock's data position and dereferences it without a
 * null check, so a screen whose data block is absent (a half-placed or half-removed multiblock, or one whose entity has not reached the client)
 * throws a NullPointerException from the click and takes the client down. MTR's own PIDS block checks for null; Tianjin's copy does not.
 *
 * <p>This runs before the block's own handler, on both sides, and cancels only that click, only for those blocks, only when the entity is
 * absent. A screen whose entity is present is not touched, and nothing is caught or swallowed. It is a workaround, not a fix; the upstream
 * report is a separate matter. Without MTR or without Tianjin Metro installed it does nothing.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID)
public final class TianjinPidsCompat {

    /** The two block classes (the single and the double screen) of Tianjin Metro that share the unguarded handler. */
    static final String BLOCK_CLASS_PREFIX = "forge.ziyue.tjmetro.mod.block.BlockPIDSTianjin";

    private static boolean warned;

    private TianjinPidsCompat() {}

    static boolean isTianjinPids(Object block) {
        return block.getClass().getName().startsWith(BLOCK_CLASS_PREFIX);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        if (!isTianjinPids(level.getBlockState(pos).getBlock())) return;
        if (!ModList.get().isLoaded("mtr") || TianjinPidsProbe.hasData(level, pos)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        if (!warned) {
            warned = true;
            Init.LOGGER.warn("[BorderLink] A Tianjin Metro PIDS at {} has no data block entity; ignoring the click instead of letting Tianjin Metro crash on it (#211)", pos);
        }
    }
}
