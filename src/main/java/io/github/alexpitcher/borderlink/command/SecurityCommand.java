package io.github.alexpitcher.borderlink.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.admin.SecurityAlarms;
import io.github.alexpitcher.borderlink.admin.SecurityDevices;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockEntitySecurityDevice;
import io.github.alexpitcher.borderlink.core.security.DeviceBinding;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Local setup and controls of the security lights and sounders (#65). Supplementary to the authorised equipment screens: every action re-checks, on the
 * server, that the acting player administers the country whose authority runs what the device is bound to, and every change is audited. Silence and reset
 * only change this lane's or checkpoint's transient physical output: they never touch the ledger, a passport decision or any acknowledgement held elsewhere.
 */
final class SecurityCommand {

    private SecurityCommand() {}

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        var sec = Commands.literal("security");
        sec.then(Commands.literal("bind").then(Commands.argument("device", BlockPosArgument.blockPos())
                .then(Commands.literal("lane").then(Commands.argument("reader", BlockPosArgument.blockPos()).executes(c -> bindLane(c))))
                .then(Commands.literal("checkpoint").then(Commands.argument("id", StringArgumentType.string())
                        .suggests((c, b) -> {
                            var d = BorderLinkData.get(c.getSource().getServer());
                            String dim = EquipmentSync.dimensionOf(c.getSource().getLevel());
                            return SharedSuggestionProvider.suggest(d.definitions().checkpoints().values().stream()
                                    .filter(cp -> io.github.alexpitcher.borderlink.admin.NetworkScope.checkpointInDimension(d, dim, cp))
                                    .map(io.github.alexpitcher.borderlink.core.model.Checkpoint::id), b);
                        })
                        .executes(c -> bindCheckpoint(c))))
                .then(Commands.literal("clear").executes(c -> clear(c)))));
        sec.then(Commands.literal("status").then(Commands.argument("device", BlockPosArgument.blockPos()).executes(c -> status(c))));
        sec.then(Commands.literal("test").then(Commands.argument("device", BlockPosArgument.blockPos()).executes(c -> control(c, "test"))));
        sec.then(Commands.literal("silence").then(Commands.argument("device", BlockPosArgument.blockPos()).executes(c -> control(c, "silence"))));
        sec.then(Commands.literal("reset").then(Commands.argument("device", BlockPosArgument.blockPos()).executes(c -> control(c, "reset"))));
        return sec;
    }

    private static BlockEntitySecurityDevice device(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        BlockPos p = BlockPosArgument.getLoadedBlockPos(c, "device");
        return c.getSource().getLevel().getBlockEntity(p) instanceof BlockEntitySecurityDevice d ? d : null;
    }

    private static int fail(CommandContext<CommandSourceStack> c, String key, Object... args) {
        c.getSource().sendFailure(Component.translatable(key, args));
        return 0;
    }

    private static int ok(CommandContext<CommandSourceStack> c, String key, Object... args) {
        c.getSource().sendSuccess(() -> Component.translatable(key, args), false);
        return 1;
    }

    private static int apply(CommandContext<CommandSourceStack> c, BlockEntitySecurityDevice d, DeviceBinding wanted) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ServerLevel level = c.getSource().getLevel();
        var r = SecurityDevices.bind(BorderLinkData.get(c.getSource().getServer()), Authorization.actor(player), EquipmentSync.dimensionOf(level), d.binding(), wanted, System.currentTimeMillis());
        if (!r.ok()) return fail(c, r.key(), r.args().toArray());
        d.setBinding(wanted);
        BorderLinkData.flush(c.getSource().getServer());
        return ok(c, r.key(), r.args().toArray());
    }

    private static int bindLane(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var d = device(c);
        if (d == null) return fail(c, "borderlink.security.err.not_a_device");
        BlockPos rp = BlockPosArgument.getLoadedBlockPos(c, "reader");
        if (!(c.getSource().getLevel().getBlockEntity(rp) instanceof BlockEntityGateReader reader) || reader.equipmentId() == null) return fail(c, "borderlink.security.err.not_a_reader");
        return apply(c, d, DeviceBinding.lane(reader.equipmentId()));
    }

    private static int bindCheckpoint(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var d = device(c);
        if (d == null) return fail(c, "borderlink.security.err.not_a_device");
        return apply(c, d, DeviceBinding.checkpoint(StringArgumentType.getString(c, "id")));
    }

    private static int clear(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var d = device(c);
        if (d == null) return fail(c, "borderlink.security.err.not_a_device");
        return apply(c, d, DeviceBinding.NONE);
    }

    private static int status(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var d = device(c);
        if (d == null) return fail(c, "borderlink.security.err.not_a_device");
        BorderLinkData data = BorderLinkData.get(c.getSource().getServer());
        d.revalidate();
        var s = SecurityDevices.status(data, EquipmentSync.dimensionOf(c.getSource().getLevel()), d.binding());
        return ok(c, "borderlink.security.device.info", Component.translatable(d.getBlockState().getBlock().getDescriptionId()),
                d.binding().bound() ? SecurityDevices.describe(data, d.binding()) : Component.translatable("borderlink.security.unbound").getString(),
                Component.translatable(s.translationKey()));
    }

    private static int control(CommandContext<CommandSourceStack> c, String what) throws CommandSyntaxException {
        var d = device(c);
        if (d == null) return fail(c, "borderlink.security.err.not_a_device");
        ServerPlayer player = c.getSource().getPlayerOrException();
        BorderLinkData data = BorderLinkData.get(c.getSource().getServer());
        if (!SecurityDevices.mayControl(data, Authorization.actor(player), d.binding())) return fail(c, "borderlink.security.err.denied");
        long now = c.getSource().getLevel().getGameTime();
        var b = d.binding();
        switch (what) {
            case "test" -> d.startTest(now);   // this device only, bounded, and no incident, ledger event or notification
            case "silence" -> {
                if (b.kind() == DeviceBinding.Kind.LANE && b.laneId() != null) SecurityAlarms.board().silenceLane(b.laneId(), now);
                else if (b.kind() == DeviceBinding.Kind.CHECKPOINT) SecurityAlarms.board().silenceCheckpoint(b.targetId(), now);
            }
            default -> {
                d.cancelTest();
                if (b.kind() == DeviceBinding.Kind.LANE && b.laneId() != null) SecurityAlarms.board().resetLane(b.laneId());
                else if (b.kind() == DeviceBinding.Kind.CHECKPOINT) SecurityAlarms.board().resetCheckpoint(b.targetId());
            }
        }
        SecurityDevices.auditControl(data, Authorization.actor(player), System.currentTimeMillis(), "security device " + what, b);
        BorderLinkData.flush(c.getSource().getServer());
        return ok(c, "borderlink.security.ok." + (what.equals("test") ? "test_started" : what.equals("silence") ? "silenced" : "reset"));
    }
}
