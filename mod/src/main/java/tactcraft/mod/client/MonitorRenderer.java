package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import tactcraft.mod.block.Connections;
import tactcraft.mod.block.MonitorBlock;
import tactcraft.mod.block.MonitorBlockEntity;

/** Draws the picture on the glass of a monitor, and its cable. */
final class MonitorRenderer extends CableRenderer<MonitorBlockEntity> {
    /** The glass of the model, in blocks. It faces north. */
    private static final float LEFT = 13 / 16F, RIGHT = 3 / 16F, TOP = 12.5F / 16, BOTTOM = 5 / 16F, Z = 0.33F / 16;

    @Override
    public void render(MonitorBlockEntity monitor, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        super.render(monitor, partialTick, pose, buffers, light, overlay);
        BlockState state = monitor.getBlockState();
        BlockPos pcCase = Connections.findCase(monitor.getLevel(), monitor.getBlockPos());
        RemoteScreens.RemoteScreen screen = pcCase == null ? null : RemoteScreens.get(pcCase);
        if (screen == null || !state.getValue(MonitorBlock.LIT) || !(state.getBlock() instanceof MonitorBlock block)
                || block.signal() != screen.frame().card()) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, state.getValue(MonitorBlock.ON_CASE) ? -MonitorBlock.DROP / 16 : 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(HorizontalDirectionalBlock.FACING).toYRot()));
        pose.translate(-0.5, 0, -0.5);
        picture(screen, pose, buffers, LEFT, RIGHT, TOP, BOTTOM, Z, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    /** The picture of a computer on a glass that faces north. */
    static void picture(RemoteScreens.RemoteScreen screen, PoseStack pose, MultiBufferSource buffers, float left, float right,
                        float top, float bottom, float z, int light) {
        VertexConsumer out = buffers.getBuffer(ScreenRenderType.of(screen.texture()));
        Matrix4f matrix = pose.last().pose();
        vertex(out, matrix, left, top, z, 0, 0, light);
        vertex(out, matrix, left, bottom, z, 0, 1, light);
        vertex(out, matrix, right, bottom, z, 1, 1, light);
        vertex(out, matrix, right, top, z, 1, 0, light);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, float x, float y, float z, float u, float v, int light) {
        out.addVertex(matrix, x, y, z).setColor(-1).setUv(u, v).setLight(light);
    }
}
