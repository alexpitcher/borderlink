package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.BorderLinkEntities;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.entity.ImmigrationOfficer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Keeps an officer at the desk and says whether the booth is staffed. It owns the link (the officer's UUID) and the post; the officer
 * entity only obeys. An officer that is missing is replaced after a short grace (entities load a moment after their chunk), duplicates
 * are removed, and a displaced officer is put back on its post by the entity itself.
 */
public final class BlockEntityBoothDesk extends BlockEntity {

    /** Ticks between checks. A booth has no need to be quicker than that; the lane controller reads the result every tick. */
    private static final int PERIOD = 10;
    /** How long an officer may be missing before another is created: long enough for an entity to load with its chunk. */
    private static final int GRACE_TICKS = 40;

    private UUID officerId;
    private BoothAssembly assembly;
    /** The administrator's settings for this booth (its number is the reader's lane label, kept with the reader). */
    private String title = "";
    private boolean open = true;
    private int inspectSeconds;
    private int appearance;
    private ImmigrationOfficer officer;
    private long missingSince = -1;

    public BlockEntityBoothDesk(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.BOOTH_DESK.get(), pos, state);
    }

    public Direction passengerSide() { return getBlockState().getValue(BlockBoothDesk.FACING); }

    /** Where the officer stands: the cell behind the desk, shifted 3/16 towards it so that an arm reaches across the counter. */
    public Vec3 post() {
        Direction d = passengerSide();
        return new Vec3(worldPosition.getX() + 0.5 - d.getStepX() * 0.75, worldPosition.getY(), worldPosition.getZ() + 0.5 - d.getStepZ() * 0.75);
    }

    public UUID officerId() { return officerId; }

    BoothAssembly assembly() { return assembly; }

    void setAssembly(BoothAssembly assembly) {
        this.assembly = assembly;
        setChanged();
    }

    /** The officer, if it exists, is alive and stands at its post. Called every tick by the lane controller; reads cached state only. */
    public boolean staffed() {
        return officer != null && !officer.isRemoved() && officer.atPost();
    }

    public ImmigrationOfficer officer() { return officer != null && !officer.isRemoved() ? officer : null; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BlockEntityBoothDesk be) {
        if (level instanceof ServerLevel sl && (sl.getGameTime() + pos.asLong()) % PERIOD == 0) be.maintain(sl);
        // A cached officer that was removed in between must stop counting as staff at once, not after the next check.
        if (be.officer != null && be.officer.isRemoved()) be.officer = null;
    }

    private void maintain(ServerLevel sl) {
        Vec3 post = post();
        if (!open) {   // closed by its administrator: the officer goes off duty and nobody takes the post
            releaseOfficer();
            missingSince = -1;
            return;
        }
        BlockPos postCell = BlockPos.containing(post);
        if (!sl.isLoaded(postCell)) return;
        List<ImmigrationOfficer> mine = sl.getEntitiesOfClass(ImmigrationOfficer.class, new AABB(post, post).inflate(1.5, 2.0, 1.5),
                o -> o.isAlive() && worldPosition.equals(o.desk()));
        ImmigrationOfficer keep = null;
        for (ImmigrationOfficer o : mine) if (o.officerUuid().equals(officerId)) keep = o;
        if (keep == null && !mine.isEmpty()) {
            // An officer that already claims this desk (a copied or restored block entity lost the link): adopt the one with the lowest id.
            keep = mine.stream().min(Comparator.comparingInt(ImmigrationOfficer::getId)).orElseThrow();
            officerId = keep.officerUuid();
            setChanged();
        }
        for (ImmigrationOfficer o : mine) if (o != keep) o.discard();
        if (keep != null) {
            officer = keep;
            missingSince = -1;
            keep.pinTo(worldPosition, post, passengerSide().toYRot());
            keep.setAppearance(appearance);
            return;
        }
        officer = null;
        if (!sl.isPositionEntityTicking(postCell)) return;
        if (missingSince < 0) missingSince = sl.getGameTime();
        if (sl.getGameTime() - missingSince < GRACE_TICKS) return;
        spawn(sl, post);
    }

    private void spawn(ServerLevel sl, Vec3 post) {
        ImmigrationOfficer o = BorderLinkEntities.IMMIGRATION_OFFICER.get().create(sl);
        if (o == null) return;
        o.moveTo(post.x, post.y, post.z, passengerSide().toYRot(), 0);
        o.pinTo(worldPosition, post, passengerSide().toYRot());
        o.setAppearance(appearance);
        officerId = o.officerUuid();
        sl.addFreshEntity(o);
        o.finalizeSpawn(sl, sl.getCurrentDifficultyAt(worldPosition), MobSpawnType.COMMAND, null, null);
        officer = o;
        missingSince = -1;
        setChanged();
        Init.LOGGER.info("[BorderLink] booth desk at {}: officer {} placed at its post", worldPosition.toShortString(), officerId);
    }

    /** The desk is gone: so is its officer. */
    public void releaseOfficer() {
        if (!(level instanceof ServerLevel sl)) return;
        Vec3 post = post();
        for (ImmigrationOfficer o : sl.getEntitiesOfClass(ImmigrationOfficer.class, new AABB(post, post).inflate(2.5, 3.0, 2.5), o -> worldPosition.equals(o.desk()))) o.discard();
        if (officerId != null && sl.getEntity(officerId) instanceof ImmigrationOfficer o && worldPosition.equals(o.desk())) o.discard();
        officer = null;
    }

    /** The reader that this desk serves (the one beside it whose doors lie on the far side of it, travelling away from the desk's front), or null. */
    public BlockEntityGateReader reader() {
        if (level == null) return null;
        Direction side = passengerSide();
        for (Direction toReader : new Direction[]{side.getClockWise(), side.getCounterClockWise()}) {
            BlockPos p = worldPosition.relative(toReader);
            if (level.getBlockEntity(p) instanceof BlockEntityGateReader r && BlockBoothDesk.deskPos(p, r.getBlockState()).equals(worldPosition)
                    && BlockBoothDesk.passengerSide(r.getBlockState()) == side) return r;
        }
        return null;
    }

    /** The chamber-layout reader this desk stood behind in the first staffed-booth layout (PR #72), if it still does: the booth must be rebuilt. */
    public BlockEntityGateReader legacyReader() {
        if (level == null) return null;
        for (Direction travel : Direction.Plane.HORIZONTAL) {
            if (level.getBlockEntity(worldPosition.relative(travel)) instanceof BlockEntityGateReader r && r.getBlockState().getValue(BlockGateReader.FACING) == travel
                    && r.lane() != null && r.lane().flow() == io.github.alexpitcher.borderlink.core.gate.GateFlow.CHAMBER_SCAN) return r;
        }
        return null;
    }

    /**
     * Someone at the window. A passenger presents the passport in their hand (the lane's controller does the rest); an administrator of the
     * booth's country (or an operator) with an empty hand gets the gate's setup screen, with the booth's own settings.
     */
    public void serve(ServerPlayer player) {
        BlockEntityGateReader reader = reader();
        if (reader == null) {
            player.displayClientMessage(Component.translatable(legacyReader() != null ? "borderlink.hint.booth_legacy" : "borderlink.hint.booth_no_lane"), true);
            return;
        }
        if (player.getMainHandItem().isEmpty() && reader.equipmentId() != null
                && io.github.alexpitcher.borderlink.admin.DashboardSessions.openForGate(player, reader.getBlockPos())) return;
        reader.tapStaffed(player);
    }

    // ---------------------------------------------------------------- the administrator's settings

    /** The settings as the dashboard shows them; {@code laneLabel} is the reader's. */
    public io.github.alexpitcher.borderlink.core.booth.BoothSettings settings(String laneLabel) {
        return new io.github.alexpitcher.borderlink.core.booth.BoothSettings(laneLabel, title, open, inspectSeconds, appearance);
    }

    /** Apply already-validated settings (the label goes to the reader). Takes effect at once: a closed booth's officer leaves on the next check. */
    public void apply(io.github.alexpitcher.borderlink.core.booth.BoothSettings s) {
        title = s.title();
        open = s.open();
        inspectSeconds = s.inspectSeconds();
        appearance = s.appearance();
        if (officer() != null) officer().setAppearance(appearance);
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public boolean open() { return open; }

    public String title() { return title; }

    /** This booth's inspection timings: the server's default, with the inspection set here when one is. */
    public io.github.alexpitcher.borderlink.core.booth.BoothTimings timings() {
        return settings("").timings(io.github.alexpitcher.borderlink.config.BorderLinkConfig.boothTimings());
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (assembly != null) tag.put("Assembly", assembly.save());
        if (officerId != null) tag.putUUID("Officer", officerId);
        if (!title.isEmpty()) tag.putString("Title", title);
        tag.putBoolean("Open", open);
        if (inspectSeconds > 0) tag.putInt("InspectSeconds", inspectSeconds);
        if (appearance > 0) tag.putInt("Appearance", appearance);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        assembly = tag.contains("Assembly") ? BoothAssembly.load(tag.getCompound("Assembly"), worldPosition) : null;
        officerId = tag.hasUUID("Officer") ? tag.getUUID("Officer") : null;
        var s = new io.github.alexpitcher.borderlink.core.booth.BoothSettings("", tag.getString("Title"), !tag.contains("Open") || tag.getBoolean("Open"),
                tag.getInt("InspectSeconds"), tag.getInt("Appearance"));
        if (s.problem() != null) s = io.github.alexpitcher.borderlink.core.booth.BoothSettings.DEFAULT;   // an edited or damaged tag never applies half a setting
        title = s.title();
        open = s.open();
        inspectSeconds = s.inspectSeconds();
        appearance = s.appearance();
        officer = null;
        missingSince = -1;
    }
}
