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
import tactcraft.mod.block.CaseFront.Drive;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.ethernet.Coax;
import tactcraft.mod.printer.PrinterBlock;
import tactcraft.mod.client.PartModels.Plug;

/** Draws what the model of the case lacks: the second floppy drive, floppies that stick out, cards and their cables. */
final class CaseRenderer implements BlockEntityRenderer<PcCaseBlockEntity> {
    /** How far an ejected floppy sticks out, in pixels. */
    private static final double OUT = -3.4;
    private static final int CABLE = 0xFF9A9482;

    @Override
    public void render(PcCaseBlockEntity computer, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        cables(computer, pose, buffers);
        network(computer, pose, buffers);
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
            PartModels.draw(b == Drive.LOADED ? PartModels.DRIVE_B_LOADED : PartModels.DRIVE_B, pose, buffers, front);
            if (b == Drive.EJECTED) {
                floppy(pose, buffers, 9.9, 13.7, 2.44, 2.68, front);
            }
        }
        cards(computer, pose, buffers, LevelRenderer.getLightColor(computer.getLevel(),
                computer.getBlockPos().relative(facing.getOpposite())));
        pose.popPose();
    }

    /** The brackets at the back: a port for each card that has one, a blank for each empty slot. */
    private static void cards(PcCaseBlockEntity computer, PoseStack pose, MultiBufferSource buffers, int light) {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            pose.pushPose();
            pose.translate((CaseBack.x(i) - CaseBack.x(0)) / 16, 0, 0);
            PartModels.draw(PartModels.bracket(computer.card(i)), pose, buffers, light);
            pose.popPose();
        }
    }

    /** Where a cable or terminator goes onto a T-piece, from the middle of the socket behind it, in pixels. */
    private static final double BRANCH = 1.3, BRANCH_OUT = 0.84, PLUG = 1.15;
    private static final int NETWORK_CABLE = 0xFF2B2B2B;

    private static Vec3 branch(Level level, BlockPos pos, int port, int side) {
        return CaseBack.socket(facing(level, pos), port).add(CableRenderer.step(back(level, pos), BRANCH_OUT / 16))
                .add(0, (side == 0 ? BRANCH : -BRANCH) / 16, 0);
    }

    private static void network(PcCaseBlockEntity computer, PoseStack pose, MultiBufferSource buffers) {
        Level level = computer.getLevel();
        BlockPos pos = computer.getBlockPos();
        Direction back = back(level, pos);
        for (int port = 0; port < CaseBack.CARDS; port++) {
            Coax.Tee tee = computer.network().tee(port);
            if (tee == null) {
                continue;
            }
            PartModels.tee(level, pos, pose, buffers, CaseBack.socket(back.getOpposite(), port), back);
            for (int side = 0; side < Coax.SIDES; side++) {
                Vec3 from = branch(level, pos, port, side);
                Coax.Side on = tee.side(side);
                if (!on.isFree()) {
                    PartModels.onTee(on.terminated(), side == 0, level, pos, pose, buffers, from, back);
                }
                Coax.End end = on.cable().orElse(null);
                if (end == null) {
                    continue;
                }
                // The other end draws the cable if it can and comes first.
                boolean there = level.getBlockState(end.node().pos()).getBlock() instanceof PcCaseBlock;
                int order = end.node().pos().compareTo(pos);
                if (there && (order < 0 || order == 0 && end.node().port() < port)) {
                    continue;
                }
                Vec3 start = from.add(0, (side == 0 ? PLUG : -PLUG + 0.9) / 16, 0);
                Vec3 to = Vec3.atLowerCornerOf(end.node().pos().subtract(pos));
                to = there ? to.add(branch(level, end.node().pos(), end.node().port(), end.side()))
                        .add(0, (end.side() == 0 ? PLUG : -PLUG + 0.9) / 16, 0) : to.add(0.5, 0.1, 0.5);
                Direction otherBack = there ? back(level, end.node().pos()) : back;
                CableRenderer.draw(level, pos, pose, buffers, start, to, CableRenderer.step(back, 0.2).add(CableRenderer.step(otherBack, 0.2)),
                        Math.min(0.25, 0.08 * start.distanceTo(to)), 0.018, NETWORK_CABLE);
            }
        }
    }

    /** Each cable is drawn once, by the end that comes first. */
    private static void cables(PcCaseBlockEntity computer, PoseStack pose, MultiBufferSource buffers) {
        Level level = computer.getLevel();
        BlockPos pos = computer.getBlockPos();
        for (int i = 0; i < CaseBack.CARDS; i++) {
            BlockPos printer = computer.parallel().cable(i);
            if (printer != null && level.getBlockState(printer).getBlock() instanceof PrinterBlock) {
                Vec3 socket = CaseBack.socket(facing(level, pos), i);
                Direction back = back(level, pos), printerBack = back(level, printer);
                Vec3 to = Vec3.atLowerCornerOf(printer.subtract(pos)).add(0.5, 2.2 / 16, 0.5)
                        .add(CableRenderer.step(printerBack, 6.5 / 16)).add(CableRenderer.step(printerBack.getCounterClockWise(), 3 / 16.0));
                PartModels.plug(Plug.DB25, level, pos, pose, buffers, socket, back, false);
                CableRenderer.hang(level, pos, pose, buffers, socket, back, to, printerBack, 0.032, CABLE);
                PartModels.plug(Plug.CENTRONICS, level, pos, pose, buffers, to, printerBack, true);
            }
        }
        SerialCables.draw(computer, pose, buffers);
    }

    private static Direction facing(Level level, BlockPos pos) {
        return level.getBlockState(pos).getValue(HorizontalDirectionalBlock.FACING);
    }

    private static Direction back(Level level, BlockPos pos) { return facing(level, pos).getOpposite(); }

    @Override
    public AABB getRenderBoundingBox(PcCaseBlockEntity computer) { return new AABB(computer.getBlockPos()).inflate(computer.network().hasCables() ? Coax.LONGEST_CABLE + 1 : 13); }

    /** Long cables are seen from their other end, too. */
    @Override
    public boolean shouldRender(PcCaseBlockEntity computer, Vec3 camera) {
        return Vec3.atCenterOf(computer.getBlockPos()).closerThan(camera, computer.network().hasCables() ? 64 : getViewDistance());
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
        CableRenderer.quad(p, out, new Vec3(0, 0, 1), -1, light, c[4], c[5], c[7], c[6]);
        CableRenderer.quad(p, out, new Vec3(0, 1, 0), -1, light, c[3], c[2], c[6], c[7]);
        CableRenderer.quad(p, out, new Vec3(0, -1, 0), -1, light, c[0], c[1], c[5], c[4]);
        CableRenderer.quad(p, out, new Vec3(-1, 0, 0), -1, light, c[0], c[4], c[6], c[2]);
        CableRenderer.quad(p, out, new Vec3(1, 0, 0), -1, light, c[1], c[3], c[7], c[5]);
    }

    @Override
    public int getViewDistance() { return 32; }
}
