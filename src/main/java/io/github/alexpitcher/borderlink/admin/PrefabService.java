package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.block.CheckpointPrefab;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Spec;
import io.github.alexpitcher.borderlink.item.ItemCheckpointBuilder;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * The server side of the checkpoint builder: who may build where, and the build itself. Everything is decided from the live player
 * and the world; the client only previews. A builder must hold the item, and may only build where they could also administer: every
 * column of the footprint has to lie in a country they administer, and ground no country governs is for operators only.
 */
public final class PrefabService {

    private PrefabService() {}

    /** Why an actor may not build the footprint: the country they do not administer, or "" for ungoverned ground. */
    public record Denial(String countryId) {}

    /** The first column of the footprint the actor may not build in, if any. Pure over the data: no player or world access. */
    public static Optional<Denial> authorize(BorderLinkData data, TerritoryService.Actor actor, String dimension, Set<BlockPos> footprint) {
        if (!actor.any()) return Optional.of(new Denial(""));
        Set<Long> seen = new HashSet<>();
        for (BlockPos p : footprint) {
            if (!seen.add(BlockPos.asLong(p.getX(), 0, p.getZ()))) continue;
            Optional<String> country = data.territory().map().countryAt(dimension, p.getX(), p.getZ());
            if (country.isPresent() ? !actor.canAdminister(country.get()) : !actor.authorized()) return Optional.of(new Denial(country.orElse("")));
        }
        return Optional.empty();
    }

    /** Right-click with the builder on {@code hit}. Tells the player exactly what happened or what to fix. */
    public static void build(ServerPlayer player, InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof ItemCheckpointBuilder) || !(player.level() instanceof ServerLevel level)) return;
        BorderLinkData data = BorderLinkData.get(player.getServer());
        TerritoryService.Actor actor = Authorization.actor(player);
        if (!actor.any()) {
            say(player, Component.translatable("borderlink.builder.denied.not_admin"));
            return;
        }
        Spec spec = ItemCheckpointBuilder.spec(stack);
        Direction facing = player.getDirection();
        BlockPos anchor = CheckpointPrefab.anchorOf(level, hit);
        CheckpointPrefab.Survey survey = CheckpointPrefab.survey(level, anchor, facing, spec, player);
        if (!survey.ok()) {
            say(player, problem(survey.issues().get(0)));
            return;
        }
        Set<BlockPos> footprint = new HashSet<>();
        survey.cells().forEach(c -> footprint.add(c.pos()));
        Optional<Denial> denied = authorize(data, actor, EquipmentSync.dimensionOf(level), footprint);
        if (denied.isPresent()) {
            String c = denied.get().countryId();
            say(player, c.isEmpty() ? Component.translatable("borderlink.builder.denied.ungoverned")
                    : Component.translatable("borderlink.builder.denied.country", data.definitions().country(c).map(x -> x.displayName()).orElse(c)));
            return;
        }
        CheckpointPrefab.Built built = CheckpointPrefab.place(level, anchor, facing, spec, player);
        if (!built.placed()) {
            say(player, built.survey().issues().isEmpty() ? Component.translatable("borderlink.builder.failed") : problem(built.survey().issues().get(0)));
            return;
        }
        if (spec.hasDesk()) say(player, Component.translatable("borderlink.builder.placed.booth"));
        else say(player, Component.translatable("borderlink.builder.placed", spec.width() == 2 ? Component.translatable("borderlink.builder.variant.accessible")
                : Component.translatable("borderlink.builder.variant.standard"), built.partitions(), built.display() ? 1 : 0));
        if (!built.laneValid()) say(player, Component.translatable("borderlink.builder.lane_problem", built.laneProblem()));
    }

    private static Component problem(CheckpointPrefab.Issue i) {
        return Component.translatable("borderlink.builder.problem." + i.problem().code, i.pos().getX(), i.pos().getY(), i.pos().getZ(), i.detail());
    }

    private static void say(ServerPlayer p, Component c) { p.displayClientMessage(c, false); }

    /** Server handling of the builder screen's buttons: change the held builder's lane. */
    public static void configure(ServerPlayer player, String op) {
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof ItemCheckpointBuilder)) stack = player.getOffhandItem();
        if (!(stack.getItem() instanceof ItemCheckpointBuilder)) return;
        Spec s = ItemCheckpointBuilder.spec(stack);
        Spec next = switch (op) {
            case "variant" -> s.nextVariant();
            case "layout" -> s.nextLayout();
            case "depth_up" -> s.withDepth(s.depth() + 1);
            case "depth_down" -> s.withDepth(s.depth() - 1);
            case "mirror" -> s.flipped();
            case "booth" -> s.withStaffed(true);
            case "egate" -> s.withStaffed(false);
            case "staffed" -> s.withStaffed(!s.hasDesk()); // older builder screens
            default -> s;
        };
        ItemCheckpointBuilder.setSpec(stack, next);
    }
}
