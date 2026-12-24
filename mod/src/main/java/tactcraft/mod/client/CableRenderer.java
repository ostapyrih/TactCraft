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
    private static final int VIDEO_COLOR = 0xFF55524A, KEYBOARD_COLOR = 0xFF8C8468;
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
        double sag;
        if (video) {
            double drop = state.getValue(MonitorBlock.ON_CASE) ? MonitorBlock.DROP : 0;
            from = new Vec3(0.5, (5 - drop) * PIXEL, 0.5).add(step(back, 7 * PIXEL));
            to = other.add(step(caseBack, 7 * PIXEL)).add(step(caseBack.getClockWise(), 4 * PIXEL)).add(0, 2.5 * PIXEL, 0);
        } else {
            from = new Vec3(0.5, PIXEL, 0.5).add(step(back, 4.5 * PIXEL));
            Vec3 way = from.subtract(other);
            to = other.add(step(Direction.getNearest(way.x, 0, way.z), 7.4 * PIXEL)).add(0, 1.2 * PIXEL, 0);
        }
        int color = video ? VIDEO_COLOR : KEYBOARD_COLOR;
        VertexConsumer out = buffers.getBuffer(TYPE);
        Vec3 bulge = Vec3.ZERO;
        if (video) {
            // Leaves both plugs to the rear, as stiff cables do.
            bulge = step(back, 0.16).add(step(caseBack, 0.16));
            sag = Math.min(0.25, 0.08 * from.distanceTo(to));
        } else {
            sag = 0;  // lies on the table
        }
        Vec3 last = from;
        for (int i = 1; i <= SEGMENTS; i++) {
            double t = (double) i / SEGMENTS, arc = 4 * t * (1 - t);
            Vec3 next = from.lerp(to, t).add(bulge.scale(arc)).subtract(0, sag * arc, 0);
            int here = LevelRenderer.getLightColor(device.getLevel(), device.getBlockPos().offset(BlockPos.containing(next)));
            tube(pose.last(), out, last, next, video ? 0.028 : 0.018, color, Math.max(here, 0));
            last = next;
        }
        if (video) {
            tube(pose.last(), out, from.subtract(step(back, 0.02)), from.add(step(back, 0.07)), 0.06, 0xFF2E2C28, light);
            tube(pose.last(), out, to.subtract(step(caseBack, 0.02)), to.add(step(caseBack, 0.07)), 0.06, 0xFF2E2C28, light);
        }
    }

    private static Vec3 step(Direction direction, double length) {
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
