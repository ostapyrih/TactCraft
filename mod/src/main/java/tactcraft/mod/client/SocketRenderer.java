package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import tactcraft.mod.block.SocketLayout;

/** Draws the sockets that the mod itself has put on blocks of other mods, which may have no renderer. */
final class SocketRenderer {
    private static final int DISTANCE = 48;

    private SocketRenderer() { }

    static void render(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || mc.level == null) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        boolean any = false;
        for (BlockEntity owner : SocketLayout.drawnIn(mc.level)) {
            BlockPos pos = owner.getBlockPos();
            if (!pos.closerToCenterThan(camera, DISTANCE) || !event.getFrustum().isVisible(new AABB(pos).inflate(0.1))
                    || mc.level.getBlockEntity(pos) != owner) {
                continue;
            }
            PoseStack pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
            for (SocketLayout.Placed placed : SocketLayout.of(owner)) {
                PartModels.socket(placed.kind(), mc.level, pos, pose, buffers, placed.place().at(owner.getBlockState()), placed.place().out(owner.getBlockState()));
            }
            pose.popPose();
            any = true;
        }
        if (any) {
            buffers.endBatch();
        }
    }
}
