package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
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
import tactcraft.emulator.VideoCard;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.MonitorBlock;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.PeripheralBlockEntity;
import tactcraft.mod.block.ScreenSwitch;
import tactcraft.mod.client.PartModels.Plug;

/** Draws the cable from a monitor or keyboard to its computer. */
class CableRenderer<T extends PeripheralBlockEntity> implements BlockEntityRenderer<T> {
    private static final RenderType TYPE =
            RenderType.entitySolid(ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png"));
    private static final int SEGMENTS = 12;
    private static final int VIDEO_COLOR = 0xFF55524A, KEYBOARD_COLOR = 0xFF8C8468;
    private static final double PIXEL = 1 / 16.0;

    @Override
    public void render(T device, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockPos pcCase = device.hostPos();
        ScreenSwitch box = pcCase != null && device.getLevel().getBlockEntity(pcCase) instanceof ScreenSwitch k ? k : null;
        if (pcCase == null || box == null && !(device.getLevel().getBlockState(pcCase).getBlock() instanceof PcCaseBlock)) {
            return;
        }
        BlockState state = device.getBlockState();
        Direction back = state.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        Vec3 other = Vec3.atLowerCornerOf(pcCase.subtract(device.getBlockPos())).add(0.5, 0, 0.5);
        BlockState caseState = device.getLevel().getBlockState(pcCase);
        Direction caseBack = caseState.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        boolean video = device.port() == PeripheralBlockEntity.Port.VIDEO;
        Vec3 from, to;
        if (video) {
            double drop = state.getValue(MonitorBlock.ON_CASE) ? MonitorBlock.DROP : 0;
            from = new Vec3(0.5, (5 - drop) * PIXEL, 0.5).add(step(back, 7 * PIXEL));
            int card = device.getLevel().getBlockEntity(pcCase) instanceof PcCaseBlockEntity computer ? computer.videoCard() : -1;
            to = box != null ? null : Vec3.atLowerCornerOf(pcCase.subtract(device.getBlockPos())).add(CaseBack.socket(caseState, Math.max(card, 0)));
        } else {
            from = new Vec3(0.5, PIXEL, 0.5).add(step(back, (device.port() == PeripheralBlockEntity.Port.MOUSE ? 3 : 4.5) * PIXEL));
            to = box != null ? null : Vec3.atLowerCornerOf(pcCase.subtract(device.getBlockPos()))
                    .add(CaseBack.socket(caseState, device.socket()));
        }
        if (box != null) {
            to = Vec3.atLowerCornerOf(pcCase.subtract(device.getBlockPos())).add(box.socket(device.port()));
        }
        if (video) {
            hang(device.getLevel(), device.getBlockPos(), pose, buffers, from, back, to, caseBack, 0.02, VIDEO_COLOR);
            Plug plug = state.getBlock() instanceof MonitorBlock monitor && monitor.signal() == VideoCard.VGA ? Plug.DE15 : Plug.DE9;
            PartModels.plug(plug, device.getLevel(), device.getBlockPos(), pose, buffers, from, back, true);
            PartModels.plug(plug, device.getLevel(), device.getBlockPos(), pose, buffers, to, caseBack,
                    box != null || caseState.getBlock() instanceof PcCaseBlock block && CaseBack.isLying(block.type()));
        } else {
            around(device, pose, buffers, from, to, other, caseBack);
        }
    }

    /** The cord of a keyboard runs along the floor and round the case to the socket at its back. */
    private static void around(PeripheralBlockEntity device, PoseStack pose, MultiBufferSource buffers, Vec3 from, Vec3 to,
                               Vec3 middle, Direction caseBack) {
        // The socket is nearer to one side of the case. Positions along the back and to that side, from its middle.
        Direction side = caseBack.getCounterClockWise();
        double behind = from.subtract(middle).dot(step(caseBack, 1));
        List<Vec3> way = new ArrayList<>(List.of(from));
        for (double corner : new double[] {-8.8 * PIXEL, 8.8 * PIXEL}) {
            if (behind < corner) {
                way.add(middle.add(step(caseBack, corner)).add(step(side, 8.4 * PIXEL)).add(0, 0.3 * PIXEL, 0));
            }
        }
        if (to.y - middle.y > 1) {  // along the edge of a rack
            way.add(middle.add(step(caseBack, 8.8 * PIXEL)).add(step(side, 8.4 * PIXEL)).add(0, to.y - middle.y - 0.1, 0));
        }
        way.add(to.add(step(caseBack, 0.08)));
        for (int i = 1; i < way.size(); i++) {
            draw(device.getLevel(), device.getBlockPos(), pose, buffers, way.get(i - 1), way.get(i), Vec3.ZERO, 0, 0.018, KEYBOARD_COLOR);
        }
        PartModels.plug(device.socket() == CaseBack.KEYBOARD ? Plug.DIN5 : Plug.PS2, device.getLevel(), device.getBlockPos(), pose, buffers, to, caseBack, false);
    }

    /** A cable between two sockets. It leaves both to the rear and sags. Positions are relative to the origin. */
    static void hang(Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 from, Direction fromBack,
                     Vec3 to, Direction toBack, double radius, int color) {
        Vec3 bulge = step(fromBack, 0.16).add(step(toBack, 0.16));
        draw(level, origin, pose, buffers, from.add(step(fromBack, 0.08)), to.add(step(toBack, 0.08)), bulge,
                Math.min(0.25, 0.08 * from.distanceTo(to)), radius, color);
    }

    private static int light(Level level, BlockPos origin, Vec3 at) {
        return LevelRenderer.getLightColor(level, origin.offset(BlockPos.containing(at)));
    }

    static void draw(Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 from, Vec3 to,
                             Vec3 bulge, double sag, double radius, int color) {
        VertexConsumer out = buffers.getBuffer(TYPE);
        // A cable between two cases lies on the floor; long ones hang in the air
        double end = Math.min(from.y, to.y);
        double lowest = sag > 0.25 ? end - sag : Math.max(end - 0.09, Math.floor(end) + radius);
        Vec3 last = from;
        for (int i = 1; i <= SEGMENTS; i++) {
            double t = (double) i / SEGMENTS, arc = 4 * t * (1 - t);
            Vec3 next = from.lerp(to, t).add(bulge.scale(arc)).subtract(0, sag * arc, 0);
            next = new Vec3(next.x, Math.max(next.y, lowest), next.z);
            tube(pose.last(), out, last, next, radius, color, light(level, origin, next));
            last = next;
        }
    }

    static void straight(Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 from, Vec3 to, double radius, int color) {
        tube(pose.last(), buffers.getBuffer(TYPE), from, to, radius, color, light(level, origin, to));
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
