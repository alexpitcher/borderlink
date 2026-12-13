package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

import static io.github.alexpitcher.borderlink.gametest.TerminalRig.BOR_TO_AUR;

/**
 * Facilities on real controllers: the lane number a facility gives a gate is what its overhead sign shows, a manual label still
 * wins, a copied label is never shown twice in one facility, and removing a gate frees its place. The tests join gates to a facility
 * of their own: in the shared GameTest world other tests' gates stand within a facility's reach, so automatic grouping is covered
 * with controlled coordinates in {@code FacilityAssignerTest}.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class FacilityGameTests {

    private static final int T = 300;
    private static final int Y = LaneRig.Y;
    private static final String AUR = "borderlink_example:aurelia";

    private static BlockPos p(int x, int z) { return new BlockPos(x, Y, z); }

    private static String dim(GameTestHelper h) { return EquipmentSync.dimensionOf(h.getLevel()); }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void aLanesNumberIsWhatItsSignShowsAndAManualLabelWins(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        var a = t.lane(p(2, 1), Direction.SOUTH, 2, false, true, BOR_TO_AUR);
        var b = t.lane(p(5, 1), Direction.SOUTH, 2, false, true, BOR_TO_AUR);
        h.startSequence().thenWaitUntil(() -> {
            if (t.reader(a.reader()).equipmentId() == null || t.reader(b.reader()).equipmentId() == null || t.reader(a.reader()).lane() == null || t.reader(b.reader()).lane() == null)
                h.fail("both lanes are registered and valid");
        }).thenExecute(() -> {
            var fac = t.data.territory().facilities();
            var f = fac.create(AUR, dim(h), "Test hall " + UUID.randomUUID().toString().substring(0, 8), false, UUID::randomUUID);
            fac.join(t.reader(a.reader()).equipmentId(), f.id());
            fac.join(t.reader(b.reader()).equipmentId(), f.id());
            check(h, t.reader(a.reader()).overheadInfo().lane(), "1", "first lane's number");
            check(h, t.reader(b.reader()).overheadInfo().lane(), "2", "second lane's number");

            t.reader(a.reader()).setLaneLabel("B2");
            check(h, t.reader(a.reader()).overheadInfo().lane(), "B2", "an administrator's label wins");
            check(h, t.reader(b.reader()).overheadInfo().lane(), "2", "the other lane keeps its number");

            t.reader(b.reader()).setLaneLabel("B2");                      // the same label twice in one facility is shown on neither
            check(h, t.reader(a.reader()).overheadInfo().lane(), "", "a duplicated label is not shown (first)");
            check(h, t.reader(b.reader()).overheadInfo().lane(), "", "a duplicated label is not shown (second)");

            t.reader(b.reader()).setLaneLabel("");                        // back to its number: it no longer clashes
            check(h, t.reader(a.reader()).overheadInfo().lane(), "B2", "unique again");
            check(h, t.reader(b.reader()).overheadInfo().lane(), "2", "number again");

            t.reader(a.reader()).setLaneLabel("2");                       // a label that equals another lane's NUMBER is also a clash
            check(h, t.reader(a.reader()).overheadInfo().lane(), "", "a label equal to a neighbour's number is not shown");
            check(h, t.reader(b.reader()).overheadInfo().lane(), "2", "the numbered lane still shows its number");
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = T)
    public static void removingAGateFreesItsPlaceInTheFacility(GameTestHelper h) {
        TerminalRig t = new TerminalRig(h);
        var a = t.lane(p(2, 1), Direction.SOUTH, 2, false, true, BOR_TO_AUR);
        var b = t.lane(p(5, 1), Direction.SOUTH, 2, false, true, BOR_TO_AUR);
        var holder = new UUID[2];
        h.startSequence().thenWaitUntil(() -> {
            if (t.reader(a.reader()).equipmentId() == null || t.reader(b.reader()).equipmentId() == null) h.fail("registered");
        }).thenExecute(() -> {
            var fac = t.data.territory().facilities();
            var f = fac.create(AUR, dim(h), "Auto " + UUID.randomUUID().toString().substring(0, 8), true, UUID::randomUUID);
            holder[0] = t.reader(a.reader()).equipmentId();
            holder[1] = t.reader(b.reader()).equipmentId();
            fac.join(holder[0], f.id());
            fac.join(holder[1], f.id());
            h.setBlock(a.reader(), Blocks.AIR);
        }).thenIdle(5).thenExecute(() -> {
            var fac = t.data.territory().facilities();
            if (fac.membershipOf(holder[0]).isPresent()) h.fail("a removed gate leaves its facility");
            if (fac.membershipOf(holder[1]).orElseThrow().number() != 2) h.fail("the others keep their numbers");
            h.setBlock(b.reader(), Blocks.AIR);
        }).thenIdle(5).thenExecute(() -> {
            if (t.data.territory().facilities().membershipOf(holder[1]).isPresent()) h.fail("removed too");
            if (t.data.territory().facilities().all().stream().anyMatch(f -> f.name().startsWith("Auto ") && t.data.territory().facilities().membersOf(f.id()).isEmpty()))
                h.fail("an automatic facility with no lanes is removed");
        }).thenSucceed();
    }

    private static void check(GameTestHelper h, String actual, String expected, String what) {
        if (!expected.equals(actual)) h.fail(what + ": expected '" + expected + "' but the sign shows '" + actual + "'");
    }
}
