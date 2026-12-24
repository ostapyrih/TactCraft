package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.block.AntennaBlock;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.radio.RadioDeviceBlockEntity;

/** Draws the cables from a radio to its antennas. */
class RadioDeviceRenderer<T extends RadioDeviceBlockEntity> implements BlockEntityRenderer<T> {
    private static final int COLOR = 0xFF1E1E20;

    @Override
    public void render(T device, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction facing = device.getBlockState().getValue(HorizontalDirectionalBlock.FACING), back = facing.getOpposite();
        for (int i = 0; i < device.sockets().size(); i++) {
            BlockPos antenna = device.antennaPos(i);
            if (antenna == null) {
                continue;
            }
            Vec3 from = FacingBlock.turned(facing, device.sockets().get(i));
            PartModels.plug(PartModels.Plug.BNC, device.getLevel(), device.getBlockPos(), pose, buffers, from, back, false);
            from = from.add(CableRenderer.step(back, 0.07));
            BlockState state = device.getLevel().getBlockState(antenna);
            Vec3 to = Vec3.atLowerCornerOf(antenna.subtract(device.getBlockPos()));
            if (state.getBlock() instanceof AntennaBlock) {
                Direction antennaBack = state.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
                to = to.add(AntennaBlock.socket(state));
                PartModels.plug(PartModels.Plug.BNC, device.getLevel(), device.getBlockPos(), pose, buffers, to, antennaBack, false);
                to = to.add(CableRenderer.step(antennaBack, 0.07));
            } else {
                to = to.add(0.5, 0.06, 0.5);
            }
            CableRenderer.draw(device.getLevel(), device.getBlockPos(), pose, buffers, from, to, CableRenderer.step(back, 0.2),
                    Math.min(0.6, 0.05 * from.distanceTo(to)), 0.022, COLOR);
        }
    }

    @Override
    public AABB getRenderBoundingBox(T device) {
        AABB box = new AABB(device.getBlockPos());
        for (int i = 0; i < device.sockets().size(); i++) {
            if (device.antennaPos(i) != null) {
                box = box.minmax(new AABB(device.antennaPos(i)));
            }
        }
        return box;
    }
}
