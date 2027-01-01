package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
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
        SerialCables.drawToForeign(device, pose, buffers);
        Direction facing = device.getBlockState().getValue(HorizontalDirectionalBlock.FACING), back = facing.getOpposite();
        for (int i = 0; i < device.sockets().size(); i++) {
            BlockPos antenna = device.antennaPos(i);
            if (antenna == null) {
                continue;
            }
            cable(device.getLevel(), device.getBlockPos(), pose, buffers, FacingBlock.turned(facing, device.sockets().get(i)), back, antenna, false);
        }
    }

    /** @param from the socket, in blocks from the corner of the block of the radio */
    static void cable(Level level, BlockPos origin, PoseStack pose, MultiBufferSource buffers, Vec3 from, Direction back, BlockPos antenna, boolean lying) {
        PartModels.plug(PartModels.Plug.BNC, level, origin, pose, buffers, from, back, lying);
        from = from.add(CableRenderer.step(back, 0.07));
        BlockState state = level.getBlockState(antenna);
        Vec3 to = Vec3.atLowerCornerOf(antenna.subtract(origin));
        if (state.getBlock() instanceof AntennaBlock) {
            Direction antennaBack = state.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
            to = to.add(AntennaBlock.socket(state));
            PartModels.plug(PartModels.Plug.BNC, level, origin, pose, buffers, to, antennaBack, false);
            to = to.add(CableRenderer.step(antennaBack, 0.07));
        } else {
            to = to.add(0.5, 0.06, 0.5);
        }
        CableRenderer.draw(level, origin, pose, buffers, from, to, CableRenderer.step(back, 0.2), Math.min(0.6, 0.05 * from.distanceTo(to)), 0.022, COLOR);
    }

    @Override
    public AABB getRenderBoundingBox(T device) {
        AABB box = new AABB(device.getBlockPos());
        for (int i = 0; i < device.sockets().size(); i++) {
            if (device.antennaPos(i) != null) {
                box = box.minmax(new AABB(device.antennaPos(i)));
            }
        }
        return SerialCables.box(device, box);
    }
}
