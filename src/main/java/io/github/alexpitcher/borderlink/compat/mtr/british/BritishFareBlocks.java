package io.github.alexpitcher.borderlink.compat.mtr.british;

import io.github.alexpitcher.borderlink.Init;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * British fare-line equipment (#152), working through MTR's own fare system: London Underground-style entry, exit, bidirectional and
 * wide-access gates; National Rail-style entry, exit and wide-access gates; smartcard validators; ticket machines. Registered only when
 * MTR is installed (the fares are MTR's), in their own creative tab. Models: scripts/british_station/build.py.
 */
public final class BritishFareBlocks {

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, Init.MOD_ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, Init.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Init.MOD_ID);

    public static final List<String> IDS = List.of("lu_gate_entry", "lu_gate_exit", "lu_gate_bidirectional", "lu_gate_wide",
            "nr_gate_entry", "nr_gate_exit", "nr_gate_wide", "lu_card_validator", "nr_card_validator", "lu_ticket_machine", "nr_ticket_machine");

    private BritishFareBlocks() {}

    public static void register(IEventBus modBus) {
        if (!ModList.get().isLoaded("mtr")) return;
        gate("lu_gate_entry", true, false, 3);
        gate("lu_gate_exit", false, true, 3);
        gate("lu_gate_bidirectional", true, true, 3);
        gate("lu_gate_wide", true, true, 2.5);
        gate("nr_gate_entry", true, false, 3);
        gate("nr_gate_exit", false, true, 3);
        gate("nr_gate_wide", true, true, 2.5);
        block("lu_card_validator", () -> new Validator(props()));
        block("nr_card_validator", () -> new Validator(props()));
        block("lu_ticket_machine", () -> new TicketMachine(props()));
        block("nr_ticket_machine", () -> new TicketMachine(props()));
        TABS.register("british_fares", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.borderlink.british_fares"))
                .icon(() -> new ItemStack(ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation(Init.MOD_ID, "lu_gate_entry"))))
                .displayItems((p, out) -> IDS.forEach(id -> out.accept(ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation(Init.MOD_ID, id)))))
                .build());
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
    }

    private static void gate(String id, boolean enter, boolean exit, double cabinet) {
        block(id, () -> new Gate(props(), enter, exit, cabinet));
    }

    private static void block(String id, Supplier<Block> make) {
        RegistryObject<Block> b = BLOCKS.register(id, make);
        ITEMS.register(id, () -> new BlockItem(b.get(), new Item.Properties()));
    }

    private static BlockBehaviour.Properties props() {
        return BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion().sound(SoundType.METAL);
    }

    // ------------------------------------------------------------------------------------------------ gate

    public enum GateState implements StringRepresentable {
        CLOSED, PENDING, OPEN;

        @Override
        public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public static final EnumProperty<GateState> GATE = EnumProperty.create("gate", GateState.class);

    /**
     * A paddle gate in one block: cabinet on the left of the aisle (seen walking in), paddles across the middle. Walking into it on the
     * approach side asks MTR (charge on entry, settle on exit, or either for a bidirectional gate); the paddles open for MTR's
     * result and close behind the passenger or after two seconds, as MTR's own barrier does.
     */
    public static final class Gate extends HorizontalDirectionalBlock {
        private final boolean enter, exit;
        /** Which way each passenger at an open gate is walking (+1 along the facing, -1 against it), by gate position. Server only. */
        private final java.util.Map<BlockPos, Integer> heading = new java.util.concurrent.ConcurrentHashMap<>();
        private final VoxelShape[] cabinet = new VoxelShape[4], closed = new VoxelShape[4];

        Gate(Properties p, boolean enter, boolean exit, double cab) {
            super(p);
            this.enter = enter;
            this.exit = exit;
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(GATE, GateState.CLOSED));
            for (Direction d : Direction.Plane.HORIZONTAL) {
                VoxelShape c = Shapes.or(turned(0, 0, 1, cab, 14, 15, d), turned(15, 0, 6, 16, 14, 10, d));
                cabinet[d.get2DDataValue()] = c;
                closed[d.get2DDataValue()] = Shapes.or(c, turned(cab, 0, 7.5, 15, 24, 8.5, d));   // 1.5 high, so it cannot be jumped
            }
        }

        public boolean entrance() { return enter; }

        public boolean exit() { return exit; }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, GATE); }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext c) {
            return defaultBlockState().setValue(FACING, c.getHorizontalDirection());   // passengers walk the way the placer faced
        }

        @Override
        public VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) {
            return Shapes.or(cabinet[s.getValue(FACING).get2DDataValue()], s.getValue(GATE) != GateState.OPEN
                    ? turned(3, 0, 7.5, 15, 14, 8.5, s.getValue(FACING)) : Shapes.empty());
        }

        @Override
        public VoxelShape getCollisionShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) {
            int i = s.getValue(FACING).get2DDataValue();
            return s.getValue(GATE) == GateState.OPEN ? cabinet[i] : closed[i];   // shut while MTR decides, too
        }

        /** How far past the paddles (block units, positive = beyond them in the walking direction). */
        static double along(BlockState s, BlockPos pos, Vec3 at) {
            Direction f = s.getValue(FACING);
            return (at.x - pos.getX() - 0.5) * f.getStepX() + (at.z - pos.getZ() - 0.5) * f.getStepZ();
        }

        @Override
        public void entityInside(BlockState s, Level level, BlockPos at, Entity e) {
            if (!(level instanceof ServerLevel server) || !(e instanceof Player player)) return;
            BlockPos pos = at.immutable();   // the game passes a reused mutable position; MTR answers later
            double past = along(s, pos, e.position());
            switch (s.getValue(GATE)) {
                case OPEN -> {   // shut behind them once they are past the paddles in the way they came
                    if (past * heading.getOrDefault(pos, 1) > 0.45) set(server, pos, GateState.OPEN, GateState.CLOSED);
                }
                case PENDING -> { }   // MTR is deciding
                case CLOSED -> {
                    if ((past > 0 && !(enter && exit)) || level.getBlockTicks().hasScheduledTick(pos, this)) return;   // wrong side, or just refused
                    level.setBlock(pos, s.setValue(GATE, GateState.PENDING), 3);
                    heading.put(pos, past < 0 ? 1 : -1);
                    // MTR answers from its own messaging callback: act on its answer on the server thread
                    MtrFares.gate(level, pos, player, enter, exit, r -> server.getServer().execute(() -> {
                        boolean ok = r != MtrFares.Result.CLOSED;
                        if (set(server, pos, GateState.PENDING, ok ? GateState.OPEN : GateState.CLOSED))
                            server.scheduleTick(pos, this, ok ? 40 : 20);   // close after 2 s; after a refusal, wait 1 s before asking again
                    }));
                }
            }
        }

        /** Moves the gate from {@code from} to {@code to}; false if it was not in {@code from} (broken, replaced, already moved on). */
        private boolean set(ServerLevel level, BlockPos pos, GateState from, GateState to) {
            BlockState now = level.getBlockState(pos);
            if (!now.is(this) || now.getValue(GATE) != from) return false;
            level.setBlock(pos, now.setValue(GATE, to), 3);
            return true;
        }

        @Override
        public void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource r) {
            if (s.getValue(GATE) != GateState.CLOSED) level.setBlock(pos, s.setValue(GATE, GateState.CLOSED), 3);
        }

        @Override
        public void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moving) {
            if (s.getValue(GATE) != GateState.CLOSED && level instanceof ServerLevel server) server.scheduleTick(pos, this, 40);   // never stuck open after a reload
        }

        @Override
        public List<ItemStack> getDrops(BlockState s, LootParams.Builder b) { return List.of(new ItemStack(this)); }
    }

    // ------------------------------------------------------------------------------------------------ validator, ticket machine

    /** A standalone smartcard validator: touch in or out (MTR's ticket processor, both ways), the head lights for MTR's answer. */
    public static final class Validator extends HorizontalDirectionalBlock {
        private static final VoxelShape SHAPE = Block.box(4.5, 0, 4.5, 11.5, 19.5, 11.5);

        Validator(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection()); }   // front faces the placer

        @Override
        public VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return SHAPE; }

        @Override
        public InteractionResult use(BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (!level.isClientSide) MtrFares.validate(level, pos, player, r -> {});
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public List<ItemStack> getDrops(BlockState s, LootParams.Builder b) { return List.of(new ItemStack(this)); }
    }

    /** A ticket machine: opens MTR's ticket machine (balance, top-up). */
    public static final class TicketMachine extends HorizontalDirectionalBlock {
        TicketMachine(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection()); }   // front faces the placer

        @Override
        public VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) {
            return turned(1, 0, 3, 15, 28, 15, s.getValue(FACING));
        }

        @Override
        public InteractionResult use(BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (player instanceof ServerPlayer sp) MtrFares.openTicketMachine(sp);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public List<ItemStack> getDrops(BlockState s, LootParams.Builder b) { return List.of(new ItemStack(this)); }
    }

    /** A box given for a block facing north, turned to face {@code d} (as the blockstate turns the model: y 0/90/180/270). */
    static VoxelShape turned(double x1, double y1, double z1, double x2, double y2, double z2, Direction d) {
        return switch (d) {
            case EAST -> Block.box(16 - z2, y1, x1, 16 - z1, y2, x2);
            case SOUTH -> Block.box(16 - x2, y1, 16 - z2, 16 - x1, y2, 16 - z1);
            case WEST -> Block.box(z1, y1, 16 - x2, z2, y2, 16 - x1);
            default -> Block.box(x1, y1, z1, x2, y2, z2);
        };
    }
}
