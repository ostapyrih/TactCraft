package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import tactcraft.mod.block.Connections;
import tactcraft.mod.block.MonitorBlock;
import tactcraft.mod.block.MonitorBlockEntity;

/** Draws the picture on the glass of a monitor. */
final class MonitorRenderer implements BlockEntityRenderer<MonitorBlockEntity> {
    /** The glass of the model, in blocks. It faces north. */
    private static final float LEFT = 13 / 16F, RIGHT = 3 / 16F, TOP = 12.5F / 16, BOTTOM = 5 / 16F, Z = 0.33F / 16;

    @Override
    public int getViewDistance() { return 32; }

    @Override
    public void render(MonitorBlockEntity monitor, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        BlockState state = monitor.getBlockState();
        BlockPos pcCase = Connections.findCase(monitor.getLevel(), monitor.getBlockPos());
        RemoteScreens.RemoteScreen screen = pcCase == null ? null : RemoteScreens.get(pcCase);
        if (screen == null || !(state.getBlock() instanceof MonitorBlock block)
                || block.signal() != screen.frame().card()) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, state.getValue(MonitorBlock.ON_CASE) ? -MonitorBlock.DROP / 16 : 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(HorizontalDirectionalBlock.FACING).toYRot()));
        pose.translate(-0.5, 0, -0.5);
        VertexConsumer out = buffers.getBuffer(ScreenRenderType.of(screen.texture()));
        Matrix4f matrix = pose.last().pose();
        vertex(out, matrix, LEFT, TOP, 0, 0);
        vertex(out, matrix, LEFT, BOTTOM, 0, 1);
        vertex(out, matrix, RIGHT, BOTTOM, 1, 1);
        vertex(out, matrix, RIGHT, TOP, 1, 0);
        pose.popPose();
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, float x, float y, float u, float v) {
        out.addVertex(matrix, x, y, Z).setColor(-1).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }
}
