package tactcraft.mod.block;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** What one can press or grab at the front of an XT case. All boxes are in pixels, for a model that faces north. */
public enum CaseFront {
    POWER(-1, 13.9, 0.9, 15.3, 2.3, new AABB(14.15, 1.17, -0.05, 14.9, 2.35, 0.4)),
    EJECT_A(0, 6.2, 1.1, 8.4, 2.0, new AABB(6.4, 1.35, -0.05, 8.15, 1.95, 0.4)),
    EJECT_B(1, 9.4, 1.1, 11.6, 2.1, new AABB(9.6, 1.35, -0.05, 11.3, 1.95, 0.4)),
    SLOT_A(0, 1.3, 1.05, 8.65, 3.8, new AABB(1.6, 2.0, -0.05, 8.35, 2.58, 0.4)),
    SLOT_B(1, 9.2, 1.05, 14.2, 2.85, new AABB(9.5, 2.3, -0.05, 14.1, 2.82, 0.4));

    /** State of a drive as players see it. */
    public enum Drive {
        MISSING, EMPTY, LOADED,
        /** The floppy sticks out, ready to be taken. */
        EJECTED
    }

    private static final List<CaseFront> ALL = List.of(values());

    /** Which floppy drive it belongs to, or -1. */
    public final int drive;
    private final double x1, y1, x2, y2;
    private final AABB outline;

    CaseFront(int drive, double x1, double y1, double x2, double y2, AABB outline) {
        this.drive = drive;
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
        this.outline = outline;
    }

    public boolean isLever() { return this == EJECT_A || this == EJECT_B; }

    /** The part under the cross-hair, or null. */
    public static CaseFront at(BlockGetter level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof PcCaseBlock) || hit.getDirection() != state.getValue(HorizontalDirectionalBlock.FACING)
                || PcCaseBlock.hitsMonitor(pos, hit) || !(level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer)) {
            return null;
        }
        // Model x grows to the viewer's left.
        Direction left = hit.getDirection().getClockWise();
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(pos));
        double x = 8 + 16 * (at.x * left.getStepX() + at.z * left.getStepZ()), y = 16 * at.y;
        for (CaseFront part : ALL) {
            if (x >= part.x1 && x <= part.x2 && y >= part.y1 && y <= part.y2) {
                Drive drive = part.drive < 0 ? null : computer.drive(part.drive);
                if (drive == Drive.MISSING) {
                    return null;
                }
                // A floppy that sticks out is in the way of its lever.
                return drive == Drive.EJECTED ? part.drive == 0 ? SLOT_A : SLOT_B : part;
            }
        }
        return null;
    }

    /** The box to highlight, in blocks relative to the corner of the case. */
    public AABB outline(Direction facing) { return turned(outline, facing); }

    /** Turns a box of a model that faces north, in pixels, into blocks. */
    public static AABB turned(AABB box, Direction facing) {
        double nx1 = box.minX, nx2 = box.maxX, z1 = box.minZ, z2 = box.maxZ;
        double[] b = switch (facing) {
            case EAST -> new double[] {16 - z2, nx1, 16 - z1, nx2};
            case SOUTH -> new double[] {16 - nx2, 16 - z2, 16 - nx1, 16 - z1};
            case WEST -> new double[] {z1, 16 - nx2, z2, 16 - nx1};
            default -> new double[] {nx1, z1, nx2, z2};
        };
        return new AABB(b[0] / 16, box.minY / 16, b[1] / 16, b[2] / 16, box.maxY / 16, b[3] / 16);
    }
}
