package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import tactcraft.emulator.FloppyType;
import tactcraft.mod.computer.CaseType;

/** What one can press or grab at the front of a case. All boxes are in pixels, for a model that faces north. */
public enum CaseFront {
    POWER(-1), RESET(-1), EJECT_A(0), EJECT_B(1), SLOT_A(0), SLOT_B(1),
    /** The streamer of a server, with its cassette. */
    TAPE(-1);

    /** The bay below the floppy drives. */
    private static final Face STREAMER = Face.of(CaseType.SERVER, 2, null);

    /** State of a drive as players see it. */
    public enum Drive {
        MISSING, EMPTY, LOADED,
        /** The floppy sticks out, ready to be taken. */
        EJECTED
    }

    /** Which floppy drive it belongs to, or -1. */
    public final int drive;

    CaseFront(int drive) {
        this.drive = drive;
    }

    public boolean isLever() { return this == EJECT_A || this == EJECT_B; }

    /** The front of a drive in an AT or a tower: its plate, slot and lever. */
    public record Face(AABB plate, AABB slot, AABB lever) {
        /** @param drive counted from the top; those of a tower below the second are always empty */
        public static Face of(CaseType type, int drive, FloppyType floppies) {
            double x1 = type == CaseType.AT ? 1.4 : 3.7, x2 = type == CaseType.AT ? 8.35 : 12.3;
            double y2 = type == CaseType.AT ? drive == 0 ? 4.2 : 2.76 : 14.0 - 1.9 * drive, y1 = y2 - (type == CaseType.AT ? 1.4 : 1.6);
            return of(x1, x2, y1, y2, 0, floppies);
        }

        /** @param z of the panel around it */
        static Face of(double x1, double x2, double y1, double y2, double z, FloppyType floppies) {
            boolean small = floppies == FloppyType.F720K || floppies == FloppyType.F1440K;
            double middle = (x1 + x2) / 2, half = (x2 - x1) * (small ? 0.3 : 0.46), slot = y2 - 0.55;
            return new Face(new AABB(x1, y1, z + 0.05, x2, y2, z + 0.6),
                    new AABB(middle - half, slot - 0.12, z, middle + half, slot + 0.12, z + 0.3),
                    small ? new AABB(middle + half - 0.9, y1 + 0.15, z - 0.06, middle + half - 0.1, y1 + 0.45, z + 0.3)
                            : new AABB(middle + half - 1.7, y1 + 0.15, z - 0.06, middle + half - 0.1, y1 + 0.5, z + 0.3));
        }
    }

    /** Where one can click it. */
    private AABB area(CaseType type, PcCaseBlockEntity computer) {
        if (computer.isMounted()) {
            if (this == POWER || this == RESET) {
                return RackLayout.button(computer.shelf(), this).inflate(0.15);
            }
            Face face = RackLayout.drive(computer.shelf(), this == TAPE ? 2 : drive, this == TAPE ? null : computer.driveType(drive));
            return isLever() ? face.lever.inflate(0.12) : face.plate;
        }
        if (this == TAPE) {
            return STREAMER.plate;
        }
        if (type != CaseType.XT) {
            if (drive >= 0) {
                Face face = Face.of(type, drive, computer.driveType(drive));
                return isLever() ? face.lever.inflate(0.12) : face.plate;
            }
            return outline(type, computer).inflate(0.15);
        }
        return switch (this) {
            case POWER -> new AABB(14.05, 0.9, 0, 15.3, 2.4, 0);
            case RESET -> new AABB(13.2, 1.3, 0, 14.05, 2.25, 0);
            case EJECT_A -> new AABB(6.2, 1.1, 0, 8.4, 2.0, 0);
            case EJECT_B -> new AABB(9.4, 1.1, 0, 11.6, 2.1, 0);
            case SLOT_A -> new AABB(1.3, 1.05, 0, 8.65, 3.8, 0);
            case SLOT_B -> new AABB(9.2, 1.05, 0, 14.2, 2.85, 0);
            case TAPE -> STREAMER.plate;
        };
    }

    private AABB outline(CaseType type, PcCaseBlockEntity computer) {
        if (computer.isMounted()) {
            if (this == POWER || this == RESET) {
                return RackLayout.button(computer.shelf(), this);
            }
            Face face = RackLayout.drive(computer.shelf(), this == TAPE ? 2 : drive, this == TAPE ? null : computer.driveType(drive));
            return (this == TAPE ? face.plate : isLever() ? face.lever : face.slot).inflate(0.06);
        }
        if (this == TAPE) {
            return STREAMER.plate.inflate(0.06);
        }
        if (type != CaseType.XT && drive >= 0) {
            Face face = Face.of(type, drive, computer.driveType(drive));
            return (isLever() ? face.lever : face.slot).inflate(0.06);
        }
        return switch (this) {
            case POWER -> switch (type) {
                case XT -> new AABB(14.15, 1.17, -0.05, 14.9, 2.35, 0.4);
                case AT -> new AABB(13.4, 1.5, 0.05, 14.3, 2.55, 0.45);
                case TOWER, SERVER -> new AABB(10.5, 2, 0.25, 11.7, 3.4, 0.9);
            };
            // On an XT and a tower it is the button with a lamp in it.
            case RESET -> switch (type) {
                case XT -> new AABB(13.3, 1.45, -0.05, 14.03, 2.14, 0.4);
                case AT -> new AABB(11.3, 1.55, 0, 12.1, 2.35, 0.45);
                case TOWER, SERVER -> new AABB(4.3, 2.25, 0.25, 5.1, 3.05, 0.9);
            };
            case EJECT_A -> new AABB(6.4, 1.35, -0.05, 8.15, 1.95, 0.4);
            case EJECT_B -> new AABB(9.6, 1.35, -0.05, 11.3, 1.95, 0.4);
            case SLOT_A -> new AABB(1.6, 2.0, -0.05, 8.35, 2.58, 0.4);
            case SLOT_B -> new AABB(9.5, 2.3, -0.05, 14.1, 2.82, 0.4);
            case TAPE -> STREAMER.plate;
        };
    }

    /** The part under the cross-hair, or null. */
    public static CaseFront at(BlockGetter level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof PcCaseBlock pcCase) || hit.getDirection() != state.getValue(HorizontalDirectionalBlock.FACING)
                || pcCase.hitsMonitor(pos, hit) || !(level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer)) {
            return null;
        }
        // Model x grows to the viewer's left.
        Direction left = hit.getDirection().getClockWise();
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(pos));
        double x = 8 + 16 * (at.x * left.getStepX() + at.z * left.getStepZ()), y = 16 * at.y;
        return at(computer, x, y);
    }

    /** The part at a point of the front, in pixels of the model, or null. */
    static CaseFront at(PcCaseBlockEntity computer, double x, double y) {
        for (CaseFront part : values()) {
            if (part == TAPE && !computer.hasStreamer()) {
                continue;
            }
            AABB area = part.area(computer.type(), computer);
            if (x >= area.minX && x <= area.maxX && y >= area.minY && y <= area.maxY) {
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
    public AABB outline(PcCaseBlockEntity computer) {
        return turned(outline(computer.type(), computer), computer.getBlockState().getValue(HorizontalDirectionalBlock.FACING));
    }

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
