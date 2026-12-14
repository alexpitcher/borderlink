package io.github.alexpitcher.borderlink.item;

import io.github.alexpitcher.borderlink.admin.PrefabService;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Spec;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Builds a complete checkpoint lane in one click: doors, reader, side walls and overhead indicator, pointed in the direction the
 * builder faces. Right-click a floor cell to place it (a preview of the footprint shows before you do), right-click in the air or
 * sneak-click to choose an e-gate or staffed booth. The server decides everything, see {@link PrefabService}.
 */
public final class ItemCheckpointBuilder extends Item {

    public static final String KEY = "Lane";

    public ItemCheckpointBuilder(Properties properties) {
        super(properties.stacksTo(1));
    }

    public static Spec spec(ItemStack stack) {
        CompoundTag t = stack.getTagElement(KEY);
        if (t == null) return Spec.DEFAULT;
        CheckpointPlan.Variant[] vs = CheckpointPlan.Variant.values();
        CheckpointPlan.Layout[] ls = CheckpointPlan.Layout.values();
        return new Spec(vs[Math.floorMod(t.getInt("variant"), vs.length)], ls[Math.floorMod(t.getInt("layout"), ls.length)],
                t.contains("depth") ? t.getInt("depth") : CheckpointPlan.DEFAULT_DEPTH, t.getBoolean("mirror"), t.getBoolean("staffed"));
    }

    public static void setSpec(ItemStack stack, Spec s) {
        CompoundTag t = stack.getOrCreateTagElement(KEY);
        t.putInt("variant", s.variant().ordinal());
        t.putInt("layout", s.layout().ordinal());
        t.putInt("depth", s.depth());
        t.putBoolean("mirror", s.mirror());
        t.putBoolean("staffed", s.staffed());
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (player.isShiftKeyDown()) return configure(ctx.getLevel(), player);
        if (!ctx.getLevel().isClientSide && player instanceof ServerPlayer sp) {
            PrefabService.build(sp, ctx.getHand(), new BlockHitResult(ctx.getClickLocation(), ctx.getClickedFace(), ctx.getClickedPos(), ctx.isInside()));
        }
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        InteractionResult r = configure(level, player);
        return new InteractionResultHolder<>(r, stack);
    }

    private static InteractionResult configure(Level level, Player player) {
        if (level.isClientSide) net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> io.github.alexpitcher.borderlink.client.builder.BuilderScreen.open());
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    public static Component side(Spec s) {
        return Component.translatable(s.mirror() ? "borderlink.builder.side.left" : "borderlink.builder.side.right");
    }

    public static Component summary(Spec s) {
        if (s.hasDesk()) return Component.translatable("borderlink.builder.summary.booth", side(s), s.depth());
        return Component.translatable("borderlink.builder.summary",
                Component.translatable("borderlink.builder.variant." + s.variant().name().toLowerCase(Locale.ROOT)),
                Component.translatable("borderlink.builder.layout." + s.layout().name().toLowerCase(Locale.ROOT)), s.depth());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("borderlink.builder.tooltip").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("borderlink.builder.place").withStyle(ChatFormatting.GRAY));
        tooltip.add(summary(spec(stack)).copy().withStyle(ChatFormatting.AQUA));
    }
}
