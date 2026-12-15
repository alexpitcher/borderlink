package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.EquipmentInspector;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.block.BlockEntityPassportKiosk;
import io.github.alexpitcher.borderlink.core.gate.GateSchedule;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Contextual Checkpoint Builder equipment inspection (#10): authorized country administrators and operators receive
 * full diagnostics, equipment ID, and opening hours when inspecting any piece of a lane or kiosk, while non-admins
 * see only public status without internal IDs.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class BuilderInspectGameTests {

    private static final String AUR = "borderlink_example:aurelia";
    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";
    private static final int T = 900;

    private static String text(List<Component> lines) {
        return lines.stream().map(Component::getString).collect(Collectors.joining("\n"));
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void countryAdminInspectingDoorGetsGateDiagnosticsEquipmentIdAndScheduleWhileNonAdminSeesOnlyPublicStatus(GameTestHelper h) {
        LaneRig lane = TerritoryGameTests.rig(h, Direction.EAST, 1, BOR_TO_AUR);
        h.startSequence()
                .thenWaitUntil(() -> {
                    if (lane.reader().equipmentId() == null || lane.reader().lane() == null) h.fail("lane not ready");
                })
                .thenExecute(() -> {
                    UUID eqId = lane.reader().equipmentId();
                    String shortId = eqId.toString().substring(0, 8);
                    lane.data.bms().setSchedule(eqId, new GateSchedule(360, 1320));

                    // Inspecting via an upper door leaf resolves the owning reader
                    BlockPos upperDoor = lane.reader().lane().entryDoors().iterator().next().above();
                    var aurAdmin = new TerritoryService.Actor(UUID.randomUUID(), "aur-admin", false, Set.of(AUR));
                    String adminOut = text(EquipmentInspector.inspectLines(aurAdmin, h.getLevel(), upperDoor));
                    if (!adminOut.contains(shortId) || !adminOut.contains("06:00")) {
                        h.fail("expected country admin inspection to include shortId and schedule, got:\n" + adminOut);
                    }

                    // Non-admin sees only public route status and never the equipment short ID or internal checkpoint ID
                    var stranger = new TerritoryService.Actor(UUID.randomUUID(), "stranger", false, Set.of());
                    String publicOut = text(EquipmentInspector.inspectLines(stranger, h.getLevel(), upperDoor));
                    if (publicOut.contains(shortId) || publicOut.contains("borealis_to_aurelia") || !publicOut.contains("Open")) {
                        h.fail("expected non-admin inspection to show public Open status without internal IDs, got:\n" + publicOut);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void operatorInspectingUnconfiguredKioskGetsOutsideCountryFixAndBoundKioskShowsCountry(GameTestHelper h) {
        LaneRig.clearTestVolume(h);
        var data = BorderLinkData.get(h.getLevel().getServer());
        var example = io.github.alexpitcher.borderlink.data.ExampleData.load().definitions();
        var countries = new java.util.HashMap<>(data.definitions().countries());
        var checkpoints = new java.util.HashMap<>(data.definitions().checkpoints());
        countries.putAll(example.countries());
        checkpoints.putAll(example.checkpoints());
        data.setDefinitions(new io.github.alexpitcher.borderlink.core.model.Definitions(countries, checkpoints));

        BlockPos kp = h.absolutePos(new BlockPos(4, LaneRig.Y, 4));
        h.getLevel().setBlockAndUpdate(kp, Blocks.PASSPORT_KIOSK.get().defaultBlockState());
        var op = new TerritoryService.Actor(UUID.randomUUID(), "op", true, Set.of());
        var stranger = new TerritoryService.Actor(UUID.randomUUID(), "stranger", false, Set.of());

        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    String unconfigured = text(EquipmentInspector.inspectLines(op, h.getLevel(), kp));
                    if (!unconfigured.contains("outside every country")) {
                        h.fail("expected outside-country fix guidance for unconfigured kiosk, got:\n" + unconfigured);
                    }
                    String strangerUnconf = text(EquipmentInspector.inspectLines(stranger, h.getLevel(), kp));
                    if (!strangerUnconf.contains("Out of service")) {
                        h.fail("expected Out of service for unconfigured kiosk to non-admin, got:\n" + strangerUnconf);
                    }

                    BlockEntityPassportKiosk be = (BlockEntityPassportKiosk) h.getLevel().getBlockEntity(kp);
                    be.bind(AUR);
                    String boundAdmin = text(EquipmentInspector.inspectLines(op, h.getLevel(), kp));
                    String shortId = be.equipmentId().toString().substring(0, 8);
                    if (!boundAdmin.contains("Aurelia") || !boundAdmin.contains(shortId)) {
                        h.fail("expected bound kiosk inspection to show Aurelia and short ID, got:\n" + boundAdmin);
                    }
                    String boundPublic = text(EquipmentInspector.inspectLines(stranger, h.getLevel(), kp));
                    if (!boundPublic.contains("Aurelia") || boundPublic.contains(shortId)) {
                        h.fail("expected public kiosk inspection to show Aurelia without short ID, got:\n" + boundPublic);
                    }
                })
                .thenSucceed();
    }
}
