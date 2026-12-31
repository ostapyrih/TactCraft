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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.emulator.FloppyType;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.CaseFront;
import tactcraft.mod.block.CaseFront.Drive;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.ParallelPeer;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.CaseType;
import tactcraft.mod.ethernet.Coax;
import tactcraft.mod.client.PartModels.Plug;

/** Draws what the model of the case lacks: the second floppy drive, floppies that stick out, cards and their cables. */
final class CaseRenderer implements BlockEntityRenderer<PcCaseBlockEntity> {
    /** How far an ejected floppy sticks out, in pixels. */
    private static final double OUT = -3.4;
    private static final int CABLE = 0xFF9A9482;

    @Override
    public void render(PcCaseBlockEntity computer, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        outside(computer, pose, buffers);
        Drive a = computer.drive(0), b = computer.drive(1);
        CaseType type = computer.type();
        var facing = computer.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        int front = LevelRenderer.getLightColor(computer.getLevel(), computer.getBlockPos().relative(facing));
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        if (type != CaseType.XT) {
            for (int i = 0; i < type.bays(); i++) {
                if (i == 2 && computer.hasStreamer()) {
                    streamer(pose, buffers, CaseFront.Face.of(type, 2, null).plate(), computer.hasCassette(), front);
                    continue;
                }
                drive(pose, buffers, CaseFront.Face.of(type, i, i < 2 ? computer.driveType(i) : null), type == CaseType.SERVER, i < 2 ? computer.driveType(i) : null, i < 2 ? computer.drive(i) : Drive.MISSING, front);
            }
        } else if (a == Drive.EJECTED) {
            floppy(pose, buffers, 2.2, 7.95, 2.14, 2.43, 0, front);
        }
        if (type == CaseType.XT && b != Drive.MISSING) {
            PartModels.draw(b == Drive.LOADED ? PartModels.DRIVE_B_LOADED : PartModels.DRIVE_B, pose, buffers, front);
            if (b == Drive.EJECTED) {
                floppy(pose, buffers, 9.9, 13.7, 2.44, 2.68, 0, front);
            }
        }
        cards(computer, pose, buffers, LevelRenderer.getLightColor(computer.getLevel(),
                computer.getBlockPos().relative(facing.getOpposite())));
        pose.popPose();
    }

    /** What is connected at the back, or put in there. */
    static void outside(PcCaseBlockEntity computer, PoseStack pose, MultiBufferSource buffers) {
        cables(computer, pose, buffers);
        network(computer, pose, buffers);
        memoryCard(computer, pose, buffers);
    }

    /** The brackets at the back: a port for each card that has one, a blank for each empty slot. */
    private static void cards(PcCaseBlockEntity computer, PoseStack pose, MultiBufferSource buffers, int light) {
        CaseType type = computer.type();
        for (int i = 0; i < CaseBack.CARDS; i++) {
            bracket(computer.card(i), CaseBack.box(type, i), CaseBack.isLying(type), pose, buffers, light);
        }
    }

    /** @param place in pixels of the model */
    static void bracket(CaseBack.Card card, AABB place, boolean lying, PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 drawn = CaseBack.box(CaseType.XT, 0).getCenter().scale(1 / 16.0), middle = place.getCenter().scale(1 / 16.0);
        pose.pushPose();
        pose.translate(middle.x, middle.y, middle.z);
        if (lying) {
            pose.mulPose(Axis.ZP.rotationDegrees(90));
        }
        pose.translate(-drawn.x, -drawn.y, -drawn.z);
        PartModels.draw(PartModels.bracket(card), pose, buffers, light);
        pose.popPose();
    }

    private static void memoryCard(PcCaseBlockEntity computer, PoseStack pose, MultiBufferSource buffers) {
        for (int i = 0; computer.hasMemoryCard() && i < CaseBack.CARDS; i++) {
            if (computer.card(i) == CaseBack.Card.READER) {
                Direction back = back(computer.getBlockState());
                PartModels.plug(Plug.MEMORY_CARD, computer.getLevel(), computer.getBlockPos(), pose, buffers,
                        computer.socket(i).subtract(CableRenderer.step(back, 0.02)), back, computer.isLying());
                return;
            }
        }
    }

    private static void network(PcCaseBlockEntity computer, PoseStack pose, MultiBufferSource buffers) {
        for (int port = 0; port < CaseBack.CARDS; port++) {
            BlockPos antenna = computer.network().antenna(port);
            if (antenna != null) {
                RadioDeviceRenderer.cable(computer.getLevel(), computer.getBlockPos(), pose, buffers,
                        computer.socket(port, CaseBack.ANTENNA_UP), back(computer.getBlockState()), antenna, computer.isLying());
            }
            Coax.Tee tee = computer.network().tee(port);
            if (tee != null) {
                NetworkRenderer.tee(computer.getLevel(), computer.networkNode(port), tee, pose, buffers);
            }
        }
    }


