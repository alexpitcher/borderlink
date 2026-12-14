package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.block.ConsoleBlock;
import io.github.alexpitcher.borderlink.block.ConsoleDesk;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.security.SecurityAlarm;
import io.github.alexpitcher.console.ConsoleLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@PrefixGameTestTemplate(false)
@GameTestHolder(Init.MOD_ID)
public class ConsoleGameTests {
    private static final String CP = "borderlink_example:borealis_to_aurelia";

    private static ConsoleDesk place(GameTestHelper h, BlockPos rel, Direction facing, ServerPlayer player) {
        var level = h.getLevel();
        var anchor = h.absolutePos(rel);
        var state = Blocks.CONSOLE.get().defaultBlockState().setValue(ConsoleBlock.FACING,facing);
        level.setBlockAndUpdate(anchor,state);
        state.getBlock().setPlacedBy(level,anchor,state,player,ItemStack.EMPTY);
        return (ConsoleDesk)level.getBlockEntity(anchor);
    }

    @GameTest(template = "empty")
    public static void rotatedDesksDismantleFromAnyCell(GameTestHelper h) {
        var p = LaneRig.mockPlayer(h);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            var desk = place(h,new BlockPos(5,2,5),facing,p);
            var frame = desk.layout();
            desk.configure("checkpoint:"+CP,"210");
            var saved = desk.saveWithoutMetadata();
            var same = new ConsoleDesk(desk.getBlockPos(),desk.getBlockState());
            same.load(saved);
            if (!same.identity().equals(desk.identity()) || !"210".equals(same.preset()) || !same.scope().equals(desk.scope()))
                h.fail("settings lost across save/load");
            var copy = new ConsoleDesk(desk.getBlockPos().east(4),desk.getBlockState());
            copy.load(saved);
            if (copy.identity().equals(desk.identity()) || !copy.scope().isEmpty()) h.fail("copied desk inherited a binding");
            for (var part : ConsoleLayout.Part.values()) {
                var state = h.getLevel().getBlockState(frame.at(part));
                if (!state.is(Blocks.CONSOLE.get()) || state.getValue(ConsoleBlock.PART) != part) h.fail("missing "+part);
            }
            h.getLevel().removeBlock(frame.at(ConsoleLayout.Part.MR),false);
            for (var part : ConsoleLayout.Part.values())
                if (h.getLevel().getBlockState(frame.at(part)).is(Blocks.CONSOLE.get())) h.fail("orphan "+part);
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 240)
    public static void sharedIncidentAndSeatAuthority(GameTestHelper h) {
        var lane = new LaneRig(h,Direction.EAST,1,CP);
        var passenger = lane.player();
        var doc = lane.give(passenger,"borealis");
        lane.data.passports().revoke(doc,h.getLevel().getGameTime(),"console test");
        var a = lane.player();
        var b = lane.player();
        String authority = lane.data.definitions().checkpoint(CP).orElseThrow().authorityCountryId();
        var admins = lane.data.territory().admins();
        admins.add(authority,a.getUUID(),"A");
        admins.add(authority,b.getUUID(),"B");
        var first = place(h,new BlockPos(2,2,2), Direction.SOUTH,a);
        var second = place(h,new BlockPos(7,2,8), Direction.NORTH,b);
        h.startSequence().thenWaitUntil(() -> {
            if (lane.reader().equipmentId() == null) h.fail("lane not registered");
        }).thenExecute(() -> {
            String target = "gate:"+lane.reader().equipmentId();
            first.configure(target,"012");
            second.configure(target,"210");
            first.sit(a);
            first.sit(b);
            if (!first.owns(a) || b.isPassenger()) h.fail("seat is not exclusive");
            second.sit(b);
            lane.tap(passenger);
        }).thenWaitUntil(() -> {
            if (!lane.reader().securityAlarmActive()) h.fail("expected physical alarm");
            if (!first.owns(a) || !second.owns(b)) h.fail("lost seat");
        }).thenExecute(() -> {
            UUID gate = lane.reader().equipmentId();
            var found = lane.data.ledger().query(Scope.ALL, EventQuery.all(0,1),
                    e -> gate.equals(e.equipmentId()) && SecurityAlarm.incidentKind(e).isPresent());
            if (found.total() != 1) h.fail("expected one refusal for this gate");
            var id = found.rows().get(0).id();
            int mount = a.getVehicle().getId();
            first.handle(a,mount,"mute",id);
            if (lane.data.ledger().acknowledged(id)) h.fail("mute acknowledged an incident");
            first.handle(a,mount,"ack",id);
            second.handle(b,b.getVehicle().getId(),"ack",id);
            if (!lane.data.ledger().acknowledged(id) || !lane.reader().securityAlarmActive()) h.fail("ACK changed physical output");
            long audits = lane.data.territory().audit().all().stream().filter(r -> r.summary().contains(id.toString())).count();
            if (audits != 1) h.fail("expected exactly one ACK audit across consoles");
            if (!first.getUpdateTag().isEmpty()) h.fail("private subscription in chunk data");
            var foreign = UUID.randomUUID();
            first.handle(a,mount,"gate",foreign);
            first.handle(a,mount,"maintenance",foreign);
            first.handle(a,mount,"confirm",foreign);
            if (lane.data.bms().opsOf(foreign) != BmsState.Ops.NORMAL) h.fail("unregistered gate changed");
            first.handle(a,mount,"gate",gate);
            first.handle(a,mount,"close",gate);
            if (lane.data.bms().opsOf(gate) != BmsState.Ops.NORMAL) h.fail("closed without confirmation");
            admins.remove(authority,a.getUUID());
            first.handle(a,mount,"confirm",gate);
            if (lane.data.bms().opsOf(gate) != BmsState.Ops.NORMAL || a.isPassenger()) h.fail("role revocation not enforced");
            h.getLevel().removeBlock(second.getBlockPos(),false);
            if (b.isPassenger()) h.fail("removed desk retained occupant");
        }).thenSucceed();
    }
}
