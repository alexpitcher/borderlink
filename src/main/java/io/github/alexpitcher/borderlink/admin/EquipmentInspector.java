package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockBoothCanopy;
import io.github.alexpitcher.borderlink.block.BlockBoothCounter;
import io.github.alexpitcher.borderlink.block.BlockBoothDesk;
import io.github.alexpitcher.borderlink.block.BlockBoothFascia;
import io.github.alexpitcher.borderlink.block.BlockBoothWall;
import io.github.alexpitcher.borderlink.block.BlockCheckpointDisplay;
import io.github.alexpitcher.borderlink.block.BlockEGateWall;
import io.github.alexpitcher.borderlink.block.BlockEntityBoothDesk;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.BlockPassportKiosk;
import io.github.alexpitcher.borderlink.block.ReaderIndex;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.territory.Assignment;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.item.ItemCheckpointBuilder;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Contextual equipment inspection (#10) when right-clicking placed BorderLink checkpoint/kiosk blocks while holding
 * {@link ItemCheckpointBuilder} (without sneaking, since sneaking opens the builder chooser).
 *
 * <ul>
 *   <li>Authorized administrators of the governing country (or server operators) receive {@link GateDiagnosisText}
 *       findings + actionable fix guidance, equipment short ID, and configured game-clock opening hours.</li>
 *   <li>Non-administrators receive only public status (route + open/out-of-service) with no internal IDs or privilege leakage.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID)
public final class EquipmentInspector {

    private EquipmentInspector() {}

    /** True if {@code block} is a placed BorderLink lane, booth, or kiosk block that the Checkpoint Builder inspects rather than builds over. */
    public static boolean isInspectableBlock(Block block) {
        return block instanceof BlockGateReader
                || block instanceof BlockGateDoor
                || block instanceof BlockEGateWall
                || block instanceof BlockCheckpointDisplay
                || block instanceof BlockBoothDesk
                || block instanceof BlockBoothCounter
                || block instanceof BlockBoothFascia
                || block instanceof BlockBoothWall
                || block instanceof BlockBoothCanopy
                || block instanceof BlockPassportKiosk;
    }

