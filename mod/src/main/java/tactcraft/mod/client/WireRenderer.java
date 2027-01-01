package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.block.SerialDeviceBlockEntity;
import tactcraft.mod.telephone.ExchangeBlockEntity;
import tactcraft.mod.telephone.Wire;
import tactcraft.mod.telephone.WirePoint.Socket;
import tactcraft.mod.telephone.WirePoint;
import tactcraft.mod.telephone.Wires;

/** Draws telephone cables. Each belongs to the one of its two ends whose position comes first. */
final class WireRenderer<T extends BlockEntity & WirePoint> implements BlockEntityRenderer<T> {
    /** How far a plug sticks out. */
    private static final double PLUG = 0.08;
    /** Where the lines of a thick cable part, in front of an exchange. */
    private static final double FAN = 0.4;
    /** A span in the air sags by this part of its length. */
    private static final double SAG = 0.025;

    private static int color(Wire wire) { return wire == Wire.SINGLE ? 0xFFC9BFA0 : wire == Wire.MULTI ? 0xFF6F7274 : 0xFF8A8D90; }

    private static double radius(Wire wire) { return wire == Wire.SINGLE ? 0.012 : wire == Wire.MULTI ? 0.028 : 0.02; }

    @Override
    public void render(T point, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (point instanceof SerialDeviceBlockEntity device) {
            SerialCables.drawToForeign(device, pose, buffers);
        }
        point.wires().all().forEach((port, cable) -> {
            if (cable.wire() != Wire.AIR && point.getBlockPos().compareTo(cable.pos()) < 0 && point.getLevel().getBlockEntity(cable.pos()) instanceof WirePoint far) {
                draw(point, port, far, cable, pose, buffers);
            }
        });
    }

    private static void draw(WirePoint point, int port, WirePoint far, Wires.Cable cable, PoseStack pose, MultiBufferSource buffers) {
        Socket a = end(point, port, cable.wire(), Vec3.ZERO, point, pose, buffers);
        Socket b = end(far, cable.port(), cable.wire(), Vec3.atLowerCornerOf(far.getBlockPos().subtract(point.getBlockPos())), point, pose, buffers);
        double length = a.at().distanceTo(b.at());
        boolean air = a.out() == null || b.out() == null;
        Vec3 bulge = bulge(a.out()).add(bulge(b.out()));
        CableRenderer.draw(point.getLevel(), point.getBlockPos(), pose, buffers, a.at(), b.at(), bulge,
                air ? SAG * length : Math.min(0.25, 0.08 * length), radius(cable.wire()), color(cable.wire()));
    }

    private static Vec3 bulge(Direction out) { return out == null || out == Direction.UP ? Vec3.ZERO : CableRenderer.step(out, 0.16); }

    /** Draws the plug at one end. Returns where the cable itself begins, relative to the block that draws. */
    private static Socket end(WirePoint at, int port, Wire wire, Vec3 offset, WirePoint origin, PoseStack pose, MultiBufferSource buffers) {
        Level level = origin.getLevel();
        BlockPos pos = origin.getBlockPos();
        if (wire == Wire.MULTI && at instanceof ExchangeBlockEntity) {
            Vec3 middle = Vec3.ZERO;
            for (int line = port; line < port + wire.cores; line++) {
                middle = middle.add(at.socket(line).at().scale(1.0 / wire.cores));
            }
            Direction out = at.socket(port).out();
            Vec3 fan = offset.add(middle).add(CableRenderer.step(out, FAN));
            for (int line = port; line < port + wire.cores; line++) {
                Vec3 socket = offset.add(at.socket(line).at());
                PartModels.plug(PartModels.Plug.RJ11, level, pos, pose, buffers, socket, out, false);
                CableRenderer.straight(level, pos, pose, buffers, socket.add(CableRenderer.step(out, PLUG)), fan, 0.012, color(Wire.SINGLE));
            }
            return new Socket(fan, null, false);
        }
        Socket socket = at.socket(port);
        Vec3 place = offset.add(socket.at());
        if (!socket.plug()) {
            return new Socket(place, socket.out(), false);
        }
        PartModels.Plug plug = wire == Wire.TRUNK ? PartModels.Plug.RJ45 : PartModels.Plug.RJ11;
        if (socket.out() == Direction.DOWN) {
            PartModels.plugFromBelow(plug, level, pos, pose, buffers, place,
                    at.getBlockState().getValue(HorizontalDirectionalBlock.FACING).getOpposite());
        } else {
            PartModels.plug(plug, level, pos, pose, buffers, place, socket.out(), false);
        }
        return new Socket(place.add(CableRenderer.step(socket.out(), PLUG)), socket.out(), true);
    }

    @Override
    public AABB getRenderBoundingBox(T point) {
        AABB box = new AABB(point.getBlockPos());
        for (Wires.Cable cable : point.wires().all().values()) {
            box = cable.wire() == Wire.AIR ? box : box.minmax(new AABB(cable.pos()));
        }
        if (point instanceof SerialDeviceBlockEntity device) {
            box = SerialCables.box(device, box);
        }
        return box.inflate(0.5).expandTowards(0, -1.5, 0);
    }

    /** The other end may be much nearer than this one. */
    @Override
    public int getViewDistance() { return 128; }
}
