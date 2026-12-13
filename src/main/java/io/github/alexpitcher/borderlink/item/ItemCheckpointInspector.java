package io.github.alexpitcher.borderlink.item;

import io.github.alexpitcher.borderlink.admin.LaneInspector;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Right-click any checkpoint equipment (door, reader, side panel, indicator) to read, in chat, what lane it belongs to and what is wrong with it. Changes nothing. */
public final class ItemCheckpointInspector extends Item {

    public ItemCheckpointInspector(Properties properties) { super(properties.stacksTo(1)); }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (!ctx.getLevel().isClientSide && ctx.getPlayer() instanceof ServerPlayer sp) LaneInspector.inspect(sp, ctx.getClickedPos());
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("borderlink.inspect.tooltip").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
