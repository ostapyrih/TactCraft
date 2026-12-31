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
import tactcraft.emulator.VideoCard;
import tactcraft.mod.computer.CaseType;

/**
 * The rear of a case: the brackets of the eight cards with their ports, and the sockets of the motherboard. In
 * pixels, for a model that faces north.
 */
public final class CaseBack {
    public static final int CARDS = 8;
    /** Sockets that are on the motherboard, not on a card. */
    public static final int KEYBOARD = CARDS, KEYBOARD_PS2 = CARDS + 1, MOUSE = CARDS + 2;
    /** The bracket of the first card in an XT, which is how its model is drawn. */
    public static final double BRACKET_X = 0.95, BRACKET_Y = 0.75, BRACKET_Z = 15;
    static final double PITCH = 1.15, WIDTH = 1.0, LENGTH = 3.3, SOCKET_OUT = 0.4;
    /** The antenna socket of a wireless card, in pixels from the middle of its bracket. */
    public static final double ANTENNA_UP = -1.15;

    /** What sticks in a slot, as seen from outside. */
    public enum Card {
        NONE, MDA, CGA, SERIAL, FLOPPY, DISK, PARALLEL, ETHERNET, EGA, VGA, SERIAL_AT, DISK_AT, IDE, NE2000, WAVELAN, READER, SCSI, MULTI_SERIAL, SOUND;

        public boolean isVideo() { return this == MDA || this == CGA || this == EGA || this == VGA; }

        /** The signal of a video card. */
        public VideoCard signal() { return VideoCard.valueOf(name()); }

        public boolean isSerial() { return this == SERIAL || this == SERIAL_AT || this == MULTI_SERIAL; }

        public boolean isNetwork() { return this == ETHERNET || this == NE2000 || this == WAVELAN; }

        /** Half the height of its port in pixels, or 0 without one. */
        public double port() { return this == MULTI_SERIAL ? 1.5 : this == SERIAL || this == PARALLEL ? 1.05 : isVideo() || this == SERIAL_AT ? 0.6 : this == ETHERNET ? 0.45 : this == SOUND ? 1.4 : this == NE2000 ? 1.3 : 0; }

        public static Card of(ItemStack stack) {
            return stack.is(Registry.CARD_MDA.get()) ? MDA : stack.is(Registry.CARD_CGA.get()) ? CGA
                    : stack.is(Registry.CARD_SERIAL.get()) ? SERIAL : stack.is(Registry.CARD_FLOPPY_XT.get()) ? FLOPPY
                    : stack.is(Registry.CARD_MFM_XT.get()) ? DISK : stack.is(Registry.CARD_PARALLEL.get()) ? PARALLEL
                    : stack.is(Registry.CARD_NE1000.get()) ? ETHERNET : stack.is(Registry.CARD_EGA.get()) ? EGA
                    : stack.is(Registry.CARD_VGA.get()) ? VGA : stack.is(Registry.CARD_SERIAL_AT.get()) ? SERIAL_AT
                    : stack.is(Registry.CARD_DISK_AT.get()) ? DISK_AT : stack.is(Registry.CARD_IDE.get()) ? IDE
                    : stack.is(Registry.CARD_NE2000.get()) ? NE2000 : stack.is(Registry.CARD_WAVELAN.get()) ? WAVELAN
                    : stack.is(Registry.CARD_MEMORY_READER.get()) ? READER
                    : stack.is(Registry.CARD_SCSI.get()) ? SCSI
                    : stack.is(Registry.CARD_MULTI_SERIAL.get()) ? MULTI_SERIAL
                    : stack.is(Registry.CARD_SOUND.get()) ? SOUND : NONE;
        }
    }

    /** How many sockets a card with several COM ports has. */
    public static final int SOCKETS = 4;
    private static final int SOCKET_STEP = 16;
    private static final double SOCKET_PITCH = 0.75;
    /** Every socket of every card is below this. */
    public static final int PLACES = SOCKET_STEP * (SOCKETS - 1) + CARDS;

    private CaseBack() { }

    /** A place at the back is a card, or one of the sockets on a card with several, the first of which is the card itself. */
    public static int place(int card, int socket) { return card + SOCKET_STEP * socket; }

    /** The card of a place, or the place itself if it is on the motherboard or nowhere. */
    public static int cardOf(int place) { return place < 0 ? place : place % SOCKET_STEP; }

    public static int socketOf(int place) { return place / SOCKET_STEP % SOCKETS; }

    /** In a rack the places of each shelf begin at a multiple of this. */
    public static final int SHELF = SOCKET_STEP * SOCKETS;

    public static int shelfOf(int place) { return place / SHELF; }

    /** The place as the computer on the shelf calls it. */
    public static int onShelf(int place) { return place < 0 ? place : place % SHELF; }

    public static boolean isCard(int place) { return place >= 0 && cardOf(place) < CARDS; }

    /** Pixels from the middle of a bracket to one of its sockets. */
    static double up(int socket) { return SOCKET_PITCH * ((SOCKETS - 1) / 2.0 - socket); }

