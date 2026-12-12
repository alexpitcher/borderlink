package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.admin.DashboardSessions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The Country Administration table. Right-click (as an administrator) opens the dashboard: country list, territory map and
 * equipment overview. It holds no data itself; everything lives in the world's BorderLink data, so the block can be placed
 * anywhere, moved, or destroyed without losing any setup. Non-administrators get a polite refusal.
 */
public final class BlockCountryAdmin extends Block {

    public BlockCountryAdmin(Properties properties) {
        super(properties);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp) DashboardSessions.open(sp, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
