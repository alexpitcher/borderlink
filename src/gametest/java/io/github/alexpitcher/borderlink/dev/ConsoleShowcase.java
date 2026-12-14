package io.github.alexpitcher.borderlink.dev;

import com.mojang.authlib.GameProfile;
import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.block.ConsoleDesk;
import io.github.alexpitcher.borderlink.client.ConsoleClient;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.core.security.SecurityAlarm;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.console.ConsoleSeat;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import io.github.alexpitcher.console.ConsoleLayout;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Scripted real-client acceptance run on a fresh, disposable integrated server (-Pconsole). */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, value = Dist.CLIENT)
public final class ConsoleShowcase {
    private static final BlockPos DESK = new BlockPos(8,-60,12);
    private static final ConsoleLayout LAYOUT = new ConsoleLayout(DESK, Direction.NORTH);
    private static final String CP = "borderlink_example:borealis_to_aurelia";
    private static final BlockPos[] readers = new BlockPos[6];
    private static int ticks, step, wait, frame;
    private static UUID event;
    private static CompletableFuture<Void> work;
    private static boolean launched;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (!Boolean.getBoolean("borderlink.console") || e.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (Boolean.getBoolean("borderlink.console.frames") && step >= 2 && step <= 32 && mc.level != null && mc.level.getGameTime()%2 == 0)
            Screenshot.grab(mc.gameDirectory,"frame_%04d.png".formatted(frame++),mc.getMainRenderTarget(),c -> {});
        if (!launched && mc.screen instanceof TitleScreen && ++ticks > 50) {
            launched = true;
            mc.createWorldOpenFlows().createFreshLevel("bl_console",
                    new LevelSettings("bl_console", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(17L,false,false),
                    reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            wait = 120;
        }
        var server = mc.getSingleplayerServer();
        if (!launched || server == null || mc.player == null || mc.level == null || wait-- > 0) return;
        if (work != null) {
            if (!work.isDone()) return;
            work.join();
            work = null;
        }
        mc.options.hideGui = true;
        wait = 14;
        Init.LOGGER.info("[ConsoleShowcase] step {} camera={}",step,mc.gameRenderer.getMainCamera().getPosition());
        switch (step++) {
            case 0 -> { server(server, () -> prepare(server)); wait = 65; }
            case 1 -> server(server, () -> {
                var level = server.overworld();
                var state = Blocks.CONSOLE.get().defaultBlockState();
                level.setBlockAndUpdate(DESK,state);
                state.getBlock().setPlacedBy(level,DESK,state,operator(server),ItemStack.EMPTY);
                var desk = (ConsoleDesk)level.getBlockEntity(DESK);
                if (desk.scope().isBlank()) throw new IllegalStateException("automatic context missing");
                Init.LOGGER.info("[ConsoleShowcase] context={}",desk.scope());
            });
            case 2 -> {
                shot(mc,"01_standby");
                server(server, () -> {
                    var player = operator(server);
                    player.setShiftKeyDown(true);
                    try { useDesk(server); } finally { player.setShiftKeyDown(false); }
                });
            }
            case 3 -> {
                if (!(mc.screen instanceof io.github.alexpitcher.borderlink.client.ConsoleSetupScreen)) throw new IllegalStateException("setup did not open");
                shot(mc,"01b_settings");
                mc.screen.mouseClicked(mc.screen.width/2.0-110, mc.screen.height/2.0-70,0);
                mc.screen.mouseClicked(mc.screen.width/2.0+70, mc.screen.height/2.0+90,0);
                wait = 12;
            }
            case 4 -> server(server, () -> {
                var level = server.overworld();
                var desk = (ConsoleDesk)level.getBlockEntity(DESK);
                if (!desk.preset().equals("112")) throw new IllegalStateException("configuration menu did not apply");
                Init.LOGGER.info("[ConsoleShowcase] verified left monitor change through settings");
                operator(server).setShiftKeyDown(true);
                try { useDesk(server); } finally { operator(server).setShiftKeyDown(false); }
            });
            case 5 -> {
                mc.screen.mouseClicked(mc.screen.width/2.0-110, mc.screen.height/2.0-70,0);
                mc.screen.mouseClicked(mc.screen.width/2.0-110, mc.screen.height/2.0-70,0);
                mc.screen.mouseClicked(mc.screen.width/2.0+70, mc.screen.height/2.0+90,0);
            }
            case 6 -> server(server, () -> {
                if (!((ConsoleDesk)server.overworld().getBlockEntity(DESK)).preset().equals("012"))
                    throw new IllegalStateException("default preset was not restored");
                useDesk(server);
            });
            case 7 -> {
                if (!(mc.player.getVehicle() instanceof ConsoleSeat)) throw new IllegalStateException("not seated");
                shot(mc,"02_seated");
            }
            case 8 -> server(server, () -> scan(server));
            case 9 -> { shot(mc,"03_alarm"); aim(mc,2); }
            case 10 -> { interact(mc); wait = 3; }
            case 11 -> shot(mc,"04_transition");
            case 12 -> {
                if (mc.screen == null || mc.mouseHandler.isMouseGrabbed()) throw new IllegalStateException("focus did not free cursor");
                shot(mc,"05_focus");
                mc.screen.mouseScrolled(mc.screen.width*.5,mc.screen.height*.5,-1);
            }
            case 13 -> { mc.screen.onClose(); wait = 10; }
            case 14 -> { aim(mc,3); interact(mc); }
            case 15 -> { shot(mc,"06_muted"); aim(mc,4); interact(mc); }
            case 16 -> {
                shot(mc,"07_ack");
                server(server, () -> {
                    if (!BorderLinkData.get(server).ledger().acknowledged(event)) throw new IllegalStateException("physical ACK failed");
                    Init.LOGGER.info("[ConsoleShowcase] ACK persisted {}",event);
                });
                aim(mc,2);
            }
            case 17 -> interact(mc);
            case 18 -> click(mc,.32,.71);
            case 19 -> { shot(mc,"08_confirm"); click(mc,.66,.77); }
            case 20 -> { checkMode(server,BmsState.Ops.CLOSED); shot(mc,"09_closed"); }
            case 21 -> click(mc,.32,.79);
            case 22 -> { checkMode(server,BmsState.Ops.NORMAL); shot(mc,"10_reopened"); }
            case 23 -> click(mc,.66,.71);
            case 24 -> click(mc,.66,.77);
            case 25 -> { checkMode(server,BmsState.Ops.MAINTENANCE); shot(mc,"11_maintenance"); }
            case 26 -> click(mc,.32,.79);
            case 27 -> click(mc,.66,.77);
            case 28 -> { shot(mc,"12_reset_confirm"); click(mc,.66,.77); }
            case 29 -> {
                server(server, () -> {
                    if (BorderLinkData.get(server).territory().audit().all().stream().noneMatch(r -> r.summary().contains("safe reset")))
                        throw new IllegalStateException("no safe reset recorded");
                    Init.LOGGER.info("[ConsoleShowcase] safe reset audited");
                });
                mc.screen.onClose();
            }
            case 30 -> {
                if (!(mc.player.getVehicle() instanceof ConsoleSeat) || !mc.mouseHandler.isMouseGrabbed()) throw new IllegalStateException("focus exit failed");
                server(server, () -> operator(server).stopRiding());
            }
            case 31 -> {
                if (mc.player.isPassenger()) throw new IllegalStateException("dismount failed");
                Init.LOGGER.info("[ConsoleShowcase] complete: returned to free look");
                mc.stop();
            }
        }
    }

    private static void server(MinecraftServer server, Runnable r) { work = CompletableFuture.runAsync(r,server); }
    private static void useDesk(MinecraftServer server) {
        var level = server.overworld();
        var chair = LAYOUT.at(ConsoleLayout.Part.CH);
        var hit = new BlockHitResult(Vec3.atCenterOf(chair), Direction.UP,chair,false);
        level.getBlockState(chair).use(level,operator(server),InteractionHand.MAIN_HAND,hit);
    }
    private static ServerPlayer operator(MinecraftServer server) { return server.getPlayerList().getPlayers().get(0); }
    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory,"console_"+name+".png",mc.getMainRenderTarget(), c -> Init.LOGGER.info("[ConsoleShowcase] {}", c.getString()));
    }
    private static void aim(Minecraft mc, int target) {
        Vec3 d = LAYOUT.world(ConsoleLayout.SURFACES.get(target).point(.5,.5)).subtract(mc.player.getEyePosition());
        mc.player.setYRot((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
        mc.player.setXRot((float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
    }
    private static void interact(Minecraft mc) {
        if (!ConsoleClient.interact()) throw new IllegalStateException("missed surface at step "+step);
    }
    private static void click(Minecraft mc, double x, double y) {
        if (!mc.screen.mouseClicked(mc.screen.width*x,mc.screen.height*y,0)) throw new IllegalStateException("missed control at step "+step);
    }
    private static BlockEntityGateReader reader(MinecraftServer server) { return (BlockEntityGateReader)server.overworld().getBlockEntity(readers[4]); }
    private static void checkMode(MinecraftServer server, BmsState.Ops expected) {
        server(server, () -> {
            var mode = BorderLinkData.get(server).bms().opsOf(reader(server).equipmentId());
            if (mode != expected) throw new IllegalStateException("expected "+expected+", got "+mode);
            Init.LOGGER.info("[ConsoleShowcase] verified gate 05 {}",mode);
        });
    }
    private static void scan(MinecraftServer server) {
        var level = server.overworld();
        var data = BorderLinkData.get(server);
        var passenger = new ServerPlayer(server,level,new GameProfile(UUID.randomUUID(),"Mira"));
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        passenger.connection = new ServerGamePacketListenerImpl(server,connection,passenger);
        passenger.moveTo(Vec3.atBottomCenterOf(readers[4].south()));
        var country = data.definitions().country("borderlink_example:borealis").orElseThrow();
        var passport = Issuance.admin(data.passports(),country,UUID.randomUUID(),"Ari",level.getGameTime(),UUID.randomUUID()).passport();
        passenger.getInventory().add(ItemPassport.create(passport.id(),country.displayName(),passport.serial(),passport.holderName()));
        reader(server).tap(passenger);
        event = data.ledger().query(Scope.ALL, EventQuery.all(0,1)).rows().stream()
                .filter(r -> SecurityAlarm.incidentKind(r).orElse(null) == SecurityAlarm.Kind.HOLDER_MISMATCH)
                .findFirst().orElseThrow().id();
        Init.LOGGER.info("[ConsoleShowcase] actual gate 05 holder mismatch {}",event);
    }
    private static void prepare(MinecraftServer server) {
        var level = server.overworld();
        level.setDayTime(6000);
        BorderLinkData.get(server).setDefinitions(ExampleData.load().definitions());
        operator(server).connection.teleport(10.5,-60,16.5,148,17);
        for (int x=-12;x<30;x++) for (int z=-8;z<22;z++)
            level.setBlockAndUpdate(new BlockPos(x,-61,z),net.minecraft.world.level.block.Blocks.POLISHED_ANDESITE.defaultBlockState());
        for (int i=0;i<6;i++) {
            var built = CheckpointPrefab.place(level,new BlockPos(-6+5*i,-60,4),Direction.NORTH,
                    new CheckpointPlan.Spec(CheckpointPlan.Variant.STANDARD,CheckpointPlan.Layout.LEGACY,2,false,false),null);
            if (!built.placed()) throw new IllegalStateException("gate "+i+" placement: "+built.survey().issues());
            readers[i] = built.reader();
            var reader = (BlockEntityGateReader)level.getBlockEntity(readers[i]);
            reader.bind(CP);
            reader.setLaneLabel("0"+(i+1));
        }
    }
}
