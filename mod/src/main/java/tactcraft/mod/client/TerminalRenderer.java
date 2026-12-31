package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import tactcraft.mod.block.TerminalBlockEntity;

/** Draws the picture of a terminal, and its cable when that does not go to a computer. */
final class TerminalRenderer implements BlockEntityRenderer<TerminalBlockEntity> {
    @Override
    public void render(TerminalBlockEntity terminal, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        SerialCables.drawBetweenDevices(terminal, pose, buffers);
        RemoteScreens.RemoteScreen screen = RemoteScreens.get(terminal.getBlockPos());
        if (screen == null) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - terminal.getBlockState().getValue(HorizontalDirectionalBlock.FACING).toYRot()));
        pose.translate(-0.5, 0, -0.5);
        MonitorRenderer.picture(screen, pose, buffers, 12.1F / 16, 3.9F / 16, 11.1F / 16, 5 / 16F, 0.32F / 16, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(TerminalBlockEntity terminal) { return new AABB(terminal.getBlockPos()).inflate(13); }
}
