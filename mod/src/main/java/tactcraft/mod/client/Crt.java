package tactcraft.mod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import tactcraft.mod.TactCraft;

/** Draws a picture in a window the way a picture tube shows it. */
final class Crt {
    private static ShaderInstance shader;

    private Crt() { }

    static void register(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), TactCraft.id("crt"), DefaultVertexFormat.POSITION_TEX), loaded -> shader = loaded);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * @param texture one that blends its pixels
     * @param sourceWidth its size in pixels
     * @param tube whether it looks like a tube; otherwise it is only enlarged evenly
     */
    static void draw(GuiGraphics graphics, ResourceLocation texture, int left, int top, int width, int height, int sourceWidth, int sourceHeight, boolean tube) {
        graphics.flush();
        float scale = (float) Minecraft.getInstance().getWindow().getGuiScale();
        shader.safeGetUniform("SourceSize").set((float) sourceWidth, (float) sourceHeight);
        shader.safeGetUniform("OutputSize").set(width * scale, height * scale);
        shader.safeGetUniform("Tube").set(tube ? 1F : 0F);
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.disableBlend();
        Matrix4f matrix = graphics.pose().last().pose();
        var out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        out.addVertex(matrix, left, top, 0).setUv(0, 0);
        out.addVertex(matrix, left, top + height, 0).setUv(0, 1);
        out.addVertex(matrix, left + width, top + height, 0).setUv(1, 1);
        out.addVertex(matrix, left + width, top, 0).setUv(1, 0);
        BufferUploader.drawWithShader(out.buildOrThrow());
    }
}
