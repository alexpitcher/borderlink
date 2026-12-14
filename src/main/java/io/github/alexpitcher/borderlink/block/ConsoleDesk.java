package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.BorderLinkEntities;
import io.github.alexpitcher.borderlink.admin.ConsoleService;
import io.github.alexpitcher.console.ConsoleSeat;
import io.github.alexpitcher.console.ConsoleProvider;
import io.github.alexpitcher.console.ConsoleLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public final class ConsoleDesk extends BlockEntity implements ConsoleProvider.Station {
    private static final ConsoleProvider.Registry<ConsoleDesk> PROVIDERS = new ConsoleProvider.Registry<>();
    static { PROVIDERS.register("border", ConsoleService::suggest, ConsoleService::new); }
    private UUID id = UUID.randomUUID();
    private String scope = "";
    private String preset = "012";
    private ConsoleSeat seat;
    private ConsoleProvider session;

    public ConsoleDesk(BlockPos pos, BlockState state) { super(BlockEntityTypes.CONSOLE.get(), pos, state); }
    public ConsoleLayout layout() { return ConsoleBlock.layout(worldPosition, getBlockState()); }
    public AABB getRenderBoundingBox() { return new AABB(worldPosition).inflate(2); }
    public String scope() { return scope; }
    public String preset() { return preset; }
    public UUID identity() { return id; }
    public boolean occupied() { return seat != null && !seat.isRemoved() && seat.isVehicle(); }
    public void configure(ServerPlayer player) {
        configure(PROVIDERS.suggest("border",player, worldPosition), preset);
        player.displayClientMessage(Component.translatable(scope.isEmpty() ? "borderlink.console.first" : "borderlink.console.hint"), true);
    }
    public void configure(String scope, String preset) {
        this.scope = scope;
        this.preset = preset;
        setChanged();
        if (session != null) session = PROVIDERS.open("border",this);
    }
    public void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putUUID("Console", id);
        tag.putLong("Home", worldPosition.asLong());
        tag.putString("Scope", scope);
        tag.putString("Layout", preset);
    }
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.hasUUID("Console") && tag.getLong("Home") == worldPosition.asLong()) {
            id = tag.getUUID("Console");
            scope = tag.getString("Scope");
            String layout = tag.getString("Layout");
            if (layout.matches("[012]{3}")) preset = layout;
        }
    }
    public boolean owns(ServerPlayer player) {
        return seat != null && !seat.isRemoved() && player.getVehicle() == seat && player.level() == level
                && player.distanceToSqr(Vec3.atCenterOf(worldPosition)) < 9 && !isRemoved();
    }
    public void sit(ServerPlayer player) {
        if (player.isPassenger() || player.isSpectator() || !player.isAlive()) return;
        if (!io.github.alexpitcher.borderlink.admin.Authorization.actor(player).any()) {
            player.displayClientMessage(Component.translatable("borderlink.bms.restricted"), true);
            return;
        }
        if (occupied()) {
            player.displayClientMessage(Component.translatable("borderlink.console.occupied"), true);
            return;
        }
        var frame = layout();
        for (var p : ConsoleLayout.Part.values()) {
            if (!level.isLoaded(frame.at(p)) || level.getBlockState(frame.at(p)) != getBlockState().setValue(ConsoleBlock.PART, p)) return;
        }
        release();
        seat = new ConsoleSeat(BorderLinkEntities.SEAT.get(), level);
        seat.anchor(worldPosition);
        Vec3 loc = frame.world(new Vec3(24, 1.28, 29.5));
        seat.setPos(loc.x, loc.y, loc.z);
        if (!level.addFreshEntity(seat) || !player.startRiding(seat, true)) { release(); return; }
        seat.positionRider(player);
        session = PROVIDERS.open("border",this);
    }
    public void release() {
        if (seat != null) seat.discard();
        seat = null;
        session = null;
    }
    public void update(ServerPlayer player) {
        if (owns(player)) session.tick(player);
    }
    public void handle(ServerPlayer player, int mount, String action, UUID target) {
        if (owns(player) && seat.getId() == mount && player.isAlive()) session.handle(player, action, target);
    }
}