    /** Each cable is drawn once, by the end that comes first. */
    private static void cables(PcCaseBlockEntity computer, PoseStack pose, MultiBufferSource buffers) {
        Level level = computer.getLevel();
        BlockPos pos = computer.getBlockPos();
        for (int i = 0; i < CaseBack.CARDS; i++) {
            BlockPos printer = computer.parallel().cable(i);
            if (printer != null && level.getBlockEntity(printer) instanceof ParallelPeer peer && peer.parallelSocket() != null) {
                Vec3 socket = computer.socket(i), pixels = peer.parallelSocket();
                Direction back = back(computer.getBlockState()), printerBack = back(((BlockEntity) peer).getBlockState());
                Vec3 to = Vec3.atLowerCornerOf(printer.subtract(pos)).add(0.5, pixels.y / 16, 0.5)
                        .add(CableRenderer.step(printerBack, (pixels.z - 8) / 16)).add(CableRenderer.step(printerBack.getCounterClockWise(), (8 - pixels.x) / 16));
                PartModels.plug(Plug.DB25, level, pos, pose, buffers, socket, back, computer.isLying());
                CableRenderer.hang(level, pos, pose, buffers, socket, back, to, printerBack, 0.032, CABLE);
                PartModels.plug(peer.isPrinter() ? Plug.CENTRONICS : Plug.DB25, level, pos, pose, buffers, to, printerBack, true);
            }
        }
        SerialCables.draw(computer, pose, buffers);
    }

    /** Of a state that the caller knows. The world may have air there already when the computer is drawn for the last time. */
    private static Direction back(BlockState state) { return state.getValue(HorizontalDirectionalBlock.FACING).getOpposite(); }

    @Override
    public AABB getRenderBoundingBox(PcCaseBlockEntity computer) { return new AABB(computer.getBlockPos()).inflate(computer.network().hasCables() ? Coax.LONGEST_CABLE + 1 : 13); }

    /** Long cables are seen from their other end, too. */
    @Override
    public boolean shouldRender(PcCaseBlockEntity computer, Vec3 camera) {
        return Vec3.atCenterOf(computer.getBlockPos()).closerThan(camera, computer.network().hasCables() ? 64 : getViewDistance());
    }

    /** The front of a drive in an AT or a tower, over the one of the model, or a plate where there is none. */
    static void drive(PoseStack pose, MultiBufferSource buffers, CaseFront.Face face, boolean dark, FloppyType floppies, Drive state, int light) {
        if (state == Drive.MISSING) {
            box(pose, buffers, dark ? "tc_dark" : "tc_cream", face.plate(), light);
            return;
        }
        boolean small = floppies == FloppyType.F720K || floppies == FloppyType.F1440K;
        box(pose, buffers, small ? "tc_cream" : "tc_dark", face.plate(), light);
        box(pose, buffers, small ? "tc_dark" : "tc_black", face.slot(), light);
        AABB lever = face.lever();
        if (!small && state == Drive.LOADED) {  // turned across the slot
            double x = (lever.minX + lever.maxX) / 2;
            lever = new AABB(x - 0.18, lever.minY, lever.minZ, x + 0.18, face.slot().maxY + 0.1, lever.maxZ);
        }
        box(pose, buffers, small ? "tc_beige" : "tc_grey", lever, light);
        if (state == Drive.EJECTED) {
            AABB slot = face.slot();
            floppy(pose, buffers, slot.minX + 0.1, slot.maxX - 0.1, slot.minY + 0.03, slot.maxY - 0.03, slot.minZ, light);
        }
    }

    /** A streamer: a wide flap with a lamp, and the cassette behind it. */
    static void streamer(PoseStack pose, MultiBufferSource buffers, AABB plate, boolean loaded, int light) {
        double z = plate.minZ - 0.05;  // of the panel
        double x1 = plate.minX + 1.2, x2 = plate.maxX - 1.2, y1 = plate.minY + 0.3, y2 = plate.maxY - 0.2;
        box(pose, buffers, "tc_dark", plate, light);
        box(pose, buffers, "tc_black", x1, y1, z, x2, y2, z + 0.3, light);
        if (loaded) {
            box(pose, buffers, "tc_grey", x1 + 0.3, y1 + 0.1, z - 0.5, x2 - 0.3, y2 - 0.15, z + 0.2, light);
            box(pose, buffers, "tc_silver", x1 + 0.3, y1 + 0.1, z - 0.52, x2 - 0.3, y1 + 0.25, z + 0.2, light);
        }
        box(pose, buffers, loaded ? "tc_green" : "tc_edge", plate.maxX - 0.8, plate.minY + 0.3, z - 0.05, plate.maxX - 0.4, plate.minY + 0.5, z + 0.2, light);
    }

    static void box(PoseStack pose, MultiBufferSource buffers, String texture, AABB box, int light) {
        box(pose, buffers, texture, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, light);
    }

    private static void floppy(PoseStack pose, MultiBufferSource buffers, double x1, double x2, double y1, double y2, double z, int light) {
        box(pose, buffers, "xt_disk", x1, y1, z + OUT, x2, y2, z + 0.3, light);
        double middle = (x1 + x2) / 2, half = (x2 - x1) * 0.36;
        box(pose, buffers, "xt_disk_label", middle - half, y2, z + OUT + 0.3, middle + half, y2 + 0.03, z + OUT + 1.7, light);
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
