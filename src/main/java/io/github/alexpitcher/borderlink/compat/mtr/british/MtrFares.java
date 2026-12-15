package io.github.alexpitcher.borderlink.compat.mtr.british;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.mtr.mapping.holder.PlayerEntity;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.holder.World;
import org.mtr.mod.SoundEvents;
import org.mtr.mod.data.TicketSystem;
import org.mtr.mod.packet.PacketOpenTicketMachineScreen;

/**
 * The only class that touches MTR: MTR's own fare engine ({@link TicketSystem#passThrough}, the code behind MTR's ticket barriers and
 * processors, with its balance, zones, concessions and fines) and MTR's ticket machine screen. Loaded only when MTR is installed.
 */
final class MtrFares {

    /** What MTR decided: open (paid), open for a concession, or stay shut. */
    enum Result { OPEN, OPEN_CONCESSIONARY, CLOSED }

    private MtrFares() {}

    /** A ticket gate: MTR charges on the way in, settles on the way out; a bidirectional gate lets MTR decide which. */
    static void gate(Level level, BlockPos pos, Player player, boolean enter, boolean exit, Consumer<Result> then) {
        TicketSystem.passThrough(new World(level), new org.mtr.mapping.holder.BlockPos(pos.immutable()), new PlayerEntity(player), enter, exit,
                SoundEvents.TICKET_BARRIER.get(), SoundEvents.TICKET_BARRIER_CONCESSIONARY.get(),
                SoundEvents.TICKET_BARRIER.get(), SoundEvents.TICKET_BARRIER_CONCESSIONARY.get(), null, false,
                open -> then.accept(map(open)));
    }

    /** A validator (MTR's ticket processor): touch in or out without a gate. */
    static void validate(Level level, BlockPos pos, Player player, Consumer<Result> then) {
        TicketSystem.passThrough(new World(level), new org.mtr.mapping.holder.BlockPos(pos.immutable()), new PlayerEntity(player), true, true,
                SoundEvents.TICKET_PROCESSOR_ENTRY.get(), SoundEvents.TICKET_PROCESSOR_ENTRY_CONCESSIONARY.get(),
                SoundEvents.TICKET_PROCESSOR_EXIT.get(), SoundEvents.TICKET_PROCESSOR_EXIT_CONCESSIONARY.get(),
                SoundEvents.TICKET_PROCESSOR_FAIL.get(), true, open -> then.accept(map(open)));
    }

    /** MTR's ticket machine: shows the balance and sells credit for emeralds. */
    static void openTicketMachine(ServerPlayer player) {
        org.mtr.mod.Init.REGISTRY.sendPacketToClient(new ServerPlayerEntity(player),
                new PacketOpenTicketMachineScreen(TicketSystem.getBalance(new World(player.level()), new PlayerEntity(player))));
    }

    private static Result map(TicketSystem.EnumTicketBarrierOpen open) {
        return switch (open) {
            case OPEN -> Result.OPEN;
            case OPEN_CONCESSIONARY -> Result.OPEN_CONCESSIONARY;
            default -> Result.CLOSED;
        };
    }
}
