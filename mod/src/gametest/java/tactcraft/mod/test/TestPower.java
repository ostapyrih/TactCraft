package tactcraft.mod.test;

import com.ostapyrih.voltcraft.block.VoltcraftBlocks;
import com.ostapyrih.voltcraft.block.creative.CreativeGeneratorBlock;
import com.ostapyrih.voltcraft.block.entity.creative.CreativeGeneratorBlockEntity;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

/** A 230 V outlet for the tests. Does nothing without VoltCraft. */
final class TestPower {
    private TestPower() { }

    static boolean exists() { return ModList.get().isLoaded("voltcraft"); }

    /** Wires a generator to the back and the switch side of a computer. */
    static void connect(Level level, BlockPos computer, Direction facing) {
        if (exists()) {
            Outlet.connect(level, computer, facing);
        }
    }

    static void setVolts(Level level, BlockPos computer, Direction facing, double volts) {
        Outlet.generator(level, computer, facing).setVoltage(volts);
    }

    /** Apart, so that VoltCraft classes load only when they exist. */
    private static final class Outlet {
        private static BlockPos at(BlockPos computer, Direction facing, int side, int back) {
            return computer.relative(facing.getCounterClockWise(), side).relative(facing.getOpposite(), back);
        }

        static CreativeGeneratorBlockEntity generator(Level level, BlockPos computer, Direction facing) {
            return (CreativeGeneratorBlockEntity) level.getBlockEntity(at(computer, facing, 2, 1));
        }

        static void connect(Level level, BlockPos computer, Direction facing) {
            level.setBlockAndUpdate(at(computer, facing, 2, 1), VoltcraftBlocks.CREATIVE_GENERATOR.defaultBlockState()
                    .setValue(CreativeGeneratorBlock.FACING, facing));
            Stream.of(at(computer, facing, 1, 0), at(computer, facing, 2, 0),
                    at(computer, facing, 2, 2), at(computer, facing, 1, 2), at(computer, facing, 0, 2),
                    at(computer, facing, 0, 1)).forEach(wire ->
                    level.setBlockAndUpdate(wire, VoltcraftBlocks.CABLE_COPPER_BARE.defaultBlockState()));
            CreativeGeneratorBlockEntity generator = generator(level, computer, facing);
            generator.setVoltage(230);
            generator.setFrequency(50);
            generator.setEnabled(true);
        }
    }
}
