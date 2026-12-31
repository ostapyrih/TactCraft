package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.client.PartModels.Plug;
import tactcraft.mod.sound.SpeakersBlock;
import tactcraft.mod.sound.SpeakersBlockEntity;
import tactcraft.mod.tv.TvBlockEntity;
import tactcraft.mod.tv.TvInput;

/** Draws the cables from sound cards. */
final class AudioCableRenderer {
    private static final int COLOR = 0xFF2A2A2C;
    private static final double THICKNESS = 0.012;

    private AudioCableRenderer() { }

    static void toSpeakers(SpeakersBlockEntity speakers, Direction facing, PoseStack pose, MultiBufferSource buffers) {
        Level level = speakers.getLevel();
        BlockPos pos = speakers.getBlockPos();
        Direction back = facing.getOpposite();
        // Between the two, along the floor.
        Vec3 right = FacingBlock.turned(facing, new Vec3(4.8, 0.4, 11.4)), left = FacingBlock.turned(facing, new Vec3(11.2, 0.4, 11.4));
        CableRenderer.straight(level, pos, pose, buffers, right, left, THICKNESS, COLOR);
        Vec3 from = FacingBlock.turned(facing, SpeakersBlock.SOCKET);
        if (card(level, pos, speakers.soundSource(), from, back, pose, buffers)) {
            PartModels.plug(Plug.JACK, level, pos, pose, buffers, from, back, false);
        }
    }

    static void toTelevision(TvBlockEntity tv, Direction facing, PoseStack pose, MultiBufferSource buffers) {
        Level level = tv.getLevel();
        BlockPos pos = tv.getBlockPos();
        Direction back = facing.getOpposite();
        Vec3 left = FacingBlock.turned(facing, TvInput.LEFT_SOCKET), right = FacingBlock.turned(facing, TvInput.RIGHT_SOCKET);
        // One cable that parts in two shortly before the plugs.
        Vec3 fork = left.lerp(right, 0.5).add(CableRenderer.step(back, 0.14)).add(0, -0.08, 0);
        if (card(level, pos, tv.soundSource(), fork, back, pose, buffers)) {
            CableRenderer.straight(level, pos, pose, buffers, fork, left.add(CableRenderer.step(back, 0.06)), THICKNESS, COLOR);
            CableRenderer.straight(level, pos, pose, buffers, fork, right.add(CableRenderer.step(back, 0.06)), THICKNESS, COLOR);
            PartModels.plug(Plug.RCA_WHITE, level, pos, pose, buffers, left, back, false);
            PartModels.plug(Plug.RCA_RED, level, pos, pose, buffers, right, back, false);
        }
    }

    /** Draws everything but the plugs at this end. Returns false when there is no cable. */
    private static boolean card(Level level, BlockPos pos, BlockPos source, Vec3 from, Direction back, PoseStack pose, MultiBufferSource buffers) {
        if (source == null || !(level.getBlockEntity(source) instanceof PcCaseBlockEntity computer) || computer.soundCard() < 0) {
            return false;
        }
        Direction caseBack = computer.getBlockState().getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        Vec3 to = Vec3.atLowerCornerOf(source.subtract(pos)).add(computer.socket(computer.soundCard(), CaseBack.AUDIO_UP));
        CableRenderer.hang(level, pos, pose, buffers, from, back, to, caseBack, THICKNESS, COLOR);
        PartModels.plug(Plug.JACK, level, pos, pose, buffers, to, caseBack, computer.isLying());
        return true;
    }
}
