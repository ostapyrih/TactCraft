package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Draws a device only while its block is there. Minecraft goes on drawing a broken one until it has built the
 * chunk anew, and by then the world has air in its place, which has no front and no sockets.
 */
record PresentOnly<T extends BlockEntity>(BlockEntityRenderer<T> renderer) implements BlockEntityRenderer<T> {
    @Override
    public void render(T entity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!entity.isRemoved() && entity.getLevel().getBlockState(entity.getBlockPos()).is(entity.getBlockState().getBlock())) {
            renderer.render(entity, partialTick, pose, buffers, light, overlay);
        }
    }

    @Override
    public boolean shouldRenderOffScreen(T entity) { return renderer.shouldRenderOffScreen(entity); }

    @Override
    public int getViewDistance() { return renderer.getViewDistance(); }

    @Override
    public boolean shouldRender(T entity, Vec3 camera) { return renderer.shouldRender(entity, camera); }

    @Override
    public AABB getRenderBoundingBox(T entity) { return renderer.getRenderBoundingBox(entity); }
}
