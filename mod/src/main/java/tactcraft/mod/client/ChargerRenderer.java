package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import tactcraft.mod.walkie.ChargerBlockEntity;

/** Stands the radio in its cradle. */
final class ChargerRenderer implements BlockEntityRenderer<ChargerBlockEntity> {
    private final ItemRenderer items;

    ChargerRenderer(BlockEntityRendererProvider.Context context) { items = context.getItemRenderer(); }

    @Override
    public void render(ChargerBlockEntity charger, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        SerialCables.drawToForeign(charger, pose, buffers);
        if (charger.content().isEmpty()) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - charger.getBlockState().getValue(HorizontalDirectionalBlock.FACING).toYRot()));
        // The model stands in the middle of its block; its foot goes into the recess.
        pose.translate(0, 0.5 + 2.4 / 16, -1.0 / 16);
        items.renderStatic(charger.content(), ItemDisplayContext.NONE, light, overlay, pose, buffers, charger.getLevel(), 0);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(ChargerBlockEntity charger) { return SerialCables.box(charger, new AABB(charger.getBlockPos())); }
}
