package tactcraft.mod.radio;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.block.AntennaBlock;
import tactcraft.radio.Antenna;
import tactcraft.radio.Point;

/**
 * An antenna and the cable to it, as a radio remembers them.
 *
 * @param cable its length in blocks
 */
public record Mount(BlockPos pos, AntennaBlock.Kind kind, Direction facing, double cable) {
    /** Thin cable on 145 MHz, dB per block. */
    private static final double LOSS = 0.15;
    /** How much less the thick cable of cell antennas loses. */
    private static final double THICK = 0.25;

    public static final Codec<Mount> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("pos").forGetter(Mount::pos),
            AntennaBlock.Kind.CODEC.fieldOf("kind").forGetter(Mount::kind),
            Direction.CODEC.fieldOf("facing").forGetter(Mount::facing),
            Codec.DOUBLE.fieldOf("cable").forGetter(Mount::cable)).apply(i, Mount::new));

    /** The antenna on this block, or null. */
    public static Mount of(Level level, BlockPos antenna, BlockPos radio) {
        BlockState state = level.getBlockState(antenna);
        return state.getBlock() instanceof AntennaBlock block
                ? new Mount(antenna.immutable(), block.kind(), state.getValue(HorizontalDirectionalBlock.FACING), Math.sqrt(antenna.distSqr(radio))) : null;
    }

    public Antenna antenna(double mhz) { return kind.antenna(facing, mhz, (kind.isCell() ? THICK : 1) * LOSS * cable * Math.sqrt(mhz / 145)); }

    public Point point() { return Airwaves.point(pos); }
}
