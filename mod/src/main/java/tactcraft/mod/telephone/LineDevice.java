package tactcraft.mod.telephone;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** A block entity at the end of a telephone line: a telephone or a modem. */
public sealed interface LineDevice permits PhoneBlockEntity, PhoneModemBlockEntity {
    Line link();

    /** Whether current flows in the line, so that the exchange notices this device. */
    boolean isOffHook();

    BlockPos getBlockPos();

    BlockState getBlockState();

    Level getLevel();

    /** The exchange that the cable goes to, or null. */
    default BlockPos exchangePos() { return link().exchangePos(); }

    /** The socket there, from 0. */
    default int line() { return link().socket(); }
}
