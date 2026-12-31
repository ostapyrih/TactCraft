package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.CaseFront.Drive;
import tactcraft.mod.block.RackLayout;
import tactcraft.mod.block.RackServer;
import tactcraft.mod.block.ServerRackBlockEntity;
import tactcraft.mod.ethernet.HubBlock;
import tactcraft.mod.ethernet.TwistedPairs;

/** Draws what is in a server rack, and its cables. */
final class RackRenderer implements BlockEntityRenderer<ServerRackBlockEntity> {
    @Override
    public void render(ServerRackBlockEntity rack, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = rack.getLevel();
        for (int i = 0; i < RackLayout.SERVERS; i++) {
            if (rack.server(i) != null) {
                CaseRenderer.outside(rack.server(i), pose, buffers);
            }
        }
        for (int i = RackLayout.SERVERS; i < rack.bnc(); i++) {
            NetworkRenderer.pair(level, rack.node(i), rack.other(i), pose, buffers);
        }
        if (rack.tee() != null) {
            NetworkRenderer.tee(level, rack.node(rack.bnc()), rack.tee(), pose, buffers);
        }
        Direction facing = rack.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        for (int i = 0; i < RackLayout.SERVERS; i++) {
            if (rack.server(i) != null) {
                // The upper two are in the upper block
                var half = i < 2 ? rack.getBlockPos().above() : rack.getBlockPos();
                server(rack.server(i), i, pose, buffers, LevelRenderer.getLightColor(level, half.relative(facing)),
                        LevelRenderer.getLightColor(level, half.relative(facing.getOpposite())));
            }
        }
        int front = LevelRenderer.getLightColor(level, rack.getBlockPos().above().relative(facing));
        if (rack.hubKind() != null) {
            shelf(rack.hubKind() == HubBlock.Kind.SWITCH ? PartModels.RACK_SWITCH : PartModels.RACK_HUB, RackLayout.place(RackLayout.Kind.HUB, 0).minY, pose, buffers, front);
            for (int i = 0; rack.hubWorks() && i < rack.bnc(); i++) {
                if (i < RackLayout.SERVERS ? rack.server(i) != null && rack.server(i).isOn() : rack.other(i) != null) {
                    CaseRenderer.box(pose, buffers, "tc_green", RackLayout.hubLamp(i), LightTexture.FULL_BRIGHT);
                }
            }
        }
        if (!rack.kvm().isEmpty()) {
            shelf(PartModels.RACK_KVM, RackLayout.place(RackLayout.Kind.SCREEN, 0).minY, pose, buffers, front);
            AABB button = RackLayout.select(rack.selected());
            CaseRenderer.box(pose, buffers, "tc_green", button.inflate(-0.35, -0.35, 0.03), LightTexture.FULL_BRIGHT);
        }
        pose.popPose();
    }

    private static void server(RackServer server, int shelf, PoseStack pose, MultiBufferSource buffers, int front, int back) {
        shelf(PartModels.RACK_SERVER, RackLayout.bottom(shelf), pose, buffers, front);
        for (int i = 0; i < 3; i++) {
            var type = i < 2 ? server.driveType(i) : null;
            var face = RackLayout.drive(shelf, i, type);
            if (i == 2 && server.hasStreamer()) {
                CaseRenderer.streamer(pose, buffers, face.plate(), server.hasCassette(), front);
            } else {
                CaseRenderer.drive(pose, buffers, face, true, type, i < 2 ? server.drive(i) : Drive.MISSING, front);
            }
        }
        if (server.isOn()) {
            CaseRenderer.box(pose, buffers, "tc_green", RackLayout.lamp(shelf), LightTexture.FULL_BRIGHT);
        }
        for (int i = 0; i < CaseBack.CARDS; i++) {
            CaseRenderer.bracket(server.card(i), RackLayout.card(shelf, i), false, pose, buffers, back);
        }
    }

    private static void shelf(net.minecraft.client.resources.model.ModelResourceLocation model, double y, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(0, y / 16, 0);
        PartModels.draw(model, pose, buffers, light);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(ServerRackBlockEntity rack) { return new AABB(rack.getBlockPos()).expandTowards(0, 1, 0).inflate(TwistedPairs.LONGEST_CABLE + 1); }

    /** Long cables are seen from their other end, too. */
    @Override
    public boolean shouldRender(ServerRackBlockEntity rack, Vec3 camera) { return Vec3.atCenterOf(rack.getBlockPos()).closerThan(camera, 64); }
}
