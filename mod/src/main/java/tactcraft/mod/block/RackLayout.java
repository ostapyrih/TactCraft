package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import tactcraft.emulator.FloppyType;

/**
 * Where things are in a server rack, in pixels of a model that faces north and is two blocks high. From the top: the
 * switch box, the hub, four servers.
 */
public final class RackLayout {
    public static final int SERVERS = 4;
    private static final double LEFT = 1.5, RIGHT = 14.5, BOTTOM = 4, PITCH = 5.5, HEIGHT = 5.3;
    /** Faces of what is mounted, in front and at the back. */
    public static final double FRONT = 0.9, BACK = 15;
    private static final double HUB_BOTTOM = 26, HUB_TOP = 28.4, KVM_BOTTOM = 28.6, KVM_TOP = 31;
    private static final double FIRST_CARD = 2.2;

    public enum Kind { SERVER, HUB, SCREEN }

    /**
     * What somebody points at.
     *
     * @param shelf the server, counted from the top, or 0
     * @param x in pixels of the model
     */
    public record Spot(Kind kind, int shelf, Direction side, Direction facing, double x, double y) {
        public boolean isFront() { return side == facing; }

        public boolean isBack() { return side == facing.getOpposite(); }
    }

    private RackLayout() { }

    /** Lower edge of a server. */
    public static double bottom(int shelf) { return BOTTOM + PITCH * (SERVERS - 1 - shelf); }

