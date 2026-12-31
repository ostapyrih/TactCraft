package tactcraft.mod.tv;

import net.minecraft.core.BlockPos;

/** Whatever has a picture for a television. The television remembers its cables; a source only knows who has taken its socket. */
public interface AvSource {
    BlockPos getBlockPos();

    boolean hasSocket(TvInput kind);

    /** The television at this socket, or null. */
    BlockPos television(TvInput kind);

    /** That at the yellow socket, or null. */
    default BlockPos television() { return television(TvInput.RCA); }

    /** Whether the cable with the yellow plug brings the sound too, and so needs the white and the red socket. */
    default boolean hasSound() { return false; }

    /** Returns false when another television has the socket. */
    boolean attachTelevision(TvInput kind, BlockPos television);
}
