package tactcraft.mod.block;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.loading.FMLEnvironment;
import tactcraft.api.EthernetHost;
import tactcraft.api.SerialHost;
import tactcraft.api.SocketPlace;
import tactcraft.mod.ethernet.ForeignEthernet;

/** Puts the sockets of a block of another mod in a row on its back, wherever its shape has one. */
public final class SocketLayout {
    /** @param depth from the back of the block to the face of the socket, in pixels like the width */
    public enum Kind {
        DB25(2.2, 0.36), RJ45(1.3, 0.3);

        private final double width, depth;

        Kind(double width, double depth) {
            this.width = width;
            this.depth = depth;
        }
    }

    /** @param index among the sockets of its kind */
    public record Placed(Kind kind, int index, SocketPlace place) { }

    private static final double GAP = 0.5, MARGIN = 0.4, ROW = 1.7, HEIGHT = 3;
    /** Blocks of both sides whose sockets the mod draws. */
    private static final Set<BlockEntity> DRAWN = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private final BlockEntity owner;
    private BlockState state;
    private List<Placed> places;

    public SocketLayout(BlockEntity owner) {
        this.owner = owner;
        if (FMLEnvironment.dist.isClient()) {
            DRAWN.add(owner);
        }
    }

    public static List<BlockEntity> drawnIn(Level level) {
        synchronized (DRAWN) {
            return DRAWN.stream().filter(owner -> owner.getLevel() == level && !owner.isRemoved()).toList();
        }
    }

    /** All that have no place of their own. */
    public static List<Placed> of(BlockEntity owner) {
        List<Kind> kinds = new ArrayList<>();
        if (owner instanceof SerialHost host && host.serialSocket() instanceof ForeignSerial serial && serial.isPlacedByLayout()) {
            kinds.add(Kind.DB25);
        }
        if (owner instanceof EthernetHost host && host.ethernetSockets() instanceof ForeignEthernet ethernet && ethernet.isPlacedByLayout()) {
            kinds.addAll(Collections.nCopies(ethernet.count(), Kind.RJ45));
        }
        return arrange(boxes(owner.getBlockState(), owner.getLevel(), owner.getBlockPos()), kinds);
    }

    public SocketPlace place(Kind kind, int index) {
        if (places == null || state != owner.getBlockState()) {
            state = owner.getBlockState();
            places = of(owner);
        }
        return places.stream().filter(each -> each.kind == kind && each.index == index).findFirst()
                .orElseThrow(() -> new IllegalStateException(owner.getClass().getName() + " has sockets and has to implement SerialHost or EthernetHost")).place;
    }

    /** The shape as it would be if the block faced north, in pixels. */
    private static List<AABB> boxes(BlockState state, Level level, BlockPos pos) {
        VoxelShape shape = state.getShape(level, pos);
        Direction facing = SocketPlace.facing(state);
        Direction back = facing.getAxis() == Direction.Axis.X ? facing.getOpposite() : facing;
        List<AABB> boxes = shape.toAabbs().stream().map(box -> new AABB(
                FacingBlock.turned(back, new Vec3(box.minX, box.minY, box.minZ).scale(16)).scale(16),
                FacingBlock.turned(back, new Vec3(box.maxX, box.maxY, box.maxZ).scale(16)).scale(16))).toList();
        return boxes.isEmpty() ? List.of(new AABB(0, 0, 0, 16, 16, 16)) : boxes;
    }

    static List<Placed> arrange(List<AABB> boxes, List<Kind> kinds) {
        AABB wall = boxes.stream().max(Comparator.comparingDouble(box -> box.getXsize() * box.getYsize())).orElseThrow();
        double most = wall.getXsize() - 2 * MARGIN, y = Math.min(wall.minY + HEIGHT, wall.getCenter().y);
        List<Placed> placed = new ArrayList<>();
        for (int first = 0, next; first < kinds.size(); first = next, y += ROW) {
            double width = kinds.get(first).width;
            for (next = first + 1; next < kinds.size() && width + GAP + kinds.get(next).width <= most; next++) {
                width += GAP + kinds.get(next).width;
            }
            // From the left as somebody behind the block sees it.
            double x = wall.getCenter().x + width / 2;
            for (int i = first; i < next; i++) {
                Kind kind = kinds.get(i);
                x -= kind.width / 2;
                placed.add(new Placed(kind, Math.toIntExact(kinds.subList(0, i).stream().filter(kind::equals).count()),
                        new SocketPlace(x, y, surface(boxes, x, y, kind.width / 2, wall) + kind.depth, Direction.SOUTH)));
                x -= kind.width / 2 + GAP;
            }
        }
        return placed;
    }

    /** How far to the back the block goes there. */
    private static double surface(List<AABB> boxes, double x, double y, double half, AABB wall) {
        return boxes.stream().filter(box -> box.minX < x + half && box.maxX > x - half && box.minY < y + 0.5 && box.maxY > y - 0.5)
                .mapToDouble(box -> box.maxZ).max().orElse(wall.maxZ);
    }
}
