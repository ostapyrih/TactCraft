package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.CaseFront.Drive;
import tactcraft.mod.block.PcCaseBlockEntity;

/** Draws what the model of the case lacks: the second floppy drive and floppies that stick out. */
final class CaseRenderer implements BlockEntityRenderer<PcCaseBlockEntity> {
    /** How far an ejected floppy sticks out, in pixels. */
    private static final double OUT = -3.4;

    @Override
    public void render(PcCaseBlockEntity computer, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Drive a = computer.drive(0), b = computer.drive(1);
        if (a != Drive.EJECTED && b == Drive.MISSING) {
            return;
        }
        var facing = computer.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        int front = LevelRenderer.getLightColor(computer.getLevel(), computer.getBlockPos().relative(facing));
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        if (a == Drive.EJECTED) {
            floppy(pose, buffers, 2.2, 7.95, 2.14, 2.43, front);
        }
        if (b != Drive.MISSING) {
            box(pose, buffers, "xt_black", 9.6, 2.4, 0.2, 14, 2.72, 0.35, front);
            box(pose, buffers, "xt_dark", 9.7, 1.45, 0.08, 11.2, 1.85, 0.35, front);
            box(pose, buffers, b == Drive.LOADED ? "xt_orange" : "xt_dark", 12.4, 1.45, 0.08, 12.8, 1.8, 0.35, front);
            if (b == Drive.EJECTED) {
                floppy(pose, buffers, 9.9, 13.7, 2.44, 2.68, front);
            } else if (b == Drive.LOADED) {
                box(pose, buffers, "xt_disk", 9.9, 2.44, 0.1, 13.7, 2.68, 0.2, front);
            }
        }
        pose.popPose();
    }

    private static void floppy(PoseStack pose, MultiBufferSource buffers, double x1, double x2, double y1, double y2, int light) {
        box(pose, buffers, "xt_disk", x1, y1, OUT, x2, y2, 0.3, light);
        double middle = (x1 + x2) / 2, half = (x2 - x1) * 0.36;
        box(pose, buffers, "xt_disk_label", middle - half, y2, OUT + 0.3, middle + half, y2 + 0.03, OUT + 1.7, light);
    }

    private static void box(PoseStack pose, MultiBufferSource buffers, String texture, double x1, double y1, double z1,
                            double x2, double y2, double z2, int light) {
        VertexConsumer out = buffers.getBuffer(RenderType.entitySolid(TactCraft.id("textures/block/" + texture + ".png")));
        PoseStack.Pose p = pose.last();
        Vec3[] c = new Vec3[8];
        for (int i = 0; i < 8; i++) {
            c[i] = new Vec3((i & 1) == 0 ? x1 : x2, (i & 2) == 0 ? y1 : y2, (i & 4) == 0 ? z1 : z2).scale(1 / 16.0);
        }
        CableRenderer.quad(p, out, new Vec3(0, 0, -1), -1, light, c[1], c[0], c[2], c[3]);
        CableRenderer.quad(p, out, new Vec3(0, 1, 0), -1, light, c[3], c[2], c[6], c[7]);
        CableRenderer.quad(p, out, new Vec3(0, -1, 0), -1, light, c[0], c[1], c[5], c[4]);
        CableRenderer.quad(p, out, new Vec3(-1, 0, 0), -1, light, c[0], c[4], c[6], c[2]);
        CableRenderer.quad(p, out, new Vec3(1, 0, 0), -1, light, c[1], c[3], c[7], c[5]);
    }

    @Override
    public int getViewDistance() { return 32; }
}
