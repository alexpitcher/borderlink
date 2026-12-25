package io.github.alexpitcher.borderlink.net;

import io.github.alexpitcher.borderlink.block.BlockEntityStationBoard;
import io.github.alexpitcher.borderlink.core.board.BoardSpeech;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

/** The station boards' three messages: open the settings, save them (checked again here), and speak. */
public final class BoardMessages {

    /** How far a board is heard, in blocks. */
    public static final int EARSHOT = 40;

    private BoardMessages() {}

    /** Server to client: this board's settings and its station's platforms. */
    public record Open(BlockPos pos, CompoundTag body) {
        public void write(FriendlyByteBuf b) { b.writeBlockPos(pos); b.writeNbt(body); }
        public static Open read(FriendlyByteBuf b) { return new Open(b.readBlockPos(), tag(b)); }
    }

    /** Client to server: an installer's choices for one board. */
    public record Save(BlockPos pos, CompoundTag body) {
        public void write(FriendlyByteBuf b) { b.writeBlockPos(pos); b.writeNbt(body); }
        public static Save read(FriendlyByteBuf b) { return new Save(b.readBlockPos(), tag(b)); }
    }

    /** Server to client: one announcement, spoken at the board. */
    public record Speak(double x, double y, double z, int volume, BoardSpeech.Line line) {
        public void write(FriendlyByteBuf b) {
            b.writeDouble(x); b.writeDouble(y); b.writeDouble(z);
            b.writeVarInt(volume);
            b.writeEnum(line.kind()); b.writeUtf(line.language(), 8); b.writeUtf(line.platform(), 128); b.writeUtf(line.place(), 128);
            b.writeBoolean(line.from()); b.writeLong(line.scheduled()); b.writeVarInt(line.lateMinutes());
        }
        public static Speak read(FriendlyByteBuf b) {
            return new Speak(b.readDouble(), b.readDouble(), b.readDouble(), b.readVarInt(),
                    new BoardSpeech.Line(b.readEnum(BoardSpeech.Kind.class), b.readUtf(8), b.readUtf(128), b.readUtf(128), b.readBoolean(), b.readLong(), b.readVarInt()));
        }
    }

    private static CompoundTag tag(FriendlyByteBuf b) { CompoundTag t = b.readNbt(); return t == null ? new CompoundTag() : t; }

    public static void open(ServerPlayer player, BlockPos pos, CompoundTag body) { BorderLinkNet.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Open(pos, body)); }

    public static void speak(ServerLevel level, BlockEntityStationBoard board, BoardSpeech.Line line) {
        var c = board.centre();
        BorderLinkNet.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(c.x, c.y, c.z, EARSHOT, level.dimension())),
                new Speak(c.x, c.y, c.z, board.speech().volume(), line));
    }

    static void onOpen(Open m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.alexpitcher.borderlink.client.board.BoardSettingsScreen.open(m)));
        ctx.get().setPacketHandled(true);
    }

    static void onSpeak(Speak m, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.alexpitcher.borderlink.client.board.BoardVoice.speak(m)));
        ctx.get().setPacketHandled(true);
    }

    static void onSave(Save m, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        ctx.get().enqueueWork(() -> { if (player != null) save(player, m); });
        ctx.get().setPacketHandled(true);
    }

    /** Only a player who may build here, close to a loaded board. Returns whether it was accepted. */
    public static boolean save(ServerPlayer player, Save m) {
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(m.pos()) || !player.mayBuild() || player.distanceToSqr(m.pos().getCenter()) > 16 * 16 || !level.mayInteract(player, m.pos())) return false;
        if (!(level.getBlockEntity(m.pos()) instanceof BlockEntityStationBoard board)) return false;
        board.applySettings(m.body());
        return true;
    }
}
