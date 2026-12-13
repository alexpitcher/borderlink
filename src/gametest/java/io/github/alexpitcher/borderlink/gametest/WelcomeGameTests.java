package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The national arrival welcome fires once for a newly committed ENTRY and never otherwise. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class WelcomeGameTests {

    private static final int T = 900;

    private static void cross(GameTestHelper h, String checkpoint, Direction f) {
        LaneRig lane = new LaneRig(h, f, 1, checkpoint);
        ServerPlayer p = lane.player();
        lane.give(p, "borealis");
        lane.moveTo(p, -4, 0);
        List<String> welcomes = new ArrayList<>();
        UUID me = p.getUUID();
        java.util.function.BiConsumer<UUID, String> obs = (who, country) -> { if (who.equals(me)) welcomes.add(country); };
        BlockEntityGateReader.WELCOME_OBSERVERS.add(obs);
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenWaitUntil(() -> { if (lane.entry() != DoorPhase.OPEN) h.fail("entry opens; " + lane.dbg(p)); })
                .thenExecute(() -> lane.moveTo(p, -1, 0))
                .thenWaitUntil(() -> { if (lane.exit() != DoorPhase.OPEN) h.fail("exit opens; " + lane.dbg(p)); })
                .thenExecute(() -> lane.moveTo(p, 3, 0))
                .thenWaitUntil(() -> { if (lane.crossingsOf(p) != 1) h.fail("crossing recorded"); })
                .thenIdle(5)
                .thenExecute(() -> {
                    BlockEntityGateReader.WELCOME_OBSERVERS.remove(obs);
                    var ev = lane.data.ledger().all().stream().filter(e -> e.playerId().equals(me)).reduce((a, b) -> b).orElse(null);
                    if (ev == null) h.fail("a cleared event exists");
                    int expected = ev.clearance() == Clearance.ENTRY ? 1 : 0;
                    if (welcomes.size() != expected) h.fail(checkpoint + " is " + ev.clearance() + ": expected " + expected + " welcome(s), got " + welcomes);
                    if (expected == 1 && !welcomes.get(0).equals(ev.toCountryId())) h.fail("the welcome is for the country just entered, not " + welcomes.get(0));
                    Init.LOGGER.info("[GameTest] welcome check {} -> clearance {} welcomes {}", checkpoint, ev.clearance(), welcomes);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T) public static void welcomeBorToAur(GameTestHelper h) { cross(h, "borderlink_example:borealis_to_aurelia", Direction.EAST); }
    @GameTest(template = "empty", timeoutTicks = T) public static void welcomeAurToBor(GameTestHelper h) { cross(h, "borderlink_example:aurelia_to_borealis", Direction.SOUTH); }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void refusalNeverWelcomes(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.WEST, 1, "borderlink_example:aurelia_citizens_only");
        ServerPlayer p = lane.player();
        lane.give(p, "borealis"); // not a citizen: refused
        lane.moveTo(p, -4, 0);
        List<String> welcomes = new ArrayList<>();
        UUID me = p.getUUID();
        java.util.function.BiConsumer<UUID, String> obs = (who, country) -> { if (who.equals(me)) welcomes.add(country); };
        BlockEntityGateReader.WELCOME_OBSERVERS.add(obs);
        h.startSequence()
                .thenExecute(() -> lane.tap(p))
                .thenIdle(60)
                .thenExecute(() -> {
                    BlockEntityGateReader.WELCOME_OBSERVERS.remove(obs);
                    if (!welcomes.isEmpty()) h.fail("a refused traveller is never welcomed: " + welcomes);
                    if (lane.crossingsOf(p) != 0) h.fail("and nothing crossed");
                })
                .thenSucceed();
    }
}
