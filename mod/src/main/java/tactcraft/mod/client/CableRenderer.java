package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.block.Connections;
import tactcraft.mod.block.MonitorBlock;
import tactcraft.mod.block.PeripheralBlockEntity;

/** Draws the cable from a monitor or keyboard to its computer. */
class CableRenderer<T extends PeripheralBlockEntity> implements BlockEntityRenderer<T> {
    private static final RenderType TYPE =
            RenderType.entitySolid(ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png"));
    private static final int SEGMENTS = 12;
    private static final int VIDEO_COLOR = 0xFF55524A, KEYBOARD_COLOR = 0xFF8C8468, PLUG_COLOR = 0xFF2E2C28;
    private static final double PIXEL = 1 / 16.0;

    @Override
    public void render(T device, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockPos pcCase = Connections.findCase(device.getLevel(), device.getBlockPos());
        if (pcCase == null) {
            return;
        }
        BlockState state = device.getBlockState();
        Direction back = state.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        Vec3 other = Vec3.atLowerCornerOf(pcCase.subtract(device.getBlockPos())).add(0.5, 0, 0.5);
        Direction caseBack = device.getLevel().getBlockState(pcCase).getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        boolean video = device.port() == PeripheralBlockEntity.Port.VIDEO;
        Vec3 from, to;
        if (video) {
            double drop = state.getValue(MonitorBlock.ON_CASE) ? MonitorBlock.DROP : 0;
            from = new Vec3(0.5, (5 - drop) * PIXEL, 0.5).add(step(back, 7 * PIXEL));
            to = other.add(step(caseBack, 7 * PIXEL)).add(step(caseBack.getClockWise(), 4 * PIXEL)).add(0, 2.5 * PIXEL, 0);
        } else {
            from = new Vec3(0.5, PIXEL, 0.5).add(step(back, 4.5 * PIXEL));
            Vec3 way = from.subtract(other);
            to = other.add(step(Direction.getNearest(way.x, 0, way.z), 7.4 * PIXEL)).add(0, 1.2 * PIXEL, 0);
        }
        if (video) {
            hang(device.getLevel(), device.getBlockPos(), pose, buffers, from, back, to, caseBack, 0.028, VIDEO_COLOR);
        } else {
            draw(device.getLevel(), device.getBlockPos(), pose, buffers, from, to, Vec3.ZERO, 0, 0.018, KEYBOARD_COLOR);
        }
    }

    /** A cable between two plugs. It leaves both to the rear and sags. Positions are relative to the origin. */
    static void hang(Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 from, Direction fromBack,
                     Vec3 to, Direction toBack, double radius, int color) {
        Vec3 bulge = step(fromBack, 0.16).add(step(toBack, 0.16));
        draw(level, origin, pose, buffers, from, to, bulge, Math.min(0.25, 0.08 * from.distanceTo(to)), radius, color);
        plug(level, origin, pose, buffers, from, fromBack);
        plug(level, origin, pose, buffers, to, toBack);
    }

    private static void plug(Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 at, Direction back) {
        tube(pose.last(), buffers.getBuffer(TYPE), at.subtract(step(back, 0.02)), at.add(step(back, 0.07)), 0.06, PLUG_COLOR,
                light(level, origin, at.add(step(back, 0.1))));
    }

    private static int light(Level level, BlockPos origin, Vec3 at) {
        return LevelRenderer.getLightColor(level, origin.offset(BlockPos.containing(at)));
    }

    private static void draw(Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 from, Vec3 to,
                             Vec3 bulge, double sag, double radius, int color) {
        VertexConsumer out = buffers.getBuffer(TYPE);
        double lowest = Math.min(from.y, to.y) - 0.12;  // a cable between two cases lies on the floor
        Vec3 last = from;
        for (int i = 1; i <= SEGMENTS; i++) {
            double t = (double) i / SEGMENTS, arc = 4 * t * (1 - t);
            Vec3 next = from.lerp(to, t).add(bulge.scale(arc)).subtract(0, sag * arc, 0);
            next = new Vec3(next.x, Math.max(next.y, lowest), next.z);
            tube(pose.last(), out, last, next, radius, color, light(level, origin, next));
            last = next;
        }
    }

    static Vec3 step(Direction direction, double length) {
        return Vec3.atLowerCornerOf(direction.getNormal()).scale(length);
    }

    private static void tube(PoseStack.Pose pose, VertexConsumer out, Vec3 a, Vec3 b, double radius, int color, int light) {
        Vec3 along = b.subtract(a).normalize();
        Vec3 side = Math.abs(along.y) > 0.95 ? new Vec3(1, 0, 0) : along.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 up = side.cross(along).normalize();
        Vec3[] normals = {side, up, side.reverse(), up.reverse()};
        for (int i = 0; i < 4; i++) {
            Vec3 n = normals[i], next = normals[(i + 1) % 4];
            Vec3 c1 = n.subtract(next).scale(radius), c2 = n.add(next).scale(radius);
            quad(pose, out, n, color, light, a.add(c1), a.add(c2), b.add(c2), b.add(c1));
        }
        Vec3[] ring = new Vec3[4];
        for (int i = 0; i < 4; i++) {
            ring[i] = normals[i].add(normals[(i + 1) % 4]).scale(radius);
        }
        quad(pose, out, along, color, light, b.add(ring[0]), b.add(ring[1]), b.add(ring[2]), b.add(ring[3]));
        quad(pose, out, along.reverse(), color, light, a.add(ring[3]), a.add(ring[2]), a.add(ring[1]), a.add(ring[0]));
    }

    static void quad(PoseStack.Pose pose, VertexConsumer out, Vec3 normal, int color, int light, Vec3... corners) {
        for (int i = 0; i < 4; i++) {
            out.addVertex(pose, (float) corners[i].x, (float) corners[i].y, (float) corners[i].z).setColor(color)
                    .setUv(i < 2 ? 0 : 1, i == 0 || i == 3 ? 0 : 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
        }
    }

    @Override
    public AABB getRenderBoundingBox(T device) { return new AABB(device.getBlockPos()).inflate(device.cableLength() + 1); }

    @Override
    public int getViewDistance() { return 32; }
}
