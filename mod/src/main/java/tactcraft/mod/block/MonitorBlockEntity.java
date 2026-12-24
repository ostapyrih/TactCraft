package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;

/** Holds nothing: it exists so that the client can draw the picture. */
public final class MonitorBlockEntity extends BlockEntity {
    public MonitorBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.MONITOR_ENTITY.get(), pos, state);
    }
}
