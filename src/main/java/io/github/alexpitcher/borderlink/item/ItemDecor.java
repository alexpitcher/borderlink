package io.github.alexpitcher.borderlink.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** A scenery item: its tooltip says plainly that it is non-functional, so it can be told apart from live equipment by inspection. */
public final class ItemDecor extends BlockItem {

    public ItemDecor(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("borderlink.decor.tooltip").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
