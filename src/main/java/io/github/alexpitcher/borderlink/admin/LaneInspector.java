package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.block.BlockCheckpointDisplay;
import io.github.alexpitcher.borderlink.block.BlockConnecting;
import io.github.alexpitcher.borderlink.block.BlockEntityGateDoor;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.LaneSides;
import io.github.alexpitcher.borderlink.block.ReaderIndex;
import io.github.alexpitcher.borderlink.core.gate.GateFlow;
import io.github.alexpitcher.borderlink.core.gate.LaneAdvice;
import io.github.alexpitcher.borderlink.core.gate.LaneResolution;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Tells a builder what a piece of checkpoint equipment is part of and what is wrong with it, in words, at the block: whose lane it
 * is, which facility and country govern it, which doors, side walls and indicators it has, and for every fault what to change. It
 * works from the live world (never a cached lane), changes nothing, and is limited to the same people the setup screen is: operators
 * and administrators of the country the lane stands in. Authority is decided on the server from the live player.
 */
public final class LaneInspector {

    private LaneInspector() {}

    /** What was clicked, resolved to the controlling reader(s). */
    public sealed interface Target permits Found, Orphan, Several, NotEquipment {}
    public record Found(BlockEntityGateReader reader, String role) implements Target {}
    /** Equipment that no reader reaches: nothing controls it. */
    public record Orphan(String role) implements Target {}
    /** Equipment that more than one reader could be operating: it must not be left that way. */
    public record Several(String role, List<BlockPos> readers) implements Target {}
    public record NotEquipment() implements Target {}

