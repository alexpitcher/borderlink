package io.github.alexpitcher.borderlink.net;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.DashboardSessions;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * The dashboard's network channel. Three messages: the server tells a client to open/update/close the dashboard, and the
 * client sends {@link Request}s. The client is never trusted: every request is re-authorised on the server (see
 * {@link DashboardSessions}) and a malformed packet disconnects nobody, it is simply dropped and logged.
 */
public final class BorderLinkNet {

    private static final String PROTOCOL = "16";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(Init.MOD_ID, "main"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    private static boolean registered;

    private BorderLinkNet() {}

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        CHANNEL.registerMessage(0, DashboardMessage.class, DashboardMessage::write, DashboardMessage::read, BorderLinkNet::onDashboard,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, RequestMessage.class, RequestMessage::write, RequestMessage::read, BorderLinkNet::onRequest,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, BmsRequestMessage.class, BmsRequestMessage::write, BmsRequestMessage::read, BorderLinkNet::onBmsRequest,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(3, BmsMessage.class, BmsMessage::write, BmsMessage::read, BorderLinkNet::onBms,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, ImmRequestMessage.class, ImmRequestMessage::write, ImmRequestMessage::read, BorderLinkNet::onImmRequest,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(5, ImmMessage.class, ImmMessage::write, ImmMessage::read, BorderLinkNet::onImm,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(6, TileRequestMessage.class, TileRequestMessage::write, TileRequestMessage::read, BorderLinkNet::onTileRequest,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(7, TileMessage.class, TileMessage::write, TileMessage::read, BorderLinkNet::onTile,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(8, PassRequestMessage.class, PassRequestMessage::write, PassRequestMessage::read, BorderLinkNet::onPassRequest,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(9, PassMessage.class, PassMessage::write, PassMessage::read, BorderLinkNet::onPass,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(10, WelcomeMessage.class, WelcomeMessage::write, WelcomeMessage::read, BorderLinkNet::onWelcome,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(11, BuilderRequestMessage.class, BuilderRequestMessage::write, BuilderRequestMessage::read, BorderLinkNet::onBuilderRequest,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(12, SecurityRequestMessage.class, SecurityRequestMessage::write, SecurityRequestMessage::read, BorderLinkNet::onSecurityRequest,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(13, SecurityMessage.class, SecurityMessage::write, SecurityMessage::read, BorderLinkNet::onSecurity,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(14, ConsoleAction.class, ConsoleAction::write, ConsoleAction::read, BorderLinkNet::onConsoleAction,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(15, ConsoleView.class, ConsoleView::write, ConsoleView::read, BorderLinkNet::onConsoleView,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(16, ConsoleSetup.class, ConsoleSetup::write, ConsoleSetup::read, BorderLinkNet::onConsoleSetup,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(17, TimetableRequestMessage.class, TimetableRequestMessage::write, TimetableRequestMessage::read, BorderLinkNet::onTimetableRequest,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(18, TimetableMessage.class, TimetableMessage::write, TimetableMessage::read, BorderLinkNet::onTimetable,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(19, CancelSyncMessage.class, CancelSyncMessage::write, CancelSyncMessage::read, BorderLinkNet::onCancelSync,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(20, BoardMessages.Open.class, BoardMessages.Open::write, BoardMessages.Open::read, BoardMessages::onOpen,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(21, BoardMessages.Save.class, BoardMessages.Save::write, BoardMessages.Save::read, BoardMessages::onSave,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(22, BoardMessages.Speak.class, BoardMessages.Speak::write, BoardMessages.Speak::read, BoardMessages::onSpeak,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public record ConsoleAction(int mount, String action, java.util.UUID target) {
        void write(FriendlyByteBuf b) { b.writeVarInt(mount); b.writeUtf(action, 24); b.writeUUID(target); }
        static ConsoleAction read(FriendlyByteBuf b) { return new ConsoleAction(b.readVarInt(), b.readUtf(24), b.readUUID()); }
    }

    public record ConsoleView(int mount, net.minecraft.nbt.CompoundTag body) {
        void write(FriendlyByteBuf b) { b.writeVarInt(mount); b.writeNbt(body); }
        static ConsoleView read(FriendlyByteBuf b) { return new ConsoleView(b.readVarInt(), b.readNbt()); }
    }

    public record ConsoleSetup(net.minecraft.core.BlockPos pos, java.util.UUID instance, String layout, String scope) {
        void write(FriendlyByteBuf b) { b.writeBlockPos(pos); b.writeUUID(instance); b.writeUtf(layout,3); b.writeUtf(scope,4096); }
        static ConsoleSetup read(FriendlyByteBuf b) { return new ConsoleSetup(b.readBlockPos(),b.readUUID(),b.readUtf(3),b.readUtf(4096)); }
    }

    private static void onConsoleSetup(ConsoleSetup message, Supplier<NetworkEvent.Context> ctx) {
        var player = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (player != null) io.github.alexpitcher.borderlink.admin.ConsoleSettings.save(player,message);
        });
        ctx.get().setPacketHandled(true);
    }

    private static void onConsoleAction(ConsoleAction action, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (player != null && player.getVehicle() instanceof io.github.alexpitcher.console.ConsoleSeat mount
                    && player.level().isLoaded(mount.anchor())
                    && player.level().getBlockEntity(mount.anchor()) instanceof io.github.alexpitcher.borderlink.block.ConsoleDesk desk)
                desk.handle(player, action.mount(), action.action(), action.target());
        });
        ctx.get().setPacketHandled(true);
    }

    private static void onConsoleView(ConsoleView view, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> io.github.alexpitcher.borderlink.client.ConsoleClient.receive(view)));
        ctx.get().setPacketHandled(true);
    }

    /** Client to server: one button of an open security device screen. The server believes only which device and which operation; everything is re-checked (see SecuritySessions). */
    public record SecurityRequestMessage(net.minecraft.core.BlockPos pos, String op, net.minecraft.nbt.CompoundTag args) {
        public void write(FriendlyByteBuf b) { b.writeBlockPos(pos); b.writeUtf(op, 24); b.writeNbt(args); }

        public static SecurityRequestMessage read(FriendlyByteBuf b) {
            var p = b.readBlockPos();
            String op = b.readUtf(24);
            var t = b.readNbt();
            return new SecurityRequestMessage(p, op, t == null ? new net.minecraft.nbt.CompoundTag() : t);
        }
    }

    /** Server to client: the view of one security device (the binding's names, status and the targets this player may choose), or "close". It never carries passenger or document details. */
    public record SecurityMessage(String kind, net.minecraft.nbt.CompoundTag body) {
        public void write(FriendlyByteBuf b) { b.writeUtf(kind, 8); b.writeNbt(body); }

        public static SecurityMessage read(FriendlyByteBuf b) {
            String k = b.readUtf(8);
            var t = b.readNbt();
            return new SecurityMessage(k, t == null ? new net.minecraft.nbt.CompoundTag() : t);
        }
    }

    public static void send(ServerPlayer player, SecurityMessage message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    private static void onSecurity(SecurityMessage m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.alexpitcher.borderlink.client.security.SecurityClient.receive(m)));
        ctx.get().setPacketHandled(true);
    }

    private static void onSecurityRequest(SecurityRequestMessage m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (sender != null) io.github.alexpitcher.borderlink.admin.SecuritySessions.handle(sender, m.pos(), m.op(), m.args());
        });
        ctx.get().setPacketHandled(true);
    }

    /** Client to server: one change to the held checkpoint builder's lane. The server re-reads the held item and believes nothing else. */
    public record BuilderRequestMessage(String op) {
        public void write(FriendlyByteBuf b) { b.writeUtf(op, 16); }

        public static BuilderRequestMessage read(FriendlyByteBuf b) { return new BuilderRequestMessage(b.readUtf(16)); }
    }

    private static void onBuilderRequest(BuilderRequestMessage m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (sender != null) io.github.alexpitcher.borderlink.admin.PrefabService.configure(sender, m.op());
        });
        ctx.get().setPacketHandled(true);
    }

    public static void send(ServerPlayer player, PassMessage message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    private static void onPass(PassMessage m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.alexpitcher.borderlink.client.pass.PassClient.receive(m)));
        ctx.get().setPacketHandled(true);
    }

    private static void onPassRequest(PassRequestMessage m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (sender != null) io.github.alexpitcher.borderlink.admin.PassengerSessions.handle(sender, m.op(), m.args());
        });
        ctx.get().setPacketHandled(true);
    }

    public static void send(ServerPlayer player, ImmMessage message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void send(ServerPlayer player, TimetableMessage message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void send(ServerPlayer player, CancelSyncMessage message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    private static void onCancelSync(CancelSyncMessage m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.alexpitcher.borderlink.client.timetable.CancelBridge.receive(m)));
        ctx.get().setPacketHandled(true);
    }

    private static void onTimetable(TimetableMessage m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.alexpitcher.borderlink.client.timetable.TimetableClient.receive(m)));
        ctx.get().setPacketHandled(true);
    }

    private static void onTimetableRequest(TimetableRequestMessage m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (sender == null) return;
            if (m.op().equals("open")) io.github.alexpitcher.borderlink.admin.TimetableSessions.open(sender, m.args());
            else io.github.alexpitcher.borderlink.admin.TimetableSessions.handle(sender, m.op(), m.args());
        });
        ctx.get().setPacketHandled(true);
    }

    private static void onImm(ImmMessage m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.alexpitcher.borderlink.client.imm.ImmClient.receive(m)));
        ctx.get().setPacketHandled(true);
    }

    private static void onImmRequest(ImmRequestMessage m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (sender == null) return;
            if (m.op().equals("open_admin")) io.github.alexpitcher.borderlink.admin.ImmSessions.openAdmin(sender, m.args().getString("country"));
            else io.github.alexpitcher.borderlink.admin.ImmSessions.handle(sender, m.op(), m.args());
        });
        ctx.get().setPacketHandled(true);
    }

