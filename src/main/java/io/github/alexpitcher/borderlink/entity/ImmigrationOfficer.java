package io.github.alexpitcher.borderlink.entity;

import io.github.alexpitcher.borderlink.block.BlockBoothDesk;
import io.github.alexpitcher.borderlink.block.BlockEntityBoothDesk;
import io.github.alexpitcher.borderlink.core.booth.BoothTimings;
import io.github.alexpitcher.borderlink.core.booth.Choreography;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * The officer at a staffed passport booth. Villager-shaped (its own model and skin) but deliberately not a villager: no brain, no
 * profession, no trades, no inventory, no vanilla GUI. It is <b>pinned</b> to the post its {@link BlockEntityBoothDesk} gives it, is
 * invulnerable (an operator or the void can still remove it) and only exists while its desk does.
 *
 * <p>It decides nothing. The lane's {@code GateMachine} decides; the desk's lane controller tells this entity when an inspection
 * started, who the passenger is and what the verdict was, and the client turns that into the hand-over, inspection and stamp. The
 * passport it shows is a cosmetic copy ({@code ItemPassport.cosmeticCopy}); the real item never leaves the passenger.
 */
public final class ImmigrationOfficer extends Mob {

    public static final long NONE = Long.MIN_VALUE;

    /** Game time the inspection started, or {@link #NONE}. */
    private static final EntityDataAccessor<Long> DATA_START = SynchedEntityData.defineId(ImmigrationOfficer.class, EntityDataSerializers.LONG);
    /** 0 none, 1 an inspection, 2 a quick refusal. */
    private static final EntityDataAccessor<Integer> DATA_PLAN = SynchedEntityData.defineId(ImmigrationOfficer.class, EntityDataSerializers.INT);
    /** The four stage lengths, packed (see {@link #pack}), so the client needs no configuration to play the inspection. */
    private static final EntityDataAccessor<Long> DATA_TIMES = SynchedEntityData.defineId(ImmigrationOfficer.class, EntityDataSerializers.LONG);
    /** {@link Choreography.Verdict#id()}. */
    private static final EntityDataAccessor<Integer> DATA_VERDICT = SynchedEntityData.defineId(ImmigrationOfficer.class, EntityDataSerializers.INT);
    /** Entity id of the passenger being served, or -1. */
    private static final EntityDataAccessor<Integer> DATA_PASSENGER = SynchedEntityData.defineId(ImmigrationOfficer.class, EntityDataSerializers.INT);
    /** What the passport looks like (cover, flag, country name): no id, serial or holder. */
    private static final EntityDataAccessor<ItemStack> DATA_PROXY = SynchedEntityData.defineId(ImmigrationOfficer.class, EntityDataSerializers.ITEM_STACK);
    /** Which appearance (0 .. BoothSettings.APPEARANCES - 1), set by the booth's administrator through the desk. */
    private static final EntityDataAccessor<Integer> DATA_APPEARANCE = SynchedEntityData.defineId(ImmigrationOfficer.class, EntityDataSerializers.INT);

    private BlockPos desk;
    /** Where the officer stands (the desk block entity supplies and re-supplies it). */
    private Vec3 post;
    private float postYaw;
    /** Ticks without a desk that claims this officer; it disappears with its desk, but not on a single hiccup. */
    private int orphanTicks;

