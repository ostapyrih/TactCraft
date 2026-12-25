package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import tactcraft.emulator.VideoCard;
import tactcraft.mod.radio.AnalyzerBlock;

/**
 * The power button at the front of a monitor or a spectrum analyser.
 *
 * @param pos the device
 * @param box relative to it, in blocks
 */
public record DeviceButton(BlockPos pos, AABB box) {
    /** In pixels, for models that face north. */
    private static final AABB MONO = new AABB(12.15, 3.3, 0.55, 13.55, 4.17, 0.95), COLOUR = new AABB(12.15, 2.6, 0.4, 13.35, 3.2, 0.85),
            ANALYZER = new AABB(11.45, 2.55, 0.7, 12.35, 3.42, 1.05);
    /** One need not hit it exactly. */
    private static final double MARGIN = 0.25;

    /** The button under the cross-hair, or null. The lower part of a monitor is in the block of its computer. */
    public static DeviceButton at(BlockGetter level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        if (level.getBlockState(pos).getBlock() instanceof PcCaseBlock pcCase && pcCase.hitsMonitor(pos, hit)) {
            pos = pos.above();
        }
        BlockState state = level.getBlockState(pos);
        AABB box = state.getBlock() instanceof AnalyzerBlock ? ANALYZER : !(state.getBlock() instanceof MonitorBlock monitor) ? null
                : (monitor.signal() == VideoCard.MDA ? MONO : COLOUR).move(0, state.getValue(MonitorBlock.ON_CASE) ? -MonitorBlock.DROP : 0, 0);
        if (box == null || hit.getDirection() != state.getValue(HorizontalDirectionalBlock.FACING)) {
            return null;
        }
        Direction left = hit.getDirection().getClockWise();
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(pos));
        double x = 8 + 16 * (at.x * left.getStepX() + at.z * left.getStepZ()), y = 16 * at.y;
        AABB area = box.inflate(MARGIN);
        return x < area.minX || x > area.maxX || y < area.minY || y > area.maxY ? null
                : new DeviceButton(pos, CaseFront.turned(box, hit.getDirection()));
    }
}
