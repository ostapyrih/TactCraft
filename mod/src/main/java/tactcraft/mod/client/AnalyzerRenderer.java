package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import org.joml.Matrix4f;
import tactcraft.mod.radio.AnalyzerBlockEntity;

/** Draws the screen of a spectrum analyser. */
final class AnalyzerRenderer extends RadioDeviceRenderer<AnalyzerBlockEntity> {
    /** The glass of the model, in blocks. It faces north. */
    private static final float LEFT = 10.2F / 16, RIGHT = 2F / 16, TOP = 9F / 16, BOTTOM = 3.5F / 16, Z = 0.62F / 16;

    @Override
    public void render(AnalyzerBlockEntity analyzer, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        super.render(analyzer, partialTick, pose, buffers, light, overlay);
        Spectra.Picture picture = Spectra.get(analyzer.getBlockPos());
        if (picture == null) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - analyzer.getBlockState().getValue(HorizontalDirectionalBlock.FACING).toYRot()));
        pose.translate(-0.5, 0, -0.5);
        VertexConsumer out = buffers.getBuffer(ScreenRenderType.of(picture.texture()));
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