    public static boolean isInspectable(Level level, BlockPos pos) {
        return level != null && pos != null && isInspectableBlock(level.getBlockState(pos).getBlock());
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        var player = event.getEntity();
        if (player == null || player.isShiftKeyDown()) return;
        if (!(event.getItemStack().getItem() instanceof ItemCheckpointBuilder)) return;
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        if (!isInspectable(level, pos)) return;

        event.setUseBlock(Event.Result.DENY);
        event.setUseItem(Event.Result.DENY);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));

        if (!level.isClientSide && event.getHand() == InteractionHand.MAIN_HAND
                && player instanceof ServerPlayer sp && level instanceof ServerLevel sl) {
            for (Component line : inspectLines(sp, sl, pos)) {
                sp.displayClientMessage(line, false);
            }
        }
    }

    /** Computes the chat lines for {@code viewer} inspecting placed equipment at {@code clicked}. */
    public static List<Component> inspectLines(ServerPlayer viewer, ServerLevel level, BlockPos clicked) {
        return inspectLines(Authorization.actor(viewer), level, clicked);
    }

    /** Computes the chat lines for {@code actor} inspecting placed equipment at {@code clicked}. */
    public static List<Component> inspectLines(TerritoryService.Actor actor, ServerLevel level, BlockPos clicked) {
        BorderLinkData data = BorderLinkData.get(level.getServer());

        if (level.getBlockEntity(clicked) instanceof BlockEntityPassportKiosk kiosk) {
            return inspectKiosk(data, actor, level, kiosk);
        }
        Optional<BlockEntityGateReader> reader = resolveReader(level, clicked);
        if (reader.isPresent()) {
            return inspectGate(data, actor, level, reader.get());
        }
        if (level.getBlockEntity(clicked) instanceof BlockEntityBoothDesk) {
            if (actor.any()) {
                return List.of(Component.translatable("borderlink.hint.booth_no_lane").withStyle(ChatFormatting.RED));
            }
            return List.of(Component.translatable("borderlink.inspect.public.out_of_service").withStyle(ChatFormatting.GRAY));
        }
        return List.of(Component.translatable("borderlink.inspect.public.out_of_service").withStyle(ChatFormatting.GRAY));
    }

    public static Optional<BlockEntityGateReader> resolveReader(Level level, BlockPos clicked) {
        if (level.getBlockEntity(clicked) instanceof BlockEntityGateReader direct) {
            return Optional.of(direct);
        }
        List<BlockEntityGateReader> near = ReaderIndex.near(level, clicked, 12);
        for (BlockEntityGateReader r : near) {
            var lane = r.lane();
            if (lane != null && (lane.allBlocks().contains(clicked)
                    || lane.allBlocks().contains(clicked.below())
                    || lane.allBlocks().contains(clicked.below(2)))) {
                return Optional.of(r);
            }
        }
        return near.stream()
                .filter(r -> r.getBlockPos().distManhattan(clicked) <= 4)
                .min(Comparator.comparingInt(r -> r.getBlockPos().distManhattan(clicked)));
    }

    private static List<Component> inspectGate(BorderLinkData data, TerritoryService.Actor actor, ServerLevel level, BlockEntityGateReader reader) {
        UUID eqId = reader.equipmentId();
        Equipment eq = eqId == null ? null : data.territory().equipment().get(eqId).orElse(null);
        Assignment a = eq == null ? null : BorderLinkServices.equipmentTypes().assign(
                data.territory().map(), eq, id -> data.definitions().country(id).isPresent());
        Checkpoint cp = reader.checkpointId().isEmpty() ? null : data.definitions().checkpoint(reader.checkpointId()).orElse(null);

        boolean canManage = canInspectGate(actor, a, cp);
        if (!canManage) {
            if (cp != null && reader.lane() != null
                    && reader.phase() != io.github.alexpitcher.borderlink.core.gate.GatePhase.OUT_OF_SERVICE) {
                String from = countryName(data, cp.fromCountryId());
                String to = countryName(data, cp.toCountryId());
                return List.of(Component.translatable("borderlink.inspect.public.gate_open", from, to)
                        .withStyle(ChatFormatting.GREEN));
            }
            return List.of(Component.translatable("borderlink.inspect.public.out_of_service").withStyle(ChatFormatting.GRAY));
        }

        BlockPos rp = reader.getBlockPos();
        String where = rp.getX() + ", " + rp.getY() + ", " + rp.getZ();
        List<Component> out = new ArrayList<>(GateDiagnosisText.lines(where, reader.diagnose(level)));
        String shortId = eqId == null ? "pending" : eqId.toString().substring(0, 8);
        String schedule = eqId == null ? "" : data.bms().scheduleOf(eqId).map(sc -> sc.text()).orElse("");
        if (schedule.isEmpty()) {
            out.add(Component.translatable("borderlink.inspect.gate_id", shortId).withStyle(ChatFormatting.GRAY));
        } else {
            out.add(Component.translatable("borderlink.inspect.gate_id_schedule", shortId, schedule).withStyle(ChatFormatting.GRAY));
        }
        return out;
    }

    private static List<Component> inspectKiosk(BorderLinkData data, TerritoryService.Actor actor, ServerLevel level, BlockEntityPassportKiosk kiosk) {
        String cid = kiosk.effectiveCountryId(level);
        boolean canManage = !cid.isEmpty() ? actor.canAdminister(cid) : actor.authorized();
        if (!canManage) {
            if (!cid.isEmpty()) {
                return List.of(Component.translatable("borderlink.inspect.public.kiosk", countryName(data, cid))
                        .withStyle(ChatFormatting.GREEN));
            }
            return List.of(Component.translatable("borderlink.inspect.public.out_of_service").withStyle(ChatFormatting.GRAY));
        }

        BlockPos kp = kiosk.getBlockPos();
        String where = kp.getX() + ", " + kp.getY() + ", " + kp.getZ();
        String shortId = kiosk.equipmentId() == null ? "pending" : kiosk.equipmentId().toString().substring(0, 8);
        List<Component> out = new ArrayList<>();
        out.add(Component.translatable("borderlink.inspect.kiosk_header", where).withStyle(ChatFormatting.BOLD));
        if (cid.isEmpty()) {
            out.add(Component.literal("\u2716 ").withStyle(ChatFormatting.RED)
                    .append(Component.translatable("borderlink.hint.outside").withStyle(ChatFormatting.WHITE)));
        } else {
            String modeKey = kiosk.countryId().isEmpty() ? "borderlink.inspect.kiosk_auto" : "borderlink.inspect.kiosk_manual";
            out.add(Component.literal("\u2714 ").withStyle(ChatFormatting.GREEN)
                    .append(Component.translatable(modeKey, countryName(data, cid)).withStyle(ChatFormatting.WHITE)));
        }
        out.add(Component.translatable("borderlink.inspect.gate_id", shortId).withStyle(ChatFormatting.GRAY));
        return out;
    }

    private static boolean canInspectGate(TerritoryService.Actor actor, Assignment a, Checkpoint cp) {
        if (actor.authorized()) return true;
        if (!actor.any()) return false;
        if (a instanceof Assignment.Crossing c && (actor.canAdminister(c.authority()) || actor.canAdminister(c.location()))) return true;
        if (a instanceof Assignment.Unassigned u && !u.location().isEmpty() && actor.canAdminister(u.location())) return true;
        return cp != null && (actor.canAdminister(cp.authorityCountryId())
                || actor.canAdminister(cp.fromCountryId())
                || actor.canAdminister(cp.toCountryId()));
    }

    private static String countryName(BorderLinkData data, String countryId) {
        if (io.github.alexpitcher.borderlink.core.territory.GateSetting.ANY_COUNTRY.equals(countryId)) return "any country";
        return data.definitions().country(countryId).map(Country::displayName).orElse(countryId);
    }
}
