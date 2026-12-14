package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.BlockEntityTypes;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** The security ceiling light: an ordinary white luminaire whose diffuser turns red and flashes while its bound lane or checkpoint has an incident. No sound of its own. */
public final class BlockEntitySecurityLight extends BlockEntitySecurityVisual {

    public BlockEntitySecurityLight(BlockPos pos, BlockState state) {
        super(BlockEntityTypes.SECURITY_LIGHT.get(), pos, state);
    }

    @Override
    protected String equipmentType() { return BuiltinEquipmentTypes.SECURITY_LIGHT; }

    @Override
    protected BooleanProperty activeProperty() { return BlockSecurityCeilingLight.ACTIVE; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BlockEntitySecurityLight be) {
        if (!(level instanceof ServerLevel sl)) return;
        be.ensureIdentity(sl);
        if (sl.getGameTime() % 2 != Math.floorMod(pos.asLong(), 2)) return;   // spread over two ticks
        be.updateVisual(sl, state);
    }
}
