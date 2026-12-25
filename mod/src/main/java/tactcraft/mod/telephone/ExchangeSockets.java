package tactcraft.mod.telephone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import tactcraft.telephone.Exchange;

/** The 24 line sockets at the front of an exchange, four in a row, line 1 at the top left. In pixels as in the model. */
public final class ExchangeSockets {
    private static final int COLUMNS = 4;
    private static final double LEFT = 9.25, PITCH = 1.75, TOP = 13.9, ROW = 2.25, FACE = 0.28;
    static final double TRUNK_X = 8;
    /** The serial port at the back. */
    private static final double SERIAL_X = 4, SERIAL_Y = 3, BACK = 15;

    private ExchangeSockets() { }

    private static double x(int line) { return LEFT - PITCH * (line % COLUMNS); }

    private static double y(int line) { return TOP - ROW * (line / COLUMNS); }

    public static AABB box(int line) {
        return new AABB(x(line) - 0.6, y(line) - 0.45, FACE - 0.1, x(line) + 0.6, y(line) + 0.45, FACE + 0.2);
    }

    /** From pixels of a model that faces north to blocks from the corner. */
    public static Vec3 place(Direction facing, double x, double y, double z) {
        Direction right = facing.getClockWise(), back = facing.getOpposite();
        double side = (x - 8) / 16, depth = (z - 8) / 16;
        return new Vec3(0.5 + right.getStepX() * side + back.getStepX() * depth, y / 16,
                0.5 + right.getStepZ() * side + back.getStepZ() * depth);
    }

    /** Where the cable of a line goes in, in blocks from the corner. */
    public static Vec3 socket(Direction facing, int line) { return place(facing, x(line), y(line), FACE); }

    static Vec3 trunk(Direction facing) { return place(facing, TRUNK_X, SERIAL_Y, BACK); }

    public static Vec3 serial(Direction facing) { return place(facing, SERIAL_X, SERIAL_Y, BACK); }

    /** Whether the cross-hair is near the trunk socket at the back. */
    static boolean isTrunk(BlockGetter level, BlockHitResult hit) {
        Vec3 at = hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos()));
        Direction facing = level.getBlockState(hit.getBlockPos()).getValue(HorizontalDirectionalBlock.FACING);
        return hit.getDirection() == facing.getOpposite() && at.distanceTo(trunk(facing)) < 1.6 / 16;
    }

    /** The socket under the cross-hair, or -1. */
    public static int at(BlockGetter level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ExchangeBlock) || hit.getDirection() != state.getValue(HorizontalDirectionalBlock.FACING)) {
            return -1;
        }
        Direction right = hit.getDirection().getClockWise();
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(pos));
        double x = 8 + 16 * (at.x * right.getStepX() + at.z * right.getStepZ()), y = 16 * at.y;
        for (int line = 0; line < Exchange.LINES; line++) {
            AABB box = box(line);
            if (x >= box.minX && x <= box.maxX && y >= box.minY && y <= box.maxY) {
                return line;
            }
        }
        return -1;
    }
}