    /** The nearest of several sockets, given pixels from the middle of the bracket to the upper end. */
    static int socketAt(double up) { return Math.clamp(Math.round((SOCKETS - 1) / 2.0 - up / SOCKET_PITCH), 0, SOCKETS - 1); }

    /** Half the height of one of several sockets. */
    static final double SOCKET_HALF = SOCKET_PITCH / 2;

    /** Where a cable leaves one of several sockets. */
    public static Vec3 serialSocket(PcCaseBlockEntity computer, int place) { return computer.socket(cardOf(place), up(socketOf(place))); }

    /** The outline of a place. */
    public static AABB outline(CaseType type, int place, boolean several) {
        AABB box = box(type, cardOf(place));
        if (!several) {
            return box;
        }
        double up = up(socketOf(place)), half = SOCKET_PITCH / 2;
        Vec3 middle = box.getCenter();
        return isLying(type) ? new AABB(middle.x - up - half, box.minY, box.minZ, middle.x - up + half, box.maxY, box.maxZ)
                : new AABB(box.minX, middle.y + up - half, box.minZ, box.maxX, middle.y + up + half, box.maxZ);
    }

    /** The face of the rear wall. */
    public static double wall(CaseType type) { return type == CaseType.AT ? 15.35 : 15; }

    /** Whether the cards lie on top of each other instead of standing side by side. */
    public static boolean isLying(CaseType type) { return type.isTower(); }

    /** Middle of a bracket or socket. */
    private static double x(CaseType type, int position) {
        return position < CARDS ? type.isTower() ? 5.85 : (type == CaseType.AT ? 1.5 : BRACKET_X) + PITCH * position + WIDTH / 2
                : type.isTower() ? 10.3 : type == CaseType.AT ? 11.5 : 11.1;
    }

    private static double y(CaseType type, int position) {
        return position < CARDS ? type.isTower() ? 1.4 + WIDTH / 2 + PITCH * (CARDS - 1 - position) : type == CaseType.AT ? 2.75 : 2.4
                : position == KEYBOARD_PS2 ? 4 : position == MOUSE ? 5.6 : type == CaseType.XT ? 1.6 : 2.2;
    }

    /** A bracket, or a socket of the motherboard. */
    public static AABB box(CaseType type, int position) {
        double x = x(type, position), y = y(type, position), z = wall(type);
        double wide = position == KEYBOARD ? 1.2 : position > KEYBOARD ? 0.9 : isLying(type) ? LENGTH : WIDTH;
        double high = position == KEYBOARD ? 1.2 : position > KEYBOARD ? 0.9 : isLying(type) ? WIDTH : LENGTH;
        return new AABB(x - wide / 2, y - high / 2, z, x + wide / 2, y + high / 2, z + (position < CARDS ? 0.12 : SOCKET_OUT));
    }

    /** Where a cable leaves the case, in blocks from the corner of its block. */
    public static Vec3 socket(BlockState pcCase, int position) {
        CaseType type = ((PcCaseBlock) pcCase.getBlock()).type();
        return FacingBlock.turned(pcCase.getValue(HorizontalDirectionalBlock.FACING),
                new Vec3(x(type, position), y(type, position), wall(type) + SOCKET_OUT));
    }

    /** As {@link #socket}, for one of several sockets on a bracket. @param up pixels from its middle to the upper end */
    public static Vec3 socket(BlockState pcCase, int position, double up) {
        CaseType type = ((PcCaseBlock) pcCase.getBlock()).type();
        return socket(pcCase, position).add(FacingBlock.turned(pcCase.getValue(HorizontalDirectionalBlock.FACING),
                isLying(type) ? new Vec3(8 - up, 0, 8) : new Vec3(8, up, 8)).subtract(0.5, 0, 0.5));
    }

    /** The 3.5 mm socket of a sound card. Its other one is for joysticks. */
    public static final double AUDIO_UP = 0.9;

    /** Where the two sockets of an NE2000 are, for {@link #socket}. */
    public static final double BNC_UP = 0.8, RJ45_UP = -0.7;

    /** The place under the cross-hair, see {@link #place}, or -1. */
    public static int at(BlockGetter level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof PcCaseBlock pcCase) || pcCase.hitsMonitor(pos, hit)) {
            return -1;
        }
        Direction facing = state.getValue(HorizontalDirectionalBlock.FACING), right = facing.getClockWise();
        if (hit.getDirection() != facing.getOpposite()) {
            return -1;
        }
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(pos));
        double x = 8 + 16 * (at.x * right.getStepX() + at.z * right.getStepZ()), y = 16 * at.y;
        for (int i = 0; i <= (pcCase.type().hasPs2() ? MOUSE : KEYBOARD); i++) {
            AABB box = box(pcCase.type(), i);
            if (x >= box.minX && x <= box.maxX && y >= box.minY && y <= box.maxY) {
                if (i < CARDS && level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer && computer.card(i) == Card.MULTI_SERIAL) {
                    double up = isLying(pcCase.type()) ? box.getCenter().x - x : y - box.getCenter().y;
                    return place(i, socketAt(up));
                }
                return i;
            }
        }
        return -1;
    }
}
