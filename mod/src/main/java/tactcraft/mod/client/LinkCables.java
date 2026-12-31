package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import tactcraft.mod.network.PocketPayloads;

/** Draws the cables between players with pocket consoles. */
final class LinkCables {
    private static final int COLOR = 0xFF4A4A52;
    /** The server says every second that a cable is still there. */
    private static final int TICKS = 30;
    private static final Map<PocketPayloads.Cable, Long> SHOWN = new HashMap<>();

    private LinkCables() { }

    static void show(PocketPayloads.Cable cable) { SHOWN.put(cable, Minecraft.getInstance().level.getGameTime() + TICKS); }

    static void render(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || SHOWN.isEmpty() || mc.level == null) {
            return;
        }
        long now = mc.level.getGameTime();
        SHOWN.values().removeIf(until -> until < now || until > now + TICKS);
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var buffers = mc.renderBuffers().bufferSource();
        for (PocketPayloads.Cable cable : SHOWN.keySet()) {
            Entity first = mc.level.getEntity(cable.first()), second = mc.level.getEntity(cable.second());
            if (first != null && second != null) {
                Vec3 from = hands(first, partial), to = hands(second, partial);
                BlockPos origin = BlockPos.containing(from);
                Vec3 corner = Vec3.atLowerCornerOf(origin);
                PoseStack pose = event.getPoseStack();
                pose.pushPose();
                pose.translate(corner.x - camera.x, corner.y - camera.y, corner.z - camera.z);
                CableRenderer.draw(mc.level, origin, pose, buffers, from.subtract(corner), to.subtract(corner), Vec3.ZERO, 0.3, 0.015, COLOR);
                pose.popPose();
            }
        }
        buffers.endBatch();
    }

    /** Where somebody holds a console, roughly. */
    private static Vec3 hands(Entity player, float partial) {
        float turn = Mth.lerp(partial, player.yRotO, player.getYRot()) * Mth.DEG_TO_RAD;
        return player.getPosition(partial).add(-Mth.sin(turn) * 0.45, 0.95, Mth.cos(turn) * 0.45);
    }
}
