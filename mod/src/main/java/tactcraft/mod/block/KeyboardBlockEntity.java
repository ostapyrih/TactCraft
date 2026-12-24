package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;

/** The keyboard has a cord of its own with a round five-pin DIN plug. */
public final class KeyboardBlockEntity extends PeripheralBlockEntity {
    public KeyboardBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.KEYBOARD_ENTITY.get(), pos, state);
    }

    @Override
    public Port port() { return Port.KEYBOARD; }

    @Override
    public int cableLength() { return 3; }

    void serverTick() {
        if (level.getGameTime() % CHECK_INTERVAL == 0) {
            checkCable();
        }
    }
}
