package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import tactcraft.mod.sound.AudioCables;
import tactcraft.mod.sound.SpeakersBlockEntity;

/** Draws the cables of a pair of speakers. */
final class SpeakersRenderer implements BlockEntityRenderer<SpeakersBlockEntity> {
    @Override
    public void render(SpeakersBlockEntity speakers, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        AudioCableRenderer.toSpeakers(speakers, speakers.getBlockState().getValue(HorizontalDirectionalBlock.FACING), pose, buffers);
    }

    @Override
    public AABB getRenderBoundingBox(SpeakersBlockEntity speakers) { return new AABB(speakers.getBlockPos()).inflate(AudioCables.REACH + 1); }

    @Override
    public int getViewDistance() { return 32; }
}
