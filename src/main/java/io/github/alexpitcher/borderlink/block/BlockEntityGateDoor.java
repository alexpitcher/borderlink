package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Holds nothing the server needs: a door's authority is its {@code PHASE} block state. It exists so the client
 * renderer has a place to keep the leaf animation clock, which it derives purely from the synchronised phase
 * ({@link io.github.alexpitcher.borderlink.render.RenderGateDoor}). The fields below are only touched on the client.
 */
public final class BlockEntityGateDoor extends BlockEntity {

    // ---- client-only animation clock (never read or written by server code) ---------------------------------
    private boolean seen;
    private boolean target;
    private float from, since, lastNow;

    public BlockEntityGateDoor(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.GATE_DOOR.get(), pos, state);
    }

    /**
     * Leaf opening progress in [0,1] at client time {@code now} (game ticks incl. partial tick), easing from where
     * the leaves currently are towards the target implied by {@code phase}, so reversals are continuous. The first
     * frame (and any frame after the door was out of view for a while) snaps to the final position rather than
     * replaying a stale animation.
     */
    public float progress(DoorPhase phase, float now, int durationTicks) {
        boolean wantOpen = phase == DoorPhase.OPEN || phase == DoorPhase.OPENING;
        if (!seen || now - lastNow > 40 || now < lastNow - 1) {
            seen = true;
            target = wantOpen;
            from = wantOpen ? 1 : 0;
            since = now - 1000;
        } else if (wantOpen != target) {
            from = current(now, durationTicks);
            target = wantOpen;
            since = now;
        }
        lastNow = now;
        return current(now, durationTicks);
    }

    private float current(float now, int durationTicks) {
        float t = Math.max(0F, Math.min(1F, (now - since) / Math.max(1, durationTicks)));
        float e = t * t * (3 - 2 * t); // smoothstep: leaves ease out of and into their end stops
        return from + ((target ? 1F : 0F) - from) * e;
    }

    /** Pure helper for tests: the eased progress for a given elapsed fraction. */
    public static float ease(float t) {
        t = Math.max(0F, Math.min(1F, t));
        return t * t * (3 - 2 * t);
    }
}
