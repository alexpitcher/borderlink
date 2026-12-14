package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.admin.Authorization;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.admin.PrefabService;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Kind;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Piece;
import io.github.alexpitcher.borderlink.core.prefab.CheckpointPlan.Spec;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A receipt for the staffed prefab, not a source of lane geometry or authority. */
record BoothAssembly(String dimension, BlockPos anchor, Direction facing, Spec spec, UUID readerId, Set<BlockPos> placed) {
    static BoothAssembly capture(ServerLevel level, CheckpointPrefab.Survey survey, BlockEntityGateReader reader) {
        Set<BlockPos> placed = new HashSet<>();
        for (var cell : survey.cells()) {
            if (cell.ok() && cell.piece().kind() != Kind.POST && !level.isEmptyBlock(cell.pos())) placed.add(cell.pos());
        }
        return new BoothAssembly(EquipmentSync.dimensionOf(level), survey.anchor(), survey.facing(), survey.spec(), reader.equipmentId(), placed);
    }

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("Dimension", dimension);
        t.putLong("Anchor", anchor.asLong());
        t.putString("Facing", facing.getName());
        t.putInt("Depth", spec.depth());
        t.putBoolean("Mirror", spec.mirror());
        t.putUUID("Reader", readerId);
        t.putLongArray("Placed", placed.stream().mapToLong(BlockPos::asLong).toArray());
        return t;
    }

    static BoothAssembly load(CompoundTag t, BlockPos desk) {
        Direction facing = Direction.byName(t.getString("Facing"));
        if (facing == null || !facing.getAxis().isHorizontal() || !t.hasUUID("Reader")) return null;
        BlockPos anchor = BlockPos.of(t.getLong("Anchor"));
        Spec spec = new Spec(CheckpointPlan.Variant.STANDARD, CheckpointPlan.Layout.LEGACY, t.getInt("Depth"), t.getBoolean("Mirror"), true);
        if (!anchor.relative(LaneAssembler.lateral(facing, spec.doorsLeft()), -2).equals(desk)) return null;
        Set<BlockPos> placed = new HashSet<>();
        for (long p : t.getLongArray("Placed")) placed.add(BlockPos.of(p));
        return new BoothAssembly(t.getString("Dimension"), anchor, facing, spec, t.getUUID("Reader"), placed);
    }

    /** Only a player breaking the original desk can trigger this. Vanilla removes the desk itself after a successful preflight. */
    boolean dismantle(ServerLevel level, BlockEntityBoothDesk desk, ServerPlayer player) {
        if (!dimension.equals(EquipmentSync.dimensionOf(level)) || desk.passengerSide() != facing.getOpposite()) return true;
        Map<BlockPos, Piece> parts = new LinkedHashMap<>();
        for (Piece piece : CheckpointPlan.pieces(spec)) {
            BlockPos pos = CheckpointPrefab.pos(anchor, facing, spec, piece);
            if (piece.kind() == Kind.POST || !placed.contains(pos)) continue;
            if (!level.isLoaded(pos)) return deny(player, "not_loaded");
            parts.put(pos, piece);
        }
        BlockPos readerPos = anchor.relative(LaneAssembler.lateral(facing, spec.doorsLeft()).getOpposite());
        if (!parts.containsKey(readerPos) || !(level.getBlockEntity(readerPos) instanceof BlockEntityGateReader reader)
                || !readerId.equals(reader.equipmentId()) || !BlockBoothDesk.deskPos(readerPos, reader.getBlockState()).equals(desk.getBlockPos())) {
            return true; // The original controller is gone. Never remove a replacement lane.
        }
        if (PrefabService.authorize(BorderLinkData.get(level.getServer()), Authorization.actor(player), dimension, parts.keySet()).isPresent()) {
            return deny(player, "denied");
        }
        parts.remove(desk.getBlockPos());
        for (var other : ReaderIndex.near(level, readerPos, 24)) {
            if (other == reader || other.lane() == null) continue;
            parts.keySet().removeAll(other.lane().allBlocks());
            parts.keySet().removeAll(LaneSides.cells(other.lane(), other.getBlockPos()));
        }
        parts.entrySet().removeIf(e -> !matches(level, e.getKey(), e.getValue()));
        for (BlockPos pos : parts.keySet()) {
            if (!level.mayInteract(player, pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, level.getBlockState(pos), player))) {
                return deny(player, "denied");
            }
        }
        // Recheck after protection hooks and neighbour updates. Remove doors before the reader releases ownership.
        parts.forEach((pos, piece) -> {
            if (matches(level, pos, piece)) level.removeBlock(pos, false);
        });
        return true;
    }

    private boolean matches(ServerLevel level, BlockPos pos, Piece piece) {
        BlockState state = level.getBlockState(pos);
        return switch (piece.kind()) {
            case READER -> level.getBlockEntity(pos) instanceof BlockEntityGateReader reader && readerId.equals(reader.equipmentId());
            case DOOR -> state.is(Blocks.GATE_DOOR_BOOTH.get()) && state.getValue(BlockGateDoor.FACING) == facing
                    && level.getBlockEntity(pos) instanceof BlockEntityGateDoor door && readerId.equals(door.owner());
            case PARTITION -> piece.k() == 0 ? state.is(Blocks.GLASS_PARTITION.get()) : state == CheckpointPrefab.gateSide(piece, facing, spec);
            default -> state == CheckpointPrefab.cubicleState(piece, facing, spec);
        };
    }

    private static boolean deny(ServerPlayer player, String reason) {
        player.displayClientMessage(Component.translatable("borderlink.builder.remove." + reason), true);
        return false;
    }
}