    public static Target resolve(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof BlockGateReader) {
            return level.getBlockEntity(pos) instanceof BlockEntityGateReader r ? new Found(r, "reader") : new Orphan("reader");
        }
        if (s.getBlock() instanceof BlockGateDoor) {
            if (level.getBlockEntity(pos) instanceof BlockEntityGateDoor d && d.owner() != null) {
                BlockEntityGateReader holder = ReaderIndex.find(level, d.owner());
                if (holder != null && holder.reaches(pos)) return new Found(holder, "door");
            }
            List<BlockEntityGateReader> reaching = new ArrayList<>();
            for (BlockEntityGateReader r : ReaderIndex.near(level, pos, 12)) if (r.reaches(pos)) reaching.add(r);
            if (reaching.size() == 1) return new Found(reaching.get(0), "door");
            return reaching.isEmpty() ? new Orphan("door") : new Several("door", reaching.stream().map(BlockEntityGateReader::getBlockPos).toList());
        }
        if (s.getBlock() instanceof BlockCheckpointDisplay) {
            List<BlockEntityGateReader> below = new ArrayList<>();
            for (BlockEntityGateReader r : ReaderIndex.near(level, pos, 12)) {
                var lane = r.lane();
                if (lane == null) continue;
                for (BlockPos c : lane.allBlocks()) if (c.getX() == pos.getX() && c.getZ() == pos.getZ() && pos.getY() - c.getY() >= 2 && pos.getY() - c.getY() <= 8) { below.add(r); break; }
            }
            if (below.size() == 1) return new Found(below.get(0), "display");
            return below.isEmpty() ? new Orphan("display") : new Several("display", below.stream().map(BlockEntityGateReader::getBlockPos).toList());
        }
        if (s.getBlock() instanceof BlockConnecting) {
            List<BlockEntityGateReader> sides = new ArrayList<>();
            for (BlockEntityGateReader r : ReaderIndex.near(level, pos, 12)) {
                if (r.lane() != null && LaneSides.cells(r.lane(), r.getBlockPos()).contains(pos)) sides.add(r);
            }
            if (sides.size() == 1) return new Found(sides.get(0), "partition");
            return sides.isEmpty() ? new NotEquipment() : new Several("partition", sides.stream().map(BlockEntityGateReader::getBlockPos).toList());
        }
        return new NotEquipment();
    }

    /** May this player see the report for a lane whose reader stands at {@code reader}? Same rule as its setup screen. */
    public static boolean mayInspect(ServerPlayer player, BlockPos reader) {
        return DashboardSessions.mayConfigureGate(player, reader);
    }

    public static void inspect(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        TerritoryService.Actor actor = Authorization.actor(player);
        if (!actor.any()) {
            player.displayClientMessage(Component.translatable("borderlink.inspect.denied"), true);
            return;
        }
        Target t = resolve(level, pos);
        if (t instanceof NotEquipment) { player.displayClientMessage(Component.translatable("borderlink.inspect.not_equipment"), true); return; }
        if (t instanceof Orphan o) {
            // Nothing controls it, so there is no country to check against: only operators and administrators of the country around it.
            if (!actor.authorized() && !countryAround(level, pos).map(actor::canAdminister).orElse(false)) { player.displayClientMessage(Component.translatable("borderlink.inspect.denied"), true); return; }
            send(player, List.of(Component.translatable("borderlink.inspect.orphan." + o.role(), pos.getX(), pos.getY(), pos.getZ())));
            return;
        }
        if (t instanceof Several s) {
            if (!actor.authorized() && !countryAround(level, pos).map(actor::canAdminister).orElse(false)) { player.displayClientMessage(Component.translatable("borderlink.inspect.denied"), true); return; }
            String where = String.join("; ", s.readers().stream().map(BlockPos::toShortString).toList());
            send(player, List.of(Component.translatable("borderlink.inspect.several." + s.role(), s.readers().size(), where)));
            return;
        }
        Found f = (Found) t;
        if (!mayInspect(player, f.reader().getBlockPos())) { player.displayClientMessage(Component.translatable("borderlink.inspect.denied"), true); return; }
        send(player, report(level, f.reader(), f.role(), pos));
    }

    private static Optional<String> countryAround(ServerLevel level, BlockPos pos) {
        return BorderLinkData.get(level.getServer()).territory().map().countryAt(EquipmentSync.dimensionOf(level), pos.getX(), pos.getZ());
    }

    private static void send(ServerPlayer p, List<Component> lines) { for (Component c : lines) p.displayClientMessage(c, false); }

    /** The report itself: pure of any player, so tests can read it. */
    public static List<Component> report(ServerLevel level, BlockEntityGateReader reader, String role, BlockPos clicked) {
        BorderLinkData data = BorderLinkData.get(level.getServer());
        var defs = data.definitions();
        BlockPos at = reader.getBlockPos();
        BlockEntityGateReader.Diagnosis d = reader.diagnose(level);
        List<Component> out = new ArrayList<>();
        Equipment eq = reader.equipmentId() == null ? null : data.territory().equipment().get(reader.equipmentId()).orElse(null);

        out.add(Component.translatable("borderlink.inspect.header", Component.translatable("borderlink.inspect.role." + role), at.getX(), at.getY(), at.getZ(),
                Component.translatable(d.valid() ? "borderlink.inspect.status.ok" : "borderlink.inspect.status.broken")));

        // identity: facility, number, equipment id
        String id = reader.equipmentId() == null ? "-" : reader.equipmentId().toString().substring(0, 8);
        var facility = reader.equipmentId() == null ? Optional.<io.github.alexpitcher.borderlink.core.territory.FacilityRegistry.Facility>empty() : data.territory().facilities().facilityOf(reader.equipmentId());
        var membership = reader.equipmentId() == null ? Optional.<io.github.alexpitcher.borderlink.core.territory.FacilityRegistry.Membership>empty() : data.territory().facilities().membershipOf(reader.equipmentId());
        if (facility.isPresent()) {
            String label = reader.effectiveLabel(data);
            out.add(Component.translatable("borderlink.inspect.identity", id, facility.get().name(), label.isEmpty() ? String.valueOf(membership.get().number()) : label));
        } else out.add(Component.translatable("borderlink.inspect.identity_nofacility", id));

        // jurisdiction
        var cp = defs.checkpoint(reader.checkpointId()).orElse(null);
        String where = eq == null ? "" : BuiltinEquipmentTypes.locationOf(data.territory().map(), eq).map(c -> defs.country(c).map(x -> x.displayName()).orElse(c)).orElse("");
        out.add(where.isEmpty() ? Component.translatable("borderlink.inspect.outside")
                : Component.translatable("borderlink.inspect.stands_in", where));
        if (cp != null) {
            String from = defs.country(cp.fromCountryId()).map(x -> x.displayName()).orElse(cp.fromCountryId());
            String to = defs.country(cp.toCountryId()).map(x -> x.displayName()).orElse(cp.toCountryId());
            String auth = defs.country(cp.authorityCountryId()).map(x -> x.displayName()).orElse(cp.authorityCountryId());
            out.add(Component.translatable(reader.autoBound() ? "borderlink.inspect.checkpoint_auto" : "borderlink.inspect.checkpoint_manual", cp.displayName(), from, to, auth));
        } else out.add(Component.translatable("borderlink.inspect.no_checkpoint"));

        // geometry
        if (d.flow() != null) {
            out.add(Component.translatable("borderlink.inspect.layout." + (d.flow() == GateFlow.CHAMBER_SCAN ? "chamber" : "legacy"), d.width(), d.depth()));
            for (var door : d.doors()) {
                String key = switch (door.owner()) {
                    case ME -> "borderlink.inspect.door.mine";
                    case NONE -> "borderlink.inspect.door.unowned";
                    case OTHER_LIVE -> "borderlink.inspect.door.other";
                    case STALE -> "borderlink.inspect.door.stale";
                    case UNKNOWN -> "borderlink.inspect.door.unknown";
                };
                out.add(Component.translatable(key, door.pos().getX(), door.pos().getY(), door.pos().getZ(),
                        Component.translatable(door.entry() ? "borderlink.inspect.entry" : "borderlink.inspect.exit"),
                        door.holder() == null ? "" : door.holder().toShortString()));
            }
            out.add(d.openSides().isEmpty() ? Component.translatable("borderlink.inspect.sides.closed")
                    : Component.translatable("borderlink.inspect.sides.open", d.openSides().size(), d.openSides().stream().limit(3).map(BlockPos::toShortString).reduce((a, b) -> a + "; " + b).orElse("")));
            out.add(Component.translatable(d.displays() == 0 ? "borderlink.inspect.display.none" : "borderlink.inspect.display.some", d.displays()));
        }

        // problems, each with what to change
        LaneAdvice.Kind kind = LaneAdvice.classify(d.problem());
        if (d.ambiguous()) kind = LaneAdvice.Kind.AMBIGUOUS;
        if (kind != LaneAdvice.Kind.OK) {
            out.add(Component.translatable("borderlink.inspect.problem", d.problem().isEmpty() ? Component.translatable("borderlink.inspect.advice.ambiguous.short") : Component.literal(d.problem())));
            out.add(Component.translatable("borderlink.inspect.advice." + kind.key));
            if (kind == LaneAdvice.Kind.NO_FAR_DOOR || kind == LaneAdvice.Kind.NO_DOOR) {
                if (!d.entryProblem().isEmpty()) out.add(Component.translatable("borderlink.inspect.reading.entry", d.entryProblem()));
                if (!d.chamberProblem().isEmpty()) out.add(Component.translatable("borderlink.inspect.reading.chamber", d.chamberProblem()));
            }
        } else if (!d.valid()) {
            out.add(Component.translatable("borderlink.inspect.advice.pending"));
        } else {
            if (!d.openSides().isEmpty()) out.add(Component.translatable("borderlink.inspect.advice.sides"));
            if (reader.checkpointId().isEmpty()) out.add(Component.translatable("borderlink.inspect.advice.unbound"));
            if (d.doors().stream().anyMatch(x -> x.owner() == LaneResolution.Owner.STALE)) out.add(Component.translatable("borderlink.inspect.advice.stale"));
        }
        return out;
    }
}
