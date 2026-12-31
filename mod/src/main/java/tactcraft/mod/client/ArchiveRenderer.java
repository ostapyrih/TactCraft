package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.phys.AABB;
import tactcraft.mod.archive.ArchiveBlockEntity;
import tactcraft.mod.block.TerminalBlockEntity;

/** Draws the cable of an archive to a modem. Computers and terminals draw theirs. */
final class ArchiveRenderer implements BlockEntityRenderer<ArchiveBlockEntity> {
    @Override
    public void render(ArchiveBlockEntity archive, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (archive.cable(0) != null && !(archive.getLevel().getBlockEntity(archive.cable(0).pos()) instanceof TerminalBlockEntity)) {
            SerialCables.drawBetweenDevices(archive, pose, buffers);
        }
    }

    @Override
    public AABB getRenderBoundingBox(ArchiveBlockEntity archive) { return new AABB(archive.getBlockPos()).inflate(13); }
}
