package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.gate.DoorTarget;
import io.github.alexpitcher.borderlink.core.gate.Effect;
import io.github.alexpitcher.borderlink.core.gate.GateMachine;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.gate.Observation;
import io.github.alexpitcher.borderlink.core.gate.ScanRequest;
import io.github.alexpitcher.borderlink.core.gate.ScanResult;
import io.github.alexpitcher.borderlink.core.gate.Status;
import io.github.alexpitcher.borderlink.core.geometry.Box;
import io.github.alexpitcher.borderlink.core.geometry.Zone;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.CrossingRecord;
import io.github.alexpitcher.borderlink.core.policy.Decision;
import io.github.alexpitcher.borderlink.core.policy.DenialReason;
import io.github.alexpitcher.borderlink.core.policy.Presentation;
import io.github.alexpitcher.borderlink.core.policy.Stage;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import io.github.alexpitcher.borderlink.persist.DataNbt;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Controller for one lane. Adapter between the world and the pure {@link GateMachine}: it observes (entities,
 * chunks), feeds the machine once per tick, and carries out its effects. The machine is the only place that
 * decides; this class never opens a door on its own initiative.
 */
public final class BlockEntityGateReader extends BlockEntity {

    private String checkpointId = "";
    private GateMachine machine;
    private GateMachine.Snapshot loadedSnapshot;
    private boolean recovered;
    private boolean emergencyLatched;

    // Transient diagnostics + client display (synced).
    private String laneProblem = "";
    private LaneAssembler.Lane lane;
    private String syncKey = Status.READY, syncPhase = GatePhase.IDLE.name(), syncTitle = "";
    private List<String> syncArgs = List.of();

