package tactcraft.mod.tv;

import net.minecraft.core.BlockPos;

/** Whatever has a picture for a television. The television remembers its cables; a source only knows who has taken its socket. */
public interface AvSource {
    BlockPos getBlockPos();

    boolean hasSocket(TvInput kind);

    /** The television at its socket, or null. */
    BlockPos television();

    /** Returns false when another television has the socket. */
    boolean attachTelevision(BlockPos television);
}
