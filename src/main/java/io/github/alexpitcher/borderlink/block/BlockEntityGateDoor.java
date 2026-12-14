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

    /** The governing country's accent colour (0xRRGGBB) pushed by the lane's controller, or -1 for none. Cosmetic and synced to clients only; never persisted. */
    private int accent = -1;

    /**
     * The lane controller (its equipment id) that owns this door, or null. A door has at most one owner, so a lane can only ever open
     * or close its own doors. Persisted; never sent to clients. See {@link io.github.alexpitcher.borderlink.core.gate.LaneResolution}.
     */
    private java.util.UUID owner;

    public BlockEntityGateDoor(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.GATE_DOOR.get(), pos, state);
    }

    /** The lane's {@link GateLed} mode, pushed by the controller; cosmetic, synced, never persisted. */
    private int led = GateLed.AUTO;

    public int led() { return led; }

    /** Flash cycle of an alarm LED in ticks (synced with the mode; the lane's config, so every light of a zone agrees). */
    private int ledPeriod = 20;

    public int ledPeriod() { return ledPeriod; }

    private long ledFrom;
    private final AlarmPhase ledPhase = new AlarmPhase();

    /** Client: ticks since the alarm LED's activation (server time), for the flash phase. */
    public float ledPhaseTicks(float clockNow) { return ledPhase.ticks(clockNow); }

    public void setLedFrom(long from) {
        if (from == ledFrom) return;
        ledFrom = from;
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public void setLedPeriod(int ticks) {
        if (ticks == ledPeriod) return;
        ledPeriod = ticks;
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public void setLed(int mode) {
        if (mode == led) return;
        led = mode;
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public int accent() { return accent; }

    public java.util.UUID owner() { return owner; }

    /** Server: record (or with null release) the owning controller. Marks the chunk dirty only when it changes. */
    public void setOwner(java.util.UUID id) {
        if (java.util.Objects.equals(owner, id)) return;
        owner = id;
        setChanged();
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag) {
        super.saveAdditional(tag);
        if (owner != null) tag.putUUID("owner", owner);
    }

    @Override
    public void load(net.minecraft.nbt.CompoundTag tag) {
        super.load(tag);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
    }

    /** Server: the lane's controller tells this door whose accent to show. Syncs only when it changes. */
    public void setAccent(int rgb) {
        if (rgb == accent) return;
        accent = rgb;
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    public net.minecraft.nbt.CompoundTag getUpdateTag() {
        var t = new net.minecraft.nbt.CompoundTag();
        t.putInt("accent", accent);
        t.putInt("led", led);
        t.putInt("led_period", ledPeriod);
        t.putLong("led_from", ledFrom);
        return t;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection net, net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket pkt) {
        var tag = pkt.getTag();
        if (tag != null) handleUpdateTag(tag);
    }

    @Override
    public void handleUpdateTag(net.minecraft.nbt.CompoundTag tag) {
        accent = tag.contains("accent") ? tag.getInt("accent") : -1;
        led = tag.getInt("led");
        ledPeriod = tag.getInt("led_period") == 0 ? 20 : tag.getInt("led_period");
        ledFrom = tag.getLong("led_from");
        ledPhase.sync(ledFrom, level == null ? ledFrom : level.getGameTime(), io.github.alexpitcher.borderlink.client.AnimationClock.now(0));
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
