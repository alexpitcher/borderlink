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
    public static void dirty000(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty001(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty002(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty003(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty004(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty005(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty006(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty007(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty008(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty009(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty010(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty011(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty012(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty013(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty014(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty015(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty016(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty017(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty018(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty019(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty020(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty021(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty022(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty023(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty024(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty025(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty026(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty027(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty028(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty029(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty030(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty031(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty032(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty033(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty034(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty035(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty036(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty037(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty038(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty039(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty040(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty041(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty042(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty043(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty044(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty045(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty046(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty047(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty048(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty049(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty050(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty051(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty052(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty053(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty054(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty055(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty056(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty057(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty058(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty059(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty060(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty061(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty062(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty063(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty064(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty065(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty066(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty067(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty068(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty069(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty070(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty071(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty072(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty073(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty074(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty075(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty076(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty077(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty078(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty079(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty080(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty081(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty082(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty083(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty084(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty085(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty086(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty087(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty088(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty089(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty090(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty091(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty092(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty093(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty094(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty095(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty096(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty097(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty098(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty099(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty100(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty101(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty102(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty103(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty104(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty105(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty106(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty107(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty108(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty109(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty110(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty111(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty112(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty113(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty114(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty115(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty116(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty117(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty118(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty119(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty120(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty121(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty122(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty123(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty124(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty125(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty126(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty127(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty128(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty129(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty130(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty131(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty132(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty133(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty134(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty135(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty136(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty137(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty138(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty139(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty140(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty141(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty142(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty143(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty144(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty145(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty146(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty147(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty148(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty149(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty150(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty151(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty152(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty153(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty154(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty155(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty156(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty157(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty158(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty159(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty160(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty161(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty162(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty163(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty164(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty165(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty166(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty167(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty168(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty169(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty170(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty171(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty172(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty173(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty174(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty175(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty176(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty177(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty178(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty179(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty180(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty181(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty182(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty183(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty184(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty185(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty186(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty187(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty188(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty189(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty190(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty191(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty192(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty193(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty194(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty195(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty196(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty197(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty198(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty199(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty200(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty201(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty202(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty203(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty204(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty205(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty206(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty207(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty208(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty209(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty210(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty211(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty212(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty213(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty214(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty215(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty216(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty217(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty218(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty219(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty220(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty221(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty222(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty223(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty224(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty225(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty226(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty227(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty228(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty229(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty230(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty231(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty232(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty233(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty234(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty235(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty236(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty237(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty238(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty239(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty240(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty241(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty242(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty243(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty244(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty245(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty246(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty247(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty248(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty249(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty250(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty251(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty252(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty253(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty254(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty255(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty256(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty257(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty258(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty259(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty260(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty261(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty262(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty263(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty264(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty265(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty266(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty267(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty268(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty269(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty270(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty271(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty272(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty273(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty274(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty275(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty276(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty277(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty278(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty279(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty280(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty281(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty282(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty283(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty284(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty285(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty286(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty287(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty288(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty289(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty290(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty291(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty292(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty293(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty294(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty295(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty296(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty297(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty298(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty299(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty300(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty301(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty302(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty303(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty304(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty305(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty306(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty307(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty308(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty309(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty310(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty311(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty312(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty313(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty314(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty315(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty316(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty317(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty318(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty319(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty320(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty321(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty322(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty323(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty324(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty325(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty326(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty327(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty328(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty329(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty330(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty331(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty332(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty333(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty334(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty335(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty336(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty337(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty338(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty339(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty340(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty341(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty342(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty343(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty344(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty345(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty346(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty347(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty348(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty349(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty350(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty351(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty352(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty353(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty354(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty355(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty356(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty357(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty358(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty359(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty360(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty361(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty362(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty363(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty364(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty365(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty366(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty367(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty368(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty369(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty370(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty371(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty372(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty373(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty374(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty375(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty376(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty377(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty378(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty379(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty380(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty381(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty382(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty383(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty384(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty385(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty386(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty387(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty388(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty389(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty390(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty391(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty392(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty393(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty394(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty395(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty396(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty397(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty398(GameTestHelper h) { body(h); }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void dirty399(GameTestHelper h) { body(h); }
}