    /** @param pos the lower block of the rack. Null for a hit above or below everything */
    public static Spot at(BlockState rack, BlockPos pos, BlockHitResult hit) {
        Direction facing = rack.getValue(HorizontalDirectionalBlock.FACING), left = facing.getClockWise();
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(pos));
        double x = 8 + 16 * (at.x * left.getStepX() + at.z * left.getStepZ()), y = 16 * at.y;
        if (y < BOTTOM || y > KVM_TOP) {
            return null;
        }
        Kind kind = y > HUB_TOP ? Kind.SCREEN : y > HUB_BOTTOM ? Kind.HUB : Kind.SERVER;
        int shelf = kind == Kind.SERVER ? SERVERS - 1 - Math.min((int) ((y - BOTTOM) / PITCH), SERVERS - 1) : 0;
        return new Spot(kind, shelf, hit.getDirection(), facing, x, y);
    }

    /** The whole place for something, for an outline in front. */
    public static AABB place(Kind kind, int shelf) {
        return switch (kind) {
            case SERVER -> new AABB(LEFT, bottom(shelf), FRONT, RIGHT, bottom(shelf) + HEIGHT, FRONT + 0.2);
            case HUB -> new AABB(LEFT, HUB_BOTTOM, FRONT, RIGHT, HUB_TOP, FRONT + 0.2);
            case SCREEN -> new AABB(LEFT, KVM_BOTTOM, FRONT, RIGHT, KVM_TOP, FRONT + 0.2);
        };
    }

    // ---- The front of a server ----

    /** @param drive 0 and 1 for floppies, 2 for the streamer */
    public static CaseFront.Face drive(int shelf, int drive, FloppyType floppies) {
        double y2 = bottom(shelf) + 5.0 - 1.6 * drive;
        return CaseFront.Face.of(7.4, 13.9, y2 - 1.5, y2, FRONT - 0.3, floppies);
    }

    static AABB button(int shelf, CaseFront part) {
        double y = bottom(shelf);
        return part == CaseFront.POWER ? new AABB(2.2, y + 0.7, FRONT - 0.25, 3.4, y + 1.9, FRONT + 0.1)
                : new AABB(4.1, y + 0.9, FRONT - 0.25, 4.8, y + 1.6, FRONT + 0.1);
    }

    public static AABB lamp(int shelf) { return new AABB(2.5, bottom(shelf) + 3.9, FRONT - 0.1, 3.1, bottom(shelf) + 4.3, FRONT + 0.1); }

    // ---- The back of a server ----

    /** Middle of the bracket of a card. */
    private static Vec3 cardMiddle(int shelf, int card) {
        return new Vec3(FIRST_CARD + CaseBack.PITCH * card + CaseBack.WIDTH / 2, bottom(shelf) + HEIGHT / 2, BACK);
    }

    public static AABB card(int shelf, int card) {
        Vec3 middle = cardMiddle(shelf, card);
        return new AABB(middle.x - CaseBack.WIDTH / 2, middle.y - CaseBack.LENGTH / 2, BACK, middle.x + CaseBack.WIDTH / 2, middle.y + CaseBack.LENGTH / 2, BACK + 0.12);
    }

    /** The outline of a card, or of one of several sockets on it. */
    public static AABB outline(int shelf, int place, boolean several) {
        AABB box = card(shelf, CaseBack.cardOf(place));
        double up = box.getCenter().y + CaseBack.up(CaseBack.socketOf(place));
        return several ? new AABB(box.minX, up - CaseBack.SOCKET_HALF, box.minZ, box.maxX, up + CaseBack.SOCKET_HALF, box.maxZ) : box;
    }

    /** The place on a server that somebody points at, see {@link CaseBack#place}, or -1. */
    public static int placeAt(Spot spot, PcCaseBlockEntity server) {
        for (int i = 0; spot.isBack() && i < CaseBack.CARDS; i++) {
            AABB box = card(spot.shelf, i);
            if (spot.x >= box.minX && spot.x <= box.maxX && spot.y >= box.minY && spot.y <= box.maxY) {
                return CaseBack.place(i, server.card(i) == CaseBack.Card.MULTI_SERIAL ? CaseBack.socketAt(spot.y - box.getCenter().y) : 0);
            }
        }
        return -1;
    }

    /** Where a cable leaves a card, from the corner of the lower block. */
    static Vec3 socket(Direction facing, int shelf, int place, double up) {
        return FacingBlock.turned(facing, cardMiddle(shelf, CaseBack.cardOf(place)).add(0, up, CaseBack.SOCKET_OUT));
    }

    // ---- The hub and the switch box ----

    private static final double SOCKET_X = 3, SOCKET_PITCH = 1.8, BNC_X = 12.5, HUB_Y = 27.2, SCREEN_Y = 29.8;

    /** The sockets of a hub that servers use have no place at the back. @param free counted from the first free one, or -1 for BNC */
    static Vec3 hubSocket(Direction facing, int free) {
        return FacingBlock.turned(facing, new Vec3(free < 0 ? BNC_X : SOCKET_X + SOCKET_PITCH * free, HUB_Y, BACK + 0.2));
    }

    public static AABB hubOutline(int free) {
        double x = free < 0 ? BNC_X : SOCKET_X + SOCKET_PITCH * free;
        return new AABB(x - 0.8, HUB_Y - 0.8, BACK, x + 0.8, HUB_Y + 0.8, BACK + 0.2);
    }

    /** A free socket counted from 0, or -1 for BNC. */
    static int hubSocketAt(Spot spot, int free) {
        int nearest = Math.clamp(Math.round((spot.x - SOCKET_X) / SOCKET_PITCH), 0, free - 1);
        return Math.abs(spot.x - BNC_X) < Math.abs(spot.x - SOCKET_X - SOCKET_PITCH * nearest) ? -1 : nearest;
    }

    static Vec3 screenSocket(Direction facing, PeripheralBlockEntity.Port port) {
        double x = switch (port) {
            case VIDEO -> 4;
            case KEYBOARD -> 8;
            case MOUSE -> 10;
        };
        return FacingBlock.turned(facing, new Vec3(x, SCREEN_Y, BACK + 0.2));
    }

    /** One for each socket, the first at the left. */
    public static AABB hubLamp(int socket) {
        double x = 13 - 1.1 * socket;
        return new AABB(x - 0.2, 27.6, FRONT - 0.1, x + 0.2, 27.9, FRONT + 0.1);
    }

    /** The part of the front that somebody points at, or null. */
    public static CaseFront frontAt(Spot spot, PcCaseBlockEntity server) { return spot.isFront() ? CaseFront.at(server, spot.x, spot.y) : null; }

    /** One of the four buttons, the first at the left of whoever looks. */
    public static AABB select(int shelf) {
        double x = 12.4 - 2.5 * shelf;
        return new AABB(x - 0.7, 29, FRONT - 0.25, x + 0.7, 30, FRONT + 0.1);
    }

    public static int selectAt(Spot spot) { return Math.clamp(Math.round((12.4 - spot.x) / 2.5), 0, SERVERS - 1); }
}