    public BlockEntityGateReader(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.GATE_READER.get(), pos, state);
    }

    // ------------------------------------------------------------------ binding / diagnostics

    public String checkpointId() { return checkpointId; }

    public void bind(String checkpointId) {
        this.checkpointId = Objects.requireNonNullElse(checkpointId, "");
        setChanged();
        sync();
    }

    public GatePhase phase() { return machine == null ? GatePhase.IDLE : machine.phase(); }

    public String problem() { return laneProblem; }

    public GateMachine machineForTests() { return machine(); }

    public LaneAssembler.Lane lane() { return lane; }

    /** Operator reset (command): drop the transaction and walk occupants out through the entry side. */
    public void adminReset() {
        if (level instanceof ServerLevel sl) {
            machine().adminReset(sl.getGameTime());
            applyEffects(sl);
            sync();
        }
    }

    // ------------------------------------------------------------------ machine

    private GateMachine machine() {
        if (machine == null) {
            if (loadedSnapshot != null) machine = GateMachine.restore(loadedSnapshot, BorderLinkConfig.timings(), this::decide);
            else machine = new GateMachine(BorderLinkConfig.timings(), this::decide);
        }
        return machine;
    }

    /** Server-authoritative decision from live registry, definitions and clock. */
    private Decision decide(UUID player, UUID passport, Stage stage) {
        if (!(level instanceof ServerLevel sl)) return Decision.deny(DenialReason.CHECKPOINT_UNAVAILABLE);
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        return POLICY.evaluate(stage, new Presentation(player, passport, checkpointId), data.definitions(), data.passports(), sl.getGameTime());
    }

    private static final io.github.alexpitcher.borderlink.core.policy.PolicyEngine POLICY = new io.github.alexpitcher.borderlink.core.policy.PolicyEngine();

    /** A player taps the reader (right-click). Server only. */
    public void tap(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return;
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        refreshLane();
        if (lane == null) {
            player.displayClientMessage(Component.translatable(DenialReason.CHECKPOINT_UNAVAILABLE.translationKey()), true);
            return;
        }
        UUID passport = findPassport(player);
        long now = sl.getGameTime();
        ensureRecovered(now); // a tap can arrive before this block entity's first tick
        ScanResult r = machine().scan(now, new ScanRequest(player.getUUID(), passport, UUID.randomUUID(), occupants(sl).size()));
        switch (r.kind()) {
            case BUSY -> player.displayClientMessage(Component.translatable(Status.BUSY), true);
            case OUT_OF_SERVICE -> player.displayClientMessage(Component.translatable(Status.OUT_OF_SERVICE), true);
            default -> { /* ACCEPTED/REFUSED/IN_PROGRESS are reported through effects */ }
        }
        data.passports().touchHolderName(player.getUUID(), player.getGameProfile().getName());
        applyEffects(sl);
        sync();
    }

    /** Held passport first (main hand, off hand), then the first one anywhere in the inventory. */
    private static UUID findPassport(Player player) {
        for (ItemStack s : List.of(player.getMainHandItem(), player.getOffhandItem())) {
            var id = ItemPassport.passportId(s);
            if (id.isPresent()) return id.get();
        }
        for (ItemStack s : player.getInventory().items) {
            var id = ItemPassport.passportId(s);
            if (id.isPresent()) return id.get();
        }
        return null;
    }

    // ------------------------------------------------------------------ tick

    public static void serverTick(Level level, BlockPos pos, BlockState state, BlockEntityGateReader be) {
        if (level instanceof ServerLevel sl) be.tick(sl);
    }

    private void refreshLane() {
        LaneAssembler.Assembly a = LaneAssembler.assemble(level, getBlockPos(),
                getBlockState().getValue(BlockGateReader.FACING), getBlockState().getValue(BlockGateReader.DOORS_LEFT),
                getBlockState().getValue(BlockGateReader.WIDTH));
        lane = a.lane();
        laneProblem = a.problem() == null ? "" : a.problem();
    }

    private void tick(ServerLevel sl) {
        long now = sl.getGameTime();
        GateMachine m = machine();
        ensureRecovered(now);
        refreshLane();
        if (lane == null) {
            // Unknown geometry (or chunk not loaded): never guess. A lane that goes invalid while someone is
            // inside keeps its last door targets; the machine's own timeouts and recovery still apply on reload.
            if (m.phase() != GatePhase.OUT_OF_SERVICE && !"chunk not loaded".equals(laneProblem)) {
                Init.LOGGER.warn("[BorderLink] gate reader at {} is out of service: {}", worldPosition.toShortString(), laneProblem);
                m.setOutOfService(now);
            }
            applyEffects(sl);
            sync();
            return;
        }
        if (m.phase() == GatePhase.OUT_OF_SERVICE) m.clearOutOfService(now);

        boolean powered = sl.hasNeighborSignal(worldPosition);
        if (powered != emergencyLatched) {
            emergencyLatched = powered;
            m.setEmergency(now, powered);
        }

        m.tick(now, observe(sl, m));
        applyEffects(sl);
        reconcileDoors(sl, m);
        sync();
    }

    /** Recovery of persisted state must precede any other use of the machine, including a tap before the first tick. */
    private void ensureRecovered(long now) {
        if (!recovered) {
            machine().recover(now);
            recovered = true;
        }
    }

    private static AABB aabb(Box b) {
        return new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
    }

    private List<LivingEntity> occupants(ServerLevel sl) {
        if (lane == null) refreshLane();
        if (lane == null) return List.of();
        return sl.getEntitiesOfClass(LivingEntity.class, aabb(lane.layout().chamber()), LaneEntityFilter::counts);
    }

    private Observation observe(ServerLevel sl, GateMachine m) {
        var layout = lane.layout();
        boolean present = false;
        Zone zone = Zone.OTHER;
        UUID bound = m.playerId();
        if (bound != null && m.hasActiveTransaction()) {
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(bound);
            if (p == null) {
                var e = sl.getEntity(bound); // also finds players that are in the level but not in the PlayerList
                p = e instanceof ServerPlayer s ? s : null;
            }
            if (p != null && p.isAlive() && !p.isSpectator() && p.level() == sl) {
                present = true;
                zone = layout.zoneOf(p.getX(), p.getY(), p.getZ());
            }
        }
        boolean entryBlocked = !sl.getEntitiesOfClass(LivingEntity.class, aabb(layout.entryCell()), LaneEntityFilter::counts).isEmpty();
        boolean exitBlocked = !sl.getEntitiesOfClass(LivingEntity.class, aabb(layout.exitCell()), LaneEntityFilter::counts).isEmpty();
        return new Observation(present, zone, occupants(sl).size(), entryBlocked, exitBlocked);
    }

    private void reconcileDoors(ServerLevel sl, GateMachine m) {
        int t = BorderLinkConfig.timings().doorTicks();
        for (BlockPos p : lane.entryDoors()) {
            BlockGateDoor.setTarget(sl, p, m.entryTarget() == DoorTarget.OPEN, t);
            BlockGateDoor.settleIfStuck(sl, p);
        }
        for (BlockPos p : lane.exitDoors()) {
            BlockGateDoor.setTarget(sl, p, m.exitTarget() == DoorTarget.OPEN, t);
            BlockGateDoor.settleIfStuck(sl, p);
        }
    }

    // ------------------------------------------------------------------ effects

    private void applyEffects(ServerLevel sl) {
        BorderLinkData data = BorderLinkData.get(sl.getServer());
        for (Effect e : machine().drainEffects()) {
            if (e instanceof Effect.Notify n) {
                ServerPlayer p = sl.getServer().getPlayerList().getPlayer(n.player());
                if (p != null) {
                    Component msg = Component.translatable(n.key(), n.args().toArray());
                    p.displayClientMessage(n.refusal() ? Component.literal("✖ ").append(msg) : Component.literal("✔ ").append(msg), true);
                    p.sendSystemMessage(msg);
                }
            } else if (e instanceof Effect.PlayCue c) {
                var sound = switch (c.cue()) {
                    case SCAN_ACCEPTED -> SoundEvents.NOTE_BLOCK_CHIME.get();
                    case APPROVED -> SoundEvents.NOTE_BLOCK_BELL.get();
                    case SCAN_REFUSED, REFUSED -> SoundEvents.NOTE_BLOCK_BASS.get();
                };
                sl.playSound(null, worldPosition, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
            } else if (e instanceof Effect.RecordCrossing rc) {
                recordCrossing(sl, data, rc);
            } else if (e instanceof Effect.TransactionEnded te) {
                Init.LOGGER.debug("[BorderLink] {} tx {} ended: {}", worldPosition.toShortString(), te.txId(), te.outcome());
            }
        }
    }

    private void recordCrossing(ServerLevel sl, BorderLinkData data, Effect.RecordCrossing rc) {
        Checkpoint cp = data.definitions().checkpoint(checkpointId).orElse(null);
        if (cp == null) {
            Init.LOGGER.error("[BorderLink] crossing {} not recorded: checkpoint '{}' no longer exists", rc.txId(), checkpointId);
            return;
        }
        boolean added = data.crossings().add(new CrossingRecord(rc.txId(), rc.passportId(), rc.playerId(), cp.id(),
                cp.fromCountryId(), cp.toCountryId(), sl.getGameTime()), BorderLinkConfig.retention());
        if (!added) Init.LOGGER.debug("[BorderLink] duplicate crossing {} ignored", rc.txId());
    }

    // ------------------------------------------------------------------ persistence + sync

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("checkpoint", checkpointId);
        if (machine != null) tag.put("gate", DataNbt.write(machine.snapshot()));
        else if (loadedSnapshot != null) tag.put("gate", DataNbt.write(loadedSnapshot));
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        checkpointId = tag.getString("checkpoint");
        if (tag.contains("gate")) {
            // Machine is created lazily with the persisted snapshot, then recover() runs on its first tick.
            loadedSnapshot = DataNbt.readGate(tag.getCompound("gate"), 0);
            machine = null;
            recovered = false;
        }
    }

    private void sync() {
        if (level == null || level.isClientSide || machine == null) return;
        String title = level instanceof ServerLevel sl
                ? BorderLinkData.get(sl.getServer()).definitions().checkpoint(checkpointId).map(Checkpoint::displayName).orElse("") : "";
        String phase = machine.phase().name();
        if (!machine.statusKey().equals(syncKey) || !machine.statusArgs().equals(syncArgs) || !phase.equals(syncPhase)
                || !title.equals(syncTitle)) {
            syncKey = machine.statusKey();
            syncArgs = machine.statusArgs();
            syncPhase = phase;
            syncTitle = title;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        t.putString("status", syncKey);
        t.putString("phase", syncPhase);
        t.putString("title", syncTitle);
        var l = new net.minecraft.nbt.ListTag();
        for (String a : syncArgs) l.add(net.minecraft.nbt.StringTag.valueOf(a));
        t.put("args", l);
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // client-side mirror
    public String displayKey() { return syncKey; }

    public List<String> displayArgs() { return syncArgs; }

    public String displayPhase() { return syncPhase; }

    public String displayTitle() { return syncTitle; }

    @Override
    public void handleUpdateTag(CompoundTag t) {
        syncKey = t.getString("status").isEmpty() ? Status.READY : t.getString("status");
        syncPhase = t.getString("phase");
        syncTitle = t.getString("title");
        List<String> a = new ArrayList<>();
        var l = t.getList("args", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) a.add(l.getString(i));
        syncArgs = a;
    }

    /** Which entities count as people in the lane: players and mobs, not armour stands, items or projectiles. */
    static final class LaneEntityFilter {
        static boolean counts(LivingEntity e) {
            return e.isAlive() && !e.isSpectator() && (e instanceof Player || e instanceof Mob);
        }
    }
}
