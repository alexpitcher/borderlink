package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.ConsoleDesk;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.*;

@Mod.EventBusSubscriber(modid = Init.MOD_ID)
public final class ConsoleSettings {
    private record Edit(String dimension, BlockPos pos, UUID desk, String oldScope, String oldLayout, long expires) {}
    private static final Map<UUID, Edit> edits = new HashMap<>();
    private ConsoleSettings() {}

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) { edits.remove(e.getEntity().getUUID()); }

    private static String dimensionOf(ConsoleDesk desk) {
        return desk.getLevel() instanceof net.minecraft.server.level.ServerLevel sl ? EquipmentSync.dimensionOf(sl) : "";
    }

    private static boolean mayEdit(ServerPlayer player, ConsoleDesk desk, BorderLinkData data, Scope access) {
        String dim = dimensionOf(desk);
        return player.isAlive() && !player.isSpectator() && player.level() == desk.getLevel()
                && player.distanceToSqr(Vec3.atCenterOf(desk.getBlockPos())) <= 64
                && (!desk.occupied() || desk.owns(player)) && access.any()
                && (access.global() || desk.scope().isEmpty() || ConsoleService.valid(data, access, dim, desk.scope()));
    }

    public static void open(ServerPlayer player, ConsoleDesk desk) {
        var data = BorderLinkData.get(player.server);
        var access = BmsService.scopeOf(Authorization.actor(player));
        if (!mayEdit(player,desk,data,access)) {
            player.displayClientMessage(Component.translatable("borderlink.bms.restricted"),true);
            return;
        }
        String dim = EquipmentSync.dimensionOf(player.serverLevel());
        Scope netAccess = NetworkScope.scopeInDimension(data, access, dim);
        Map<String,String> options = new LinkedHashMap<>();
        data.definitions().checkpoints().values().stream()
                .filter(c -> NetworkScope.checkpointInDimension(data, dim, c) && netAccess.allowsCountry(c.authorityCountryId()))
                .forEach(c -> options.put("checkpoint:"+c.id(), c.displayName()));
        data.territory().facilities().all().stream()
                .filter(f -> f.dimension().equals(dim) && netAccess.allowsCountry(f.country()))
                .forEach(f -> options.put("facility:"+f.id(),f.name()));
        data.definitions().countries().values().stream()
                .filter(c -> NetworkScope.inDimension(data, dim, c.id()) && netAccess.allowsCountry(c.id()))
                .forEach(c -> options.put("country:"+c.id(),c.displayName()));
        if (access.global()) options.put("global","");
        for (var e : data.territory().equipment().all()) {
            if (!e.dimension().equals(dim)) continue;
            var gate = BmsService.gateInfo(data,e,netAccess);
            if (gate != null) options.put("gate:"+e.id(),data.definitions().checkpoint(gate.checkpointId())
                    .map(c -> c.displayName()).orElse(gate.checkpointId())+"  ("+e.x()+", "+e.y()+", "+e.z()+")");
        }
        var t = new CompoundTag();
        t.putLong("pos",desk.getBlockPos().asLong());
        t.putUUID("desk",desk.identity());
        t.putString("scope",desk.scope());
        t.putString("layout",desk.preset());
        var list = new ListTag();
        options.entrySet().stream().sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER)).limit(256).forEach(entry -> {
            CompoundTag option = new CompoundTag();
            option.putString("key",entry.getKey());
            option.putString("name",entry.getValue());
            list.add(option);
        });
        t.put("options",list);
        t.putBoolean("limited",options.size()>256);
        edits.put(player.getUUID(),new Edit(EquipmentSync.dimensionOf(player.serverLevel()),desk.getBlockPos(),desk.identity(),
                desk.scope(),desk.preset(),player.level().getGameTime()+2400));
        BorderLinkNet.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),new BorderLinkNet.ConsoleView(-1,t));
    }

    public static void save(ServerPlayer player, BorderLinkNet.ConsoleSetup request) {
        var edit = edits.remove(player.getUUID());
        var data = BorderLinkData.get(player.server);
        var access = BmsService.scopeOf(Authorization.actor(player));
        if (edit == null || edit.expires() < player.level().getGameTime() || !edit.pos().equals(request.pos())
                || !edit.dimension().equals(EquipmentSync.dimensionOf(player.serverLevel())) || !edit.desk().equals(request.instance())
                || !player.level().isLoaded(edit.pos()) || !(player.level().getBlockEntity(edit.pos()) instanceof ConsoleDesk desk)
                || !desk.identity().equals(edit.desk()) || !desk.scope().equals(edit.oldScope()) || !desk.preset().equals(edit.oldLayout())
                || !mayEdit(player,desk,data,access) || !request.layout().matches("[012]{3}")
                || !ConsoleService.valid(data,access,edit.dimension(),request.scope())) {
            player.displayClientMessage(Component.translatable("borderlink.console.expired"),true);
            return;
        }
        desk.configure(request.scope(),request.layout());
        data.territory().audit().add(System.currentTimeMillis(),player.getUUID(),player.getGameProfile().getName(),
                "Configured console "+desk.identity()+": "+request.scope()+" / "+request.layout(),List.of());
        player.displayClientMessage(Component.translatable("borderlink.console.saved"),true);
    }
}
