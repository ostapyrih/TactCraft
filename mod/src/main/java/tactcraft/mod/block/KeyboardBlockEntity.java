package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;

/** The keyboard has a cord of its own with a round plug. */
public final class KeyboardBlockEntity extends PeripheralBlockEntity {
    public KeyboardBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.KEYBOARD_ENTITY.get(), pos, state);
    }

    @Override
    public Port port() { return Port.KEYBOARD; }

    KeyboardBlock.Kind kind() { return ((KeyboardBlock) getBlockState().getBlock()).kind(); }

    @Override
    boolean suits(PeripheralHost host) { return host instanceof PcCaseBlockEntity computer ? computer.type().takes(kind()) : kind() == KeyboardBlock.Kind.PS2; }

    @Override
    public int socket() { return kind() == KeyboardBlock.Kind.PS2 ? CaseBack.KEYBOARD_PS2 : CaseBack.KEYBOARD; }

    @Override
    public int cableLength() { return 3; }

    void serverTick() {
        if (level.getGameTime() % CHECK_INTERVAL == 0) {
            checkCable();
        }
    }
}
