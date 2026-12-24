package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** Like RenderType.text, but blends the texture: unblended, small text loses whole strokes at a distance. */
final class ScreenRenderType extends RenderStateShard {
    private static final Function<ResourceLocation, RenderType> TYPES = Util.memoize(texture ->
            RenderType.create("tactcraft_screen", DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,
                    VertexFormat.Mode.QUADS, 256, false, false, RenderType.CompositeState.builder()
                            .setShaderState(RENDERTYPE_TEXT_SHADER)
                            .setTextureState(new TextureStateShard(texture, true, false))
                            .setLightmapState(LIGHTMAP)
                            .createCompositeState(false)));

    private ScreenRenderType() {
        super("", () -> { }, () -> { });
    }

    static RenderType of(ResourceLocation texture) { return TYPES.apply(texture); }
}
