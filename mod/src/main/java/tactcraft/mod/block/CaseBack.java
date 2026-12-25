package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.Registry;
import tactcraft.mod.computer.CaseInventory;

/** The rear of an XT case: the brackets of the eight cards with their ports. In pixels, for a model that faces north. */
public final class CaseBack {
    public static final int CARDS = 8;
    /** The keyboard socket is on the motherboard, not on a card. */
    public static final int KEYBOARD = CARDS;
    /** The face of the rear wall, and height of the middle of all ports. */
    public static final double WALL = 15, MIDDLE = 2.4;
    /** Brackets stand side by side. */
    private static final double FIRST = 0.95, PITCH = 1.15, WIDTH = 1.0, BOTTOM = 0.75, TOP = 4.05;
    private static final double KEYBOARD_X = 11.1, KEYBOARD_Y = 1.6;

    /** What sticks in a slot, as seen from outside. */
    public enum Card {
        NONE, MDA, CGA, SERIAL, FLOPPY, DISK, PARALLEL, ETHERNET;

        public boolean isVideo() { return this == MDA || this == CGA; }

        /** Half the height of its port in pixels, or 0 without one. */
        public double port() { return this == SERIAL || this == PARALLEL ? 1.05 : isVideo() ? 0.6 : this == ETHERNET ? 0.45 : 0; }

        static Card of(ItemStack stack) {
            return stack.is(Registry.CARD_MDA.get()) ? MDA : stack.is(Registry.CARD_CGA.get()) ? CGA
                    : stack.is(Registry.CARD_SERIAL.get()) ? SERIAL : stack.is(Registry.CARD_FLOPPY_XT.get()) ? FLOPPY
                    : stack.is(Registry.CARD_MFM_XT.get()) ? DISK : stack.is(Registry.CARD_PARALLEL.get()) ? PARALLEL
                    : stack.is(Registry.CARD_NE1000.get()) ? ETHERNET : NONE;
        }
    }

    private CaseBack() { }

    /** The inventory slot of a card. Three were added later, so they are not in one row. */
    static int slot(int position) { return position < 5 ? 7 + position : CaseInventory.MORE_CARDS + position - 5; }

    /** Middle of a bracket or of the keyboard socket. */
    public static double x(int position) { return position == KEYBOARD ? KEYBOARD_X : FIRST + PITCH * position + WIDTH / 2; }

    /** A bracket, or the keyboard socket. */
    public static AABB box(int position) {
        double x = x(position);
        return position == KEYBOARD ? new AABB(x - 0.6, KEYBOARD_Y - 0.6, WALL, x + 0.6, KEYBOARD_Y + 0.6, WALL + 0.4)
                : new AABB(x - WIDTH / 2, BOTTOM, WALL, x + WIDTH / 2, TOP, WALL + 0.12);
    }

    /** Where a cable leaves the case, in blocks from the corner of its block. */
    public static Vec3 socket(Direction facing, int position) {
        Direction right = facing.getClockWise(), back = facing.getOpposite();
        double side = (x(position) - 8) / 16, out = (WALL + 0.4 - 8) / 16;
        return new Vec3(0.5 + right.getStepX() * side + back.getStepX() * out,
                (position == KEYBOARD ? KEYBOARD_Y : MIDDLE) / 16,
                0.5 + right.getStepZ() * side + back.getStepZ() * out);
    }

    /** The bracket or socket under the cross-hair, or -1. */
    public static int at(BlockGetter level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof PcCaseBlock) || PcCaseBlock.hitsMonitor(pos, hit)) {
            return -1;
        }
        Direction facing = state.getValue(HorizontalDirectionalBlock.FACING), right = facing.getClockWise();
        if (hit.getDirection() != facing.getOpposite()) {
            return -1;
        }
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(pos));
        double x = 8 + 16 * (at.x * right.getStepX() + at.z * right.getStepZ()), y = 16 * at.y;
        for (int i = 0; i <= KEYBOARD; i++) {
            AABB box = box(i);
            if (x >= box.minX && x <= box.maxX && y >= box.minY && y <= box.maxY) {
                return i;
            }
        }
        return -1;
    }
}
