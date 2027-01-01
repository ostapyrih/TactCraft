package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.console.ConsoleBlock;
import tactcraft.mod.console.ConsoleBlockEntity;

/** The gamepads of a console: in front of it, or in the hands of a player. */
final class ConsoleRenderer implements BlockEntityRenderer<ConsoleBlockEntity> {
    private static final int CORD = 0xFF2A2A2C;
    private static final double THICKNESS = 0.012;
    /** Where the middle of each lies, in pixels of a model that faces north. */
    private static final Vec3[] PLACES = {new Vec3(10.9, 0, 1.3), new Vec3(4.9, 0, 1.3)};

    @Override
    public void render(ConsoleBlockEntity console, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction facing = console.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        BlockPos pos = console.getBlockPos();
        if (console.sticker() != null) {  // on the cartridge, which looks out at the top
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
            pose.translate(-0.5, 0, -0.5);
            Stickers.draw(console.sticker(), false, false, pose, buffers, 6.5F / 16, 7.3F / 16, 3F / 16, 7.03F / 16, light);
            pose.popPose();
        }
        for (int i = 0; i < ConsoleBlockEntity.GAMEPADS; i++) {
            if (!console.isPlugged(i)) {
                continue;
            }
            Vec3 socket = FacingBlock.turned(facing, ConsoleBlock.GAMEPAD_SOCKETS.get(i));
            Player player = console.hand(i) == null ? null : console.getLevel().getPlayerByUUID(console.hand(i));
            if (player != null) {
                Vec3 hand = player.getRopeHoldPosition(partialTick).subtract(Vec3.atLowerCornerOf(pos));
                CableRenderer.hang(console.getLevel(), pos, pose, buffers, socket, facing, hand, facing.getOpposite(), THICKNESS, CORD);
                continue;
            }
            Vec3 place = FacingBlock.turned(facing, PLACES[i]);
            pose.pushPose();
            pose.translate(place.x, place.y, place.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
            pose.translate(-0.5, 0, -0.5);
            PartModels.draw(PartModels.GAMEPAD, pose, buffers, light);
            pose.popPose();
            CableRenderer.straight(console.getLevel(), pos, pose, buffers, socket, place.add(0, 0.04, 0).add(CableRenderer.step(facing.getOpposite(), 0.06)), THICKNESS, CORD);
        }
    }

    @Override
    public AABB getRenderBoundingBox(ConsoleBlockEntity console) { return new AABB(console.getBlockPos()).inflate(6); }

    @Override
    public int getViewDistance() { return 32; }
}
