package io.github.alexpitcher.borderlink.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.admin.ImmigrationService;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.core.immigration.AccessResolver;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;

import java.util.UUID;

/**
 * Supplementary control of the authority-scoped passport blacklist (#65). A blacklisting is one country's reversible refusal of one passport at that
 * country's own checkpoints; it never touches the issuer's record. Every action goes through {@link ImmigrationService}, which checks that the actor
 * administers the country and writes the audit entry. The console acts as an operator.
 */
final class BlacklistCommand {

    private BlacklistCommand() {}

    private static TerritoryService.Actor actor(CommandContext<CommandSourceStack> c) {
        var player = c.getSource().getPlayer();
        return player != null ? Authorization.actor(player) : new TerritoryService.Actor(new UUID(0, 0), "console", true, java.util.Set.of());
    }

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        var root = Commands.literal("blacklist");
        root.then(Commands.literal("add").then(Commands.argument("country", StringArgumentType.string())
                .suggests((c, b) -> {
                    var d = BorderLinkData.get(c.getSource().getServer());
                    String dim = io.github.alexpitcher.borderlink.admin.EquipmentSync.dimensionOf(c.getSource().getLevel());
                    return SharedSuggestionProvider.suggest(io.github.alexpitcher.borderlink.admin.NetworkScope.countriesIn(d, dim), b);
                })
                .then(Commands.argument("passport", StringArgumentType.string())
                        .then(Commands.argument("days", IntegerArgumentType.integer(0, 3650))
                                .then(Commands.argument("reason", StringArgumentType.greedyString()).executes(BlacklistCommand::add))))));
        root.then(Commands.literal("remove").then(Commands.argument("id", StringArgumentType.string()).executes(BlacklistCommand::remove)));
        root.then(Commands.literal("list").then(Commands.argument("country", StringArgumentType.string())
                .suggests((c, b) -> {
                    var d = BorderLinkData.get(c.getSource().getServer());
                    String dim = io.github.alexpitcher.borderlink.admin.EquipmentSync.dimensionOf(c.getSource().getLevel());
                    return SharedSuggestionProvider.suggest(io.github.alexpitcher.borderlink.admin.NetworkScope.countriesIn(d, dim), b);
                })
                .executes(BlacklistCommand::list)));
        return root;
    }

    private static int result(CommandContext<CommandSourceStack> c, ImmigrationService.Result r) {
        if (r.ok()) c.getSource().sendSuccess(() -> Component.translatable(r.key(), r.args().toArray()), true);
        else c.getSource().sendFailure(Component.translatable(r.key(), r.args().toArray()));
        if (r.ok() && r.id() != null) c.getSource().sendSuccess(() -> Component.literal("id " + r.id()), false);
        BorderLinkData.flush(c.getSource().getServer());
        return r.ok() ? 1 : 0;
    }

    private static UUID uuid(String s) {
        try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }

    private static int add(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var data = BorderLinkData.get(c.getSource().getServer());
        String country = StringArgumentType.getString(c, "country");
        String dim = io.github.alexpitcher.borderlink.admin.EquipmentSync.dimensionOf(c.getSource().getLevel());
        if (c.getSource().getPlayer() != null && data.definitions().country(country).isPresent()
                && !io.github.alexpitcher.borderlink.admin.NetworkScope.inDimension(data, dim, country)) {
            c.getSource().sendFailure(Component.translatable("borderlink.dash.err.other_dimension"));
            return 0;
        }
        UUID passport = uuid(StringArgumentType.getString(c, "passport"));
        int days = IntegerArgumentType.getInteger(c, "days");
        long now = System.currentTimeMillis();
        return result(c, ImmigrationService.blacklist(data, actor(c), country, passport,
                StringArgumentType.getString(c, "reason"), days <= 0 ? 0 : now + days * AccessResolver.DAY_MS, now));
    }

    private static int remove(CommandContext<CommandSourceStack> c) {
        var data = BorderLinkData.get(c.getSource().getServer());
        UUID id = uuid(StringArgumentType.getString(c, "id"));
        return result(c, id == null ? ImmigrationService.unblacklist(data, actor(c), new UUID(0, 0), System.currentTimeMillis())
                : ImmigrationService.unblacklist(data, actor(c), id, System.currentTimeMillis()));
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        var data = BorderLinkData.get(c.getSource().getServer());
        String country = StringArgumentType.getString(c, "country");
        String dim = io.github.alexpitcher.borderlink.admin.EquipmentSync.dimensionOf(c.getSource().getLevel());
        if (c.getSource().getPlayer() != null && data.definitions().country(country).isPresent()
                && !io.github.alexpitcher.borderlink.admin.NetworkScope.inDimension(data, dim, country)) {
            c.getSource().sendFailure(Component.translatable("borderlink.dash.err.other_dimension"));
            return 0;
        }
        if (!actor(c).canAdminister(country)) { c.getSource().sendFailure(Component.translatable("borderlink.imm.err.denied")); return 0; }
        long now = System.currentTimeMillis();
        int n = 0;
        for (var b : data.immigration().blacklist().all()) {
            if (!b.authorityCountryId().equals(country)) continue;
            n++;
            String state = b.liftedAt() > 0 ? "lifted by " + b.liftedBy() : b.activeAt(now) ? "in force" : "expired";
            c.getSource().sendSuccess(() -> Component.literal(b.id() + "  passport " + b.passportSerial() + " (" + b.holderName() + ")  " + state + "  \"" + b.reason() + "\" by " + b.createdBy()), false);
        }
        int total = n;
        c.getSource().sendSuccess(() -> Component.literal(total + " entries"), false);
        return n;
    }
}
