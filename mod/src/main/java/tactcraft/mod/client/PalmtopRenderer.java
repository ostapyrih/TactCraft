package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.palmtop.PalmtopBlock;
import tactcraft.mod.palmtop.PalmtopBlockEntity;

/** Draws the picture on the display of a palmtop, and its cable. */
final class PalmtopRenderer implements BlockEntityRenderer<PalmtopBlockEntity> {
    @Override
    public void render(PalmtopBlockEntity palmtop, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        SerialCables.draw(palmtop, pose, buffers);
        BlockState state = palmtop.getBlockState();
        if (palmtop.hasCard()) {
            PartModels.plug(PartModels.Plug.MEMORY_CARD, palmtop.getLevel(), palmtop.getBlockPos(), pose, buffers,
                    FacingBlock.turned(state.getValue(HorizontalDirectionalBlock.FACING), new Vec3(1.1, 0.75, 9.3)), PalmtopBlock.cardSide(state), true);
        }
        RemoteScreens.RemoteScreen screen = RemoteScreens.get(palmtop.getBlockPos());
        if (screen == null || !state.getValue(PalmtopBlock.OPEN)) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(HorizontalDirectionalBlock.FACING).toYRot()));
        pose.translate(-0.5, 0, -0.5);
        // The display has no light of its own.
        MonitorRenderer.picture(screen, pose, buffers, 13.65F / 16, 2.35F / 16, 9.32F / 16, 3.3F / 16, 11.73F / 16, light);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(PalmtopBlockEntity palmtop) { return new AABB(palmtop.getBlockPos()).inflate(13); }

    @Override
    public int getViewDistance() { return 32; }
}