    /** Client to server: one Border Management System request. */
    public record BmsRequestMessage(io.github.alexpitcher.borderlink.core.bms.BmsRequest request) {
        public void write(FriendlyByteBuf b) { BmsCodec.writeRequest(b, request); }

        public static BmsRequestMessage read(FriendlyByteBuf b) { return new BmsRequestMessage(BmsCodec.readRequest(b)); }
    }

    public static void send(ServerPlayer player, BmsMessage message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    private static void onBms(BmsMessage m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.alexpitcher.borderlink.client.bms.BmsClient.receive(m)));
        ctx.get().setPacketHandled(true);
    }

    private static void onBmsRequest(BmsRequestMessage m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (sender != null) io.github.alexpitcher.borderlink.admin.BmsSessions.handle(sender, m.request());
        });
        ctx.get().setPacketHandled(true);
    }

    /** Client to server: one request. */
    public record RequestMessage(Request request) {
        public void write(FriendlyByteBuf b) { DashboardCodec.writeRequest(b, request); }

        public static RequestMessage read(FriendlyByteBuf b) { return new RequestMessage(DashboardCodec.readRequest(b)); }
    }

    public static void send(ServerPlayer player, DashboardMessage message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    private static void onDashboard(DashboardMessage m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.alexpitcher.borderlink.client.dashboard.DashboardClient.receive(m)));
        ctx.get().setPacketHandled(true);
    }

    private static void onRequest(RequestMessage m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (sender != null) DashboardSessions.handle(sender, m.request());
        });
        ctx.get().setPacketHandled(true);
    }

    /** Client to server: one distant railway tile, by grid cell (the server decides the radius). */
    public record TileRequestMessage(int cx, int cz) {
        public void write(FriendlyByteBuf b) { b.writeVarInt(cx); b.writeVarInt(cz); }

        public static TileRequestMessage read(FriendlyByteBuf b) { return new TileRequestMessage(b.readVarInt(), b.readVarInt()); }
    }

    /** Server to client: the answer for one cell. {@code status} 0 = ok (tile follows), otherwise a reason (see TileService). */
    public record TileMessage(int cx, int cz, int status, String dimension, TileCodec.Tile tile) {
        public void write(FriendlyByteBuf b) {
            b.writeVarInt(cx); b.writeVarInt(cz); b.writeByte(status); b.writeUtf(dimension, 128);
            if (status == 0) TileCodec.write(b, tile.map());
        }

        public static TileMessage read(FriendlyByteBuf b) {
            int cx = b.readVarInt(), cz = b.readVarInt(), status = b.readByte();
            String dim = b.readUtf(128);
            return new TileMessage(cx, cz, status, dim, status == 0 ? TileCodec.read(b, dim) : null);
        }
    }

    public static void send(ServerPlayer player, TileMessage message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    private static void onTile(TileMessage m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.alexpitcher.borderlink.client.dashboard.layer.DistantTiles.receive(m)));
        ctx.get().setPacketHandled(true);
    }

    private static void onTileRequest(TileRequestMessage m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (sender != null) io.github.alexpitcher.borderlink.admin.TileService.handle(sender, m.cx(), m.cz());
        });
        ctx.get().setPacketHandled(true);
    }

    /** Server to one client: show the national arrival welcome for the country just entered. Carries only presentation (name, languages), no identity. */
    public record WelcomeMessage(io.github.alexpitcher.borderlink.core.model.Look look) {
        public void write(FriendlyByteBuf b) { b.writeNbt(io.github.alexpitcher.borderlink.block.LookNbt.write(look)); }

        public static WelcomeMessage read(FriendlyByteBuf b) {
            var tag = b.readNbt();
            return new WelcomeMessage(tag == null ? null : io.github.alexpitcher.borderlink.block.LookNbt.read(tag));
        }
    }

    public static void send(ServerPlayer player, WelcomeMessage message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    private static void onWelcome(WelcomeMessage m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.alexpitcher.borderlink.client.WelcomeClient.show(m.look())));
        ctx.get().setPacketHandled(true);
    }
}
