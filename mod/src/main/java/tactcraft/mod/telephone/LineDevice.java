package tactcraft.mod.telephone;

import net.minecraft.core.BlockPos;

/** A block entity at the end of a telephone line: a telephone or a modem. */
public sealed interface LineDevice extends WirePoint permits PhoneBlockEntity, PhoneModemBlockEntity {
    Line link();

    /** Whether current flows in the line, so that the exchange notices this device. */
    boolean isOffHook();

    /** The exchange at the other end of the line, or null when the line does not reach one. */
    default BlockPos exchangePos() { return link().exchangePos(); }

    /** The socket there, from 0. */
    default int line() { return link().socket(); }

    @Override
    default Wires wires() { return link().wires(); }

    @Override
    default int choose(Wire wire, int pointed, WirePoint from) { return wire == Wire.SINGLE && wires().get(0) == null ? 0 : -1; }

    @Override
    default Core through(int port, int core) { return null; }

    @Override
    default void wiresChanged() { link().changed(); }
}
