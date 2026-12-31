package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;

/** A mouse with a small round plug. The keyboard controller of the computer reads it. */
public final class MouseBlockEntity extends PeripheralBlockEntity {
    public MouseBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.MOUSE_ENTITY.get(), pos, state);
    }

    @Override
    public Port port() { return Port.MOUSE; }

    @Override
    boolean suits(PeripheralHost host) { return !(host instanceof PcCaseBlockEntity computer) || computer.type().hasPs2(); }

    @Override
    public int socket() { return CaseBack.MOUSE; }

    @Override
    public int cableLength() { return 3; }

    void serverTick() {
        if (level.getGameTime() % CHECK_INTERVAL == 0) {
            checkCable();
        }
    }
}
