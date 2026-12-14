package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Init;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** TEMPORARY diagnostic for issue #93: many concurrent copies of the dirty-marking test with a per-tick history. Not to be committed. */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class Diag93GameTests {

    private static final String BOR_TO_AUR = "borderlink_example:borealis_to_aurelia";

    private static void body(GameTestHelper h) {
        LaneRig lane = new LaneRig(h, Direction.EAST, 1, BOR_TO_AUR);
        ServerPlayer p = lane.player();
        StringBuilder hist = new StringBuilder();
        var pos = h.absolutePos(lane.readerRel);
        Object[] chunk = new Object[1];
        Runnable rec = () -> {
            var c = h.getLevel().getChunkAt(pos);
            hist.append(" [srv=").append(h.getLevel().getServer().getTickCount()).append(" gt=").append(h.getLevel().getGameTime()).append(" tick=").append(h.getTick()).append(" unsaved=").append(c.isUnsaved())
                .append(" chunk=").append(System.identityHashCode(c)).append(chunk[0] == c ? "" : "(CHANGED)").append(" ").append(lane.dbg()).append("]");
        };
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    chunk[0] = h.getLevel().getChunkAt(pos);
                    h.getLevel().getChunkAt(pos).setUnsaved(false);
                    hist.append("tap@").append(h.getLevel().getGameTime());
                    lane.tap(p);
                    rec.run();
                })
                .thenIdle(1).thenExecute(rec::run)
                .thenIdle(1).thenExecute(rec::run)
                .thenIdle(1)
                .thenExecute(() -> {
                    rec.run();
                    if (!h.getLevel().getChunkAt(pos).isUnsaved()) {
                        System.out.println("[DIAG93] FAIL " + hist);
                        h.fail("controller change did not mark the chunk unsaved: " + hist);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty00(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty01(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty02(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty03(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty04(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty05(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty06(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty07(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty08(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty09(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty10(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty11(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty12(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty13(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty14(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty15(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty16(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty17(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty18(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty19(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty20(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty21(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty22(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty23(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty24(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty25(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty26(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty27(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty28(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty29(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty30(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty31(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty32(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty33(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty34(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty35(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty36(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty37(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty38(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty39(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty40(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty41(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty42(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty43(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty44(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty45(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty46(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty47(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty48(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty49(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty50(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty51(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty52(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty53(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty54(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty55(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty56(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty57(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty58(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty59(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty60(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty61(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty62(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty63(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty64(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty65(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty66(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty67(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty68(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty69(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty70(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty71(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty72(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty73(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty74(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty75(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty76(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty77(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty78(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty79(GameTestHelper h) { body(h); }
}
