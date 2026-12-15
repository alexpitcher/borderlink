package io.github.alexpitcher.borderlink.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.CrossingRecord;
import io.github.alexpitcher.borderlink.core.model.Definitions;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.data.ExampleData;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Operator tooling (permission level 2). Everything here is server-side and edits the same authoritative data the
 * gates read. These are the prototype's setup path; the in-game dashboard (issue #4 / the territory work) will
 * replace routine use of them.
 */
public final class BorderLinkCommand {

    private static String sourceDimension(CommandContext<CommandSourceStack> c) {
        return io.github.alexpitcher.borderlink.admin.EquipmentSync.dimensionOf(c.getSource().getLevel());
    }

    private static final SuggestionProvider<CommandSourceStack> COUNTRIES = (c, b) -> {
        var d = BorderLinkData.get(c.getSource().getServer());
        String dim = sourceDimension(c);
        return SharedSuggestionProvider.suggest(io.github.alexpitcher.borderlink.admin.NetworkScope.countriesIn(d, dim), b);
    };
    private static final SuggestionProvider<CommandSourceStack> CHECKPOINTS = (c, b) -> {
        var d = BorderLinkData.get(c.getSource().getServer());
        String dim = sourceDimension(c);
        return SharedSuggestionProvider.suggest(d.definitions().checkpoints().values().stream()
                .filter(cp -> io.github.alexpitcher.borderlink.admin.NetworkScope.checkpointInDimension(d, dim, cp))
                .map(io.github.alexpitcher.borderlink.core.model.Checkpoint::id), b);
    };

    private BorderLinkCommand() {}

    private static BorderLinkData data(CommandContext<CommandSourceStack> c) {
        return BorderLinkData.get(c.getSource().getServer());
    }

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("borderlink").requires(s -> s.hasPermission(2));

        root.then(Commands.literal("example").then(Commands.literal("import").executes(BorderLinkCommand::importExample)));
        root.then(Commands.literal("country").then(Commands.literal("list").executes(c -> {
            BorderLinkData data = data(c);
            String dim = sourceDimension(c);
            var list = data.definitions().countries().values().stream()
                    .filter(k -> io.github.alexpitcher.borderlink.admin.NetworkScope.inDimension(data, dim, k.id())).toList();
            list.forEach(k -> reply(c, k.id() + " — " + k.displayName() + " [" + k.code() + "] entry=" + k.entry().mode()));
            reply(c, list.size() + " countries in " + dim);
            return list.size();
        })));
        root.then(Commands.literal("checkpoint").then(Commands.literal("list").executes(c -> {
            BorderLinkData data = data(c);
            String dim = sourceDimension(c);
            var list = data.definitions().checkpoints().values().stream()
                    .filter(k -> io.github.alexpitcher.borderlink.admin.NetworkScope.checkpointInDimension(data, dim, k)).toList();
            list.forEach(k -> reply(c, k.id() + " — " + k.fromCountryId() + " -> " + k.toCountryId()
                    + (k.eligibleNationalities().isEmpty() ? "" : " only " + k.eligibleNationalities()) + (k.accessible() ? " (accessible)" : "")));
            reply(c, list.size() + " checkpoints in " + dim);
            return list.size();
        })));

