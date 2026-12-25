package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.phys.AABB;
import tactcraft.mod.mobile.TowerBlockEntity;

/** The cabinet of a tower has cables of both kinds: to its antennas and to the switching centre. */
final class TowerRenderer implements BlockEntityRenderer<TowerBlockEntity> {
    private final RadioDeviceRenderer<TowerBlockEntity> antennas = new RadioDeviceRenderer<>();
    private final WireRenderer<TowerBlockEntity> trunk = new WireRenderer<>();

    @Override
    public void render(TowerBlockEntity tower, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        antennas.render(tower, partialTick, pose, buffers, light, overlay);
        trunk.render(tower, partialTick, pose, buffers, light, overlay);
    }

    @Override
    public AABB getRenderBoundingBox(TowerBlockEntity tower) {
        return antennas.getRenderBoundingBox(tower).minmax(trunk.getRenderBoundingBox(tower));
    }

    @Override
    public int getViewDistance() { return trunk.getViewDistance(); }
}
