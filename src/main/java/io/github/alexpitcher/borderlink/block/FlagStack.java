package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * A freestanding flagstaff is a stack of real blocks: the base ({@link BlockDecorFlag}, which owns the cloth and the height) and, above it,
 * {@link BlockFlagSegment}s. The base's {@code HEIGHT} is always derived from the blocks actually present ({@link #recount}), so the
 * stack can never claim cells it does not own: breaking a piece, losing the support, a copy or a half-pasted schematic all heal to what stands.
 */
public final class FlagStack {

    /** Total blocks of a stack, including the base. 1 is the original single-block flagstaff. */
    public static final int MAX_HEIGHT = 8;

    private FlagStack() {}

    static boolean isBase(BlockState s) { return s.getBlock() instanceof BlockDecorFlag f && !f.isWall(); }

    static boolean isSegment(BlockState s) { return s.is(Blocks.FLAG_SEGMENT.get()); }

    /** The base of the stack that the piece at {@code pos} belongs to, or null when none stands below it. */
    public static BlockPos baseOf(Level level, BlockPos pos) {
        BlockPos p = pos;
        for (int i = 0; i < MAX_HEIGHT; i++) {
            BlockState s = level.getBlockState(p);
            if (isBase(s)) return p;
            if (!isSegment(s)) return null;
            p = p.below();
        }
        return null;
    }

    /** Re-derive the base's height and every piece's "top" flag from the blocks that are really there. Server side only. */
    public static void recount(Level level, BlockPos base) {
        if (level.isClientSide) return;
        BlockState b = level.getBlockState(base);
        if (!isBase(b)) return;
        int n = 0;
        while (n < MAX_HEIGHT - 1 && isSegment(level.getBlockState(base.above(n + 1)))) n++;
        for (int i = 1; i <= n; i++) {
            BlockPos p = base.above(i);
            BlockState s = level.getBlockState(p);
            boolean top = i == n;
            BlockState want = s.setValue(BlockFlagSegment.TOP, top).setValue(BlockDecorFlag.FACING, b.getValue(BlockDecorFlag.FACING));
            if (want != s) level.setBlock(p, want, 3);
        }
        if (b.getValue(BlockDecorFlag.HEIGHT) != n + 1) level.setBlock(base, b.setValue(BlockDecorFlag.HEIGHT, n + 1), 3);
    }

    /** One step taller ({@code grow}) or shorter, with a hint on the action bar. The server is the only place this runs. */
    public static void resize(Level level, BlockPos base, Player player, boolean grow) {
        if (!isBase(level.getBlockState(base))) return;
        recount(level, base);   // never trust the cached HEIGHT: a stale or half-pasted base must not decide which block is removed
        BlockState b = level.getBlockState(base);
        int h = b.getValue(BlockDecorFlag.HEIGHT);
        if (!grow) {
            if (h <= 1) { hint(player, "borderlink.flag.min"); return; }
            BlockPos top = base.above(h - 1);
            if (!isSegment(level.getBlockState(top))) { hint(player, "borderlink.flag.min"); return; }   // only ever remove a piece of this flagstaff
            level.setBlock(top, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);   // onRemove re-counts
            recount(level, base);
            hint(player, "borderlink.flag.height", level.getBlockState(base).getValue(BlockDecorFlag.HEIGHT), MAX_HEIGHT);
            return;
        }
        if (h >= MAX_HEIGHT) { hint(player, "borderlink.flag.max", MAX_HEIGHT); return; }
        BlockPos at = base.above(h);
        if (level.isOutsideBuildHeight(at)) { hint(player, "borderlink.flag.limit"); return; }
        BlockState there = level.getBlockState(at);
        BlockState seg = Blocks.FLAG_SEGMENT.get().defaultBlockState().setValue(BlockDecorFlag.FACING, b.getValue(BlockDecorFlag.FACING));
        boolean free = (there.isAir() || (there.canBeReplaced() && there.getFluidState().isEmpty())) && level.isUnobstructed(seg, at, CollisionContext.empty());
        if (!free) { hint(player, "borderlink.flag.blocked"); return; }
        level.setBlock(at, seg, 3);
        recount(level, base);
        hint(player, "borderlink.flag.height", level.getBlockState(base).getValue(BlockDecorFlag.HEIGHT), MAX_HEIGHT);
    }

    private static void hint(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable(key, args), true);
    }
}