        root.then(Commands.literal("bind")
                .then(Commands.literal("gate").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("checkpoint", StringArgumentType.string()).suggests(CHECKPOINTS).executes(c -> {
                            BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
                            String id = StringArgumentType.getString(c, "checkpoint");
                            String dim = sourceDimension(c);
                            var cp = data(c).definitions().checkpoint(id).orElse(null);
                            if (cp == null) return fail(c, "Unknown checkpoint " + id);
                            if (!io.github.alexpitcher.borderlink.admin.NetworkScope.checkpointInDimension(data(c), dim, cp)) {
                                return fail(c, "Checkpoint " + id + " belongs to another dimension.");
                            }
                            if (!(c.getSource().getLevel().getBlockEntity(pos) instanceof BlockEntityGateReader be)) return fail(c, "No gate reader at " + pos.toShortString());
                            be.bind(id);
                            reply(c, "Reader at " + pos.toShortString() + " bound to " + id);
                            return 1;
                        }))))
                .then(Commands.literal("kiosk").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("country", StringArgumentType.string()).suggests(COUNTRIES).executes(c -> {
                            BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
                            String id = StringArgumentType.getString(c, "country");
                            String dim = sourceDimension(c);
                            if (data(c).definitions().country(id).isEmpty()) return fail(c, "Unknown country " + id);
                            if (!io.github.alexpitcher.borderlink.admin.NetworkScope.inDimension(data(c), dim, id)) {
                                return fail(c, "Country " + id + " belongs to another dimension.");
                            }
                            if (!(c.getSource().getLevel().getBlockEntity(pos) instanceof BlockEntityPassportKiosk be)) return fail(c, "No kiosk at " + pos.toShortString());
                            be.bind(id);
                            reply(c, "Kiosk at " + pos.toShortString() + " issues passports of " + id);
                            return 1;
                        })))));

        root.then(Commands.literal("gate")
                .then(Commands.literal("info").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    if (!(c.getSource().getLevel().getBlockEntity(BlockPosArgument.getLoadedBlockPos(c, "pos")) instanceof BlockEntityGateReader be)) return fail(c, "No gate reader there");
                    reply(c, "checkpoint=" + (be.checkpointId().isEmpty() ? "(unbound)" : be.checkpointId()) + " phase=" + be.phase()
                            + " facility=" + facilityText(c.getSource().getServer(), be)
                            + " lane=" + (be.lane() != null ? "ok (" + be.lane().flow() + ", " + io.github.alexpitcher.borderlink.block.LaneSides.open(c.getSource().getLevel(), be.lane(), be.getBlockPos()).size() + " open side cell(s))" : "invalid: " + be.problem()));
                    var pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
                    for (Component line : io.github.alexpitcher.borderlink.admin.GateDiagnosisText.lines(pos.getX() + ", " + pos.getY() + ", " + pos.getZ(), be.diagnose(c.getSource().getLevel()))) c.getSource().sendSuccess(() -> line, false);
                    if (be.equipmentId() != null) BorderLinkData.get(c.getSource().getServer()).bms().scheduleOf(be.equipmentId()).ifPresent(sc -> reply(c, "opening hours " + sc.text() + " (game clock)"));
                    return 1;
                })))
                .then(Commands.literal("width").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("cells", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 3)).executes(c -> {
                            BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
                            var level = c.getSource().getLevel();
                            var st = level.getBlockState(pos);
                            if (!(st.getBlock() instanceof io.github.alexpitcher.borderlink.block.BlockGateReader)) return fail(c, "No gate reader there");
                            level.setBlock(pos, st.setValue(io.github.alexpitcher.borderlink.block.BlockGateReader.WIDTH,
                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "cells")), 3);
                            reply(c, "Lane width set (1 = standard, 2 = accessible).");
                            return 1;
                        }))))
                .then(Commands.literal("setup").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    var pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
                    if (!(c.getSource().getLevel().getBlockEntity(pos) instanceof BlockEntityGateReader)) return fail(c, "No gate reader there");
                    net.minecraft.server.level.ServerPlayer sp = c.getSource().getPlayer();
                    if (sp == null) return fail(c, "Run this as a player");
                    if (!io.github.alexpitcher.borderlink.admin.DashboardSessions.openForGate(sp, pos)) return fail(c, "You do not administer the country this gate stands in");
                    return 1;
                })))
                .then(Commands.literal("label").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.literal("clear").executes(c -> {
                            if (!(c.getSource().getLevel().getBlockEntity(BlockPosArgument.getLoadedBlockPos(c, "pos")) instanceof BlockEntityGateReader be)) return fail(c, "No gate reader there");
                            be.setLaneLabel("");
                            reply(c, "Lane label cleared.");
                            return 1;
                        }))
                        .then(Commands.argument("label", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                            if (!(c.getSource().getLevel().getBlockEntity(BlockPosArgument.getLoadedBlockPos(c, "pos")) instanceof BlockEntityGateReader be)) return fail(c, "No gate reader there");
                            String label = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "label");
                            if (!be.setLaneLabel(label)) return fail(c, "A lane label is 1 to 3 letters or digits (for example 01 or B2).");
                            reply(c, "Lane label set to " + be.laneLabel() + ". Its overhead sign shows it unless another LOADED gate of this checkpoint within 96 blocks has the same label. This is only a local duplicate check, not a unique-ID registry: keep labels unique yourself.");
                            return 1;
                        }))))
                .then(Commands.literal("schedule").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(c -> schedule(c, false, null))
                        .then(Commands.literal("clear").executes(c -> schedule(c, true, null)))
                        .then(Commands.argument("hours", StringArgumentType.greedyString()).executes(c -> {
                            String[] hours = StringArgumentType.getString(c, "hours").strip().split("\\s+");
                            var s = hours.length == 2 ? io.github.alexpitcher.borderlink.core.gate.GateSchedule.of(hours[0], hours[1]) : java.util.Optional.<io.github.alexpitcher.borderlink.core.gate.GateSchedule>empty();
                            if (s.isEmpty()) return fail(c, "Opening hours are two different times of day on the game clock, like 08:00 20:00 (the game day starts at 06:00).");
                            return schedule(c, false, s.get());
                        }))))
                .then(Commands.literal("sidepanels").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    if (!(c.getSource().getLevel().getBlockEntity(BlockPosArgument.getLoadedBlockPos(c, "pos")) instanceof BlockEntityGateReader be)) return fail(c, "No gate reader there");
                    int placed = be.sealSides();
                    if (be.lane() == null) return fail(c, "This lane is not valid yet: " + be.problem());
                    int left = io.github.alexpitcher.borderlink.block.LaneSides.open(c.getSource().getLevel(), be.lane(), be.getBlockPos()).size();
                    reply(c, "Placed " + placed + " glass side panel(s); " + left + " side cell(s) still open" + (left > 0 ? " (occupied by other blocks, another lane, or without a floor)." : "."));
                    return 1;
                })))
                .then(Commands.literal("remove").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    BlockPos rp = BlockPosArgument.getLoadedBlockPos(c, "pos");
                    if (!(c.getSource().getLevel().getBlockEntity(rp) instanceof BlockEntityGateReader)) return fail(c, "No gate reader there");
                    int n = io.github.alexpitcher.borderlink.item.ItemEGateAssembly.remove(c.getSource().getLevel(), rp);
                    if (n == 0) return fail(c, "That reader's lane is not valid, so nothing was removed (break the blocks by hand).");
                    reply(c, "Removed the lane: " + n + " block(s) (doors, reader and side walls; nothing from inside the chamber).");
                    return 1;
                })))
                .then(Commands.literal("reset").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    if (!(c.getSource().getLevel().getBlockEntity(BlockPosArgument.getLoadedBlockPos(c, "pos")) instanceof BlockEntityGateReader be)) return fail(c, "No gate reader there");
                    be.adminReset();
                    reply(c, "Gate reset: occupants are released through the entry side.");
                    return 1;
                }))));

        root.then(SecurityCommand.build());
        root.then(Commands.literal("console").then(Commands.argument("layout", StringArgumentType.word())
                .then(Commands.argument("scope", StringArgumentType.greedyString()).executes(c -> {
                    var player = c.getSource().getPlayerOrException();
                    String layout = StringArgumentType.getString(c, "layout");
                    String scope = StringArgumentType.getString(c, "scope");
                    if (!(player.getVehicle() instanceof io.github.alexpitcher.console.ConsoleSeat seat)
                            || !(player.level().getBlockEntity(seat.anchor()) instanceof io.github.alexpitcher.borderlink.block.ConsoleDesk desk)
                            || !desk.owns(player) || !layout.matches("[012]{3}")
                            || !io.github.alexpitcher.borderlink.admin.ConsoleService.valid(data(c),
                            io.github.alexpitcher.borderlink.admin.BmsService.scopeOf(io.github.alexpitcher.borderlink.admin.Authorization.actor(player)),
                            io.github.alexpitcher.borderlink.admin.EquipmentSync.dimensionOf(player.serverLevel()), scope)) {
                        c.getSource().sendFailure(Component.literal("Sit at a console and supply a valid layout and authorised scope."));
                        return 0;
                    }
                    desk.configure(scope, layout);
                    data(c).territory().audit().add(System.currentTimeMillis(), player.getUUID(), player.getGameProfile().getName(),
                            "Configured console "+desk.identity()+": "+scope+" / "+layout, List.of());
                    c.getSource().sendSuccess(() -> Component.literal("Console: "+scope+" / "+layout), false);
                    return 1;
                }))));
        root.then(BlacklistCommand.build());
        root.then(Commands.literal("passport")
                .then(Commands.literal("issue").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("country", StringArgumentType.string()).suggests(COUNTRIES).executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                            BorderLinkData data = data(c);
                            String dim = sourceDimension(c);
                            Country country = data.definitions().country(StringArgumentType.getString(c, "country")).orElse(null);
                            if (country == null) return fail(c, "Unknown country");
                            if (!io.github.alexpitcher.borderlink.admin.NetworkScope.inDimension(data, dim, country.id())) {
                                return fail(c, "Country " + country.id() + " belongs to another dimension.");
                            }
                            Issuance.Result r = Issuance.admin(data.passports(), country, p.getUUID(), p.getGameProfile().getName(),
                                    c.getSource().getLevel().getGameTime(), UUID.randomUUID());
                            if (r.passport() == null) return fail(c, "Not issued: " + r.outcome());
                            BorderLinkData.flush(c.getSource().getServer());
                            ItemStack st = ItemPassport.create(r.passport().id(), country.displayName(), r.passport().serial(), r.passport().holderName());
                            if (!p.getInventory().add(st)) p.drop(st, false);
                            reply(c, r.outcome() + " " + r.passport().serial() + " for " + p.getGameProfile().getName());
                            return 1;
                        }))))
                .then(Commands.literal("revoke").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "player");
                    int n = data(c).passports().revokeAll(p.getUUID(), null, c.getSource().getLevel().getGameTime(), "revoked by operator");
                    BorderLinkData.flush(c.getSource().getServer());
                    reply(c, "Revoked " + n + " passport(s) of " + p.getGameProfile().getName());
                    return n;
                })))
                .then(Commands.literal("info").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "player");
                    List<PassportRecord> list = data(c).passports().forHolder(p.getUUID());
                    list.forEach(r -> reply(c, r.serial() + " " + r.countryId() + " " + r.status() + " expires tick " + r.expiresAtTick()));
                    reply(c, list.size() + " record(s)");
                    return list.size();
                }))));

        root.then(Commands.literal("crossings").executes(c -> {
            List<CrossingRecord> recent = data(c).crossings().recent(10);
            recent.forEach(r -> reply(c, "tick " + r.gameTick() + " " + r.checkpointId() + " " + r.fromCountryId() + " -> " + r.toCountryId() + " tx " + r.txId()));
            reply(c, recent.size() + " most recent of " + data(c).crossings().size());
            return recent.size();
        }));

        d.register(root);
    }

    private static int importExample(CommandContext<CommandSourceStack> c) {
        var res = ExampleData.load();
        if (!res.errors().isEmpty()) {
            res.errors().forEach(e -> c.getSource().sendFailure(Component.literal(e)));
            return 0;
        }
        BorderLinkData data = data(c);
        Map<String, Country> countries = new HashMap<>(data.definitions().countries());
        var checkpoints = new HashMap<>(data.definitions().checkpoints());
        countries.putAll(res.definitions().countries());
        checkpoints.putAll(res.definitions().checkpoints());
        data.setDefinitions(new Definitions(countries, checkpoints));
        BorderLinkData.flush(c.getSource().getServer());
        reply(c, "Imported " + res.definitions().countries().size() + " countries and " + res.definitions().checkpoints().size() + " lanes (existing ids with the same name were replaced).");
        return 1;
    }

    private static void reply(CommandContext<CommandSourceStack> c, String s) {
        c.getSource().sendSuccess(() -> Component.literal(s), false);
    }

    /** "Name #number" for a gate in a facility, else "(none)": the visible identity of a lane. */
    private static String facilityText(net.minecraft.server.MinecraftServer server, BlockEntityGateReader be) {
        var data = io.github.alexpitcher.borderlink.persist.BorderLinkData.get(server);
        var id = be.equipmentId();
        if (id == null) return "(not registered yet)";
        return data.territory().facilities().membershipOf(id)
                .flatMap(m -> data.territory().facilities().get(m.facility()).map(f -> f.name() + " #" + m.number())).orElse("(none)");
    }

    /** Show (no change), set or clear a gate's daily opening hours. */
    private static int schedule(CommandContext<CommandSourceStack> c, boolean clear, io.github.alexpitcher.borderlink.core.gate.GateSchedule set) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!(c.getSource().getLevel().getBlockEntity(BlockPosArgument.getLoadedBlockPos(c, "pos")) instanceof BlockEntityGateReader be)) return fail(c, "No gate reader there");
        if (be.equipmentId() == null) return fail(c, "That gate is not registered yet (it registers on its first tick).");
        var data = BorderLinkData.get(c.getSource().getServer());
        if (!clear && set == null) {
            reply(c, data.bms().scheduleOf(be.equipmentId()).map(s -> "Opening hours " + s.text() + " on the game clock (the game day starts at 06:00).").orElse("No opening hours: the gate is open whenever it is in service."));
            return 1;
        }
        var player = c.getSource().getPlayer();
        UUID actor = player != null ? player.getUUID() : new UUID(0L, 0L);
        String name = player != null ? player.getGameProfile().getName() : c.getSource().getTextName();
        boolean changed = io.github.alexpitcher.borderlink.admin.GateSchedules.set(data, actor, name, be.equipmentId(), set, System.currentTimeMillis());
        reply(c, !changed ? "Nothing changed." : set == null ? "Opening hours cleared." : "Opening hours set to " + set.text() + " on the game clock. Outside them the gate closes like an administrator's closure and never traps anyone inside; an explicit closure or maintenance always takes precedence.");
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> c, String s) {
        c.getSource().sendFailure(Component.literal(s));
        return 0;
    }

}