    public ImmigrationOfficer(EntityType<? extends ImmigrationOfficer> type, Level level) {
        super(type, level);
        setNoAi(true);
        setInvulnerable(true);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.0).add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DATA_START, NONE);
        entityData.define(DATA_PLAN, 0);
        entityData.define(DATA_TIMES, 0L);
        entityData.define(DATA_VERDICT, 0);
        entityData.define(DATA_PASSENGER, -1);
        entityData.define(DATA_APPEARANCE, 0);
        entityData.define(DATA_PROXY, ItemStack.EMPTY);
    }

    @Override
    protected void registerGoals() { /* no goals: the officer never moves of its own accord */ }

    // ---------------------------------------------------------------- server: the desk and its lane drive these

    public void pinTo(BlockPos desk, Vec3 post, float yaw) {
        this.desk = desk.immutable();
        this.post = post;
        this.postYaw = yaw;
    }

    public BlockPos desk() { return desk; }

    /** True when the officer stands at its post and could serve a passenger. */
    public boolean atPost() {
        return isAlive() && !isRemoved() && post != null && position().distanceToSqr(post) < 0.04;
    }

    /** Show an inspection that started at {@code start}; writes only what changed, so nothing is sent while it runs. */
    public void showInspection(BoothTimings timings, boolean quickRefusal, long start, int passengerEntityId, ItemStack proxy) {
        entityData.set(DATA_PLAN, quickRefusal ? 2 : 1);
        entityData.set(DATA_TIMES, pack(timings));
        entityData.set(DATA_START, start);
        entityData.set(DATA_PASSENGER, passengerEntityId);
        if (!ItemStack.matches(entityData.get(DATA_PROXY), proxy)) entityData.set(DATA_PROXY, proxy);
    }

    public void showVerdict(Choreography.Verdict v) { entityData.set(DATA_VERDICT, v.id()); }

    public void clearInspection() {
        if (entityData.get(DATA_START) == NONE && entityData.get(DATA_PLAN) == 0) return;
        entityData.set(DATA_START, NONE);
        entityData.set(DATA_PLAN, 0);
        entityData.set(DATA_VERDICT, 0);
        entityData.set(DATA_PASSENGER, -1);
        entityData.set(DATA_PROXY, ItemStack.EMPTY);
    }

    public boolean inspecting() { return entityData.get(DATA_START) != NONE; }

    public int appearance() { return entityData.get(DATA_APPEARANCE); }

    public void setAppearance(int a) { if (entityData.get(DATA_APPEARANCE) != a) entityData.set(DATA_APPEARANCE, a); }

    // ---------------------------------------------------------------- client: what to draw

    public int passengerId() { return entityData.get(DATA_PASSENGER); }

    public ItemStack proxy() { return entityData.get(DATA_PROXY); }

    public Choreography.Verdict verdict() { return Choreography.Verdict.of(entityData.get(DATA_VERDICT)); }

    public long startTick() { return entityData.get(DATA_START); }

    public Choreography.Plan plan() {
        BoothTimings t = unpack(entityData.get(DATA_TIMES));
        return entityData.get(DATA_PLAN) == 2 ? Choreography.Plan.quickRefusal(t) : Choreography.Plan.accepted(t);
    }

    /** The pose now, from the game clock, so every client shows the same moment. IDLE when no inspection runs. */
    public Choreography.Frame frame(float partialTick) {
        long start = startTick();
        if (start == NONE || entityData.get(DATA_PLAN) == 0) return Choreography.IDLE;
        return Choreography.at(plan(), level().getGameTime() - start + partialTick);
    }

    static long pack(BoothTimings t) {
        return ((long) t.handoverTicks() << 36) | ((long) t.inspectTicks() << 24) | ((long) t.stampTicks() << 12) | t.giveBackTicks();
    }

    static BoothTimings unpack(long v) {
        if (v == 0) return BoothTimings.defaults();
        return new BoothTimings((int) (v >> 36 & 0xFFF), (int) (v >> 24 & 0xFFF), (int) (v >> 12 & 0xFFF), (int) (v & 0xFFF));
    }

    // ---------------------------------------------------------------- behaviour

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl)) return;
        if (desk == null || !(sl.getBlockEntity(desk) instanceof BlockEntityBoothDesk d) || !(sl.getBlockState(desk).getBlock() instanceof BlockBoothDesk)
                || !uuid.equals(d.officerId())) {
            // An officer with no desk that claims it (the desk was broken, replaced or copied) has no station to keep.
            if (sl.isLoaded(desk == null ? blockPosition() : desk) && ++orphanTicks > 40) discard();
            return;
        }
        orphanTicks = 0;
        if (post == null) return;
        if (position().distanceToSqr(post) > 1.0E-4) {
            setPos(post);
            setDeltaMovement(Vec3.ZERO);
        }
        setYRot(postYaw);
        setYBodyRot(postYaw);
        // Serving: look at the passenger. Otherwise: look at whoever is walking up to the window (in front of the booth, within a few blocks).
        int id = passengerId();
        Player p = id >= 0 && sl.getEntity(id) instanceof Player serving ? serving : approaching(sl);
        float head = postYaw, pitch = 0F;
        if (p != null) {
            float want = (float) (Math.toDegrees(Math.atan2(p.getZ() - getZ(), p.getX() - getX())) - 90.0);
            head = postYaw + Mth.clamp(Mth.wrapDegrees(want - postYaw), -55F, 55F);
            double dy = p.getEyeY() - getEyeY(), dist = Math.sqrt(p.distanceToSqr(getX(), p.getY(), getZ()));
            pitch = Mth.clamp((float) -Math.toDegrees(Math.atan2(dy, Math.max(0.5, dist))), -25F, 25F);
        }
        // turn the head smoothly rather than snapping to each new position
        setYHeadRot(getYHeadRot() + Mth.wrapDegrees(head - getYHeadRot()) * 0.35F);
        setXRot(getXRot() + (pitch - getXRot()) * 0.35F);
    }

    /** How far in front of the window a person is noticed. */
    private static final double NOTICE = 6.0;

    /** The nearest player in front of the officer's window, within {@link #NOTICE} blocks, or null. */
    private Player approaching(ServerLevel sl) {
        double fx = -Math.sin(Math.toRadians(postYaw)), fz = Math.cos(Math.toRadians(postYaw));
        Player best = null;
        double bestD = NOTICE * NOTICE;
        for (Player p : sl.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            double dx = p.getX() - getX(), dz = p.getZ() - getZ(), d = dx * dx + dz * dz + (p.getY() - getY()) * (p.getY() - getY());
            if (d >= bestD || dx * fx + dz * fz < 0.4) continue;   // only people in front of the window
            best = p;
            bestD = d;
        }
        return best;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (hand != InteractionHand.MAIN_HAND || desk == null) return InteractionResult.PASS;
        if (level().getBlockEntity(desk) instanceof BlockEntityBoothDesk d && player instanceof ServerPlayer sp) d.serve(sp);
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean isPushable() { return false; }

    @Override
    protected void doPush(Entity other) { /* an officer is not shoved out of its booth */ }

    @Override
    public boolean isPushedByFluid() { return false; }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public boolean canBeLeashed(Player player) { return false; }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (desk != null) tag.putIntArray("Desk", new int[]{desk.getX(), desk.getY(), desk.getZ()});
        if (post != null) {
            tag.putDouble("PostX", post.x);
            tag.putDouble("PostY", post.y);
            tag.putDouble("PostZ", post.z);
            tag.putFloat("PostYaw", postYaw);
        }
        tag.putInt("Appearance", appearance());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setNoAi(true);
        setInvulnerable(true);
        setPersistenceRequired();
        int[] d = tag.getIntArray("Desk");
        if (d.length == 3) desk = new BlockPos(d[0], d[1], d[2]);
        if (tag.contains("PostX")) post = new Vec3(tag.getDouble("PostX"), tag.getDouble("PostY"), tag.getDouble("PostZ"));
        postYaw = tag.getFloat("PostYaw");
        setAppearance(Math.max(0, Math.min(io.github.alexpitcher.borderlink.core.booth.BoothSettings.APPEARANCES - 1, tag.getInt("Appearance"))));
    }

    public UUID officerUuid() { return uuid; }
}
