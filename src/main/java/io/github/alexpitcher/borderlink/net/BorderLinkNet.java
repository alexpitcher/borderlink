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

    private static final String PROTOCOL = "3";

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
    }

    public static void send(ServerPlayer player, ImmMessage message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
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
}
