package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.CaseBack.Card;
import tactcraft.mod.block.CaseFront.Drive;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.RadioModemBlock;
import tactcraft.mod.block.SerialPeer;
import tactcraft.mod.block.SerialPorts;

/** Draws what the model of the case lacks: the second floppy drive, floppies that stick out, cards and their cables. */
final class CaseRenderer implements BlockEntityRenderer<PcCaseBlockEntity> {
    /** How far an ejected floppy sticks out, in pixels. */
    private static final double OUT = -3.4;
    private static final int CABLE = 0xFF9A9482;

    @Override
    public void render(PcCaseBlockEntity computer, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        cables(computer, pose, buffers);
        Drive a = computer.drive(0), b = computer.drive(1);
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
        cards(computer, pose, buffers, LevelRenderer.getLightColor(computer.getLevel(),
                computer.getBlockPos().relative(facing.getOpposite())));
        pose.popPose();
    }

    /** The brackets at the back: a port for each card that has one, a blank for each empty slot. */
    private static void cards(PcCaseBlockEntity computer, PoseStack pose, MultiBufferSource buffers, int light) {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            Card card = computer.card(i);
            AABB b = CaseBack.box(i);
            double x = CaseBack.x(i), y = CaseBack.MIDDLE, wall = CaseBack.WALL, half = card.port();
            box(pose, buffers, card == Card.NONE ? "tc_dark" : "tc_silver", b.minX, b.minY, wall, b.maxX, b.maxY, b.maxZ, light);
            if (half > 0) {
                box(pose, buffers, "tc_metal", x - 0.36, y - half, wall, x + 0.36, y + half, wall + 0.3, light);
                box(pose, buffers, card == Card.SERIAL ? "tc_black" : "tc_blue", x - 0.22, y - half + 0.15, wall, x + 0.22,
                        y + half - 0.15, wall + 0.34, light);
            }
            if (card == Card.CGA) {  // composite video for a television
                box(pose, buffers, "tc_gold", x - 0.2, 1.05, wall, x + 0.2, 1.45, wall + 0.4, light);
            }
        }
    }

    /** Each cable is drawn once, by the end that comes first. */
    private static void cables(PcCaseBlockEntity computer, PoseStack pose, MultiBufferSource buffers) {
        Level level = computer.getLevel();
        BlockPos pos = computer.getBlockPos();
        for (int i = 0; i < SerialPorts.MAX; i++) {
            SerialPeer.End end = computer.serial().cable(i);
            if (end == null || end.pos().compareTo(pos) < 0 && level.getBlockState(end.pos()).getBlock() instanceof PcCaseBlock) {
                if (end != null) {
                    CableRenderer.plug(level, pos, pose, buffers, CaseBack.socket(facing(level, pos), i), back(level, pos), 0.028, 0.07);
                }
                continue;
            }
            Vec3 socket = CaseBack.socket(facing(level, pos), i);
            Direction back = back(level, pos);
            CableRenderer.plug(level, pos, pose, buffers, socket, back, 0.028, 0.07);
            if (level.getBlockState(end.pos()).getBlock() instanceof PcCaseBlock) {
                Vec3 other = Vec3.atLowerCornerOf(end.pos().subtract(pos));
                Vec3 to = other.add(CaseBack.socket(facing(level, end.pos()), end.port()));
                CableRenderer.hang(level, pos, pose, buffers, socket, back, to, back(level, end.pos()), 0.026, CABLE);
            } else if (level.getBlockState(end.pos()).getBlock() instanceof RadioModemBlock) {
                Direction front = back(level, end.pos()).getOpposite();
                Vec3 to = Vec3.atLowerCornerOf(end.pos().subtract(pos)).add(0.5, 2 / 16.0, 0.5)
                        .add(CableRenderer.step(front, 6 / 16.0)).add(CableRenderer.step(front.getClockWise(), 3 / 16.0));
                CableRenderer.hang(level, pos, pose, buffers, socket, back, to, front, 0.026, CABLE);
                CableRenderer.plug(level, pos, pose, buffers, to, front, 0.12, 0.05);
            }
        }
    }

    private static Direction facing(Level level, BlockPos pos) {
        return level.getBlockState(pos).getValue(HorizontalDirectionalBlock.FACING);
    }

    private static Direction back(Level level, BlockPos pos) { return facing(level, pos).getOpposite(); }

    @Override
    public AABB getRenderBoundingBox(PcCaseBlockEntity computer) { return new AABB(computer.getBlockPos()).inflate(13); }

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
        CableRenderer.quad(p, out, new Vec3(0, 0, 1), -1, light, c[4], c[5], c[7], c[6]);
        CableRenderer.quad(p, out, new Vec3(0, 1, 0), -1, light, c[3], c[2], c[6], c[7]);
        CableRenderer.quad(p, out, new Vec3(0, -1, 0), -1, light, c[0], c[1], c[5], c[4]);
        CableRenderer.quad(p, out, new Vec3(-1, 0, 0), -1, light, c[0], c[4], c[6], c[2]);
        CableRenderer.quad(p, out, new Vec3(1, 0, 0), -1, light, c[1], c[3], c[7], c[5]);
    }

    @Override
    public int getViewDistance() { return 32; }
}
