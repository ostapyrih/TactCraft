package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.block.RadioModemBlockEntity;

/** Draws the cable from a radio modem to its antenna. */
final class RadioModemRenderer implements BlockEntityRenderer<RadioModemBlockEntity> {
    @Override
    public void render(RadioModemBlockEntity modem, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        if (modem.antennaPos() == null) {
            return;
        }
        Direction back = modem.getBlockState().getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        Vec3 from = new Vec3(0.5, 2 / 16.0, 0.5).add(CableRenderer.step(back, 5 / 16.0))
                .add(CableRenderer.step(back.getClockWise(), 1.5 / 16));
        PartModels.plug(PartModels.Plug.BNC, modem.getLevel(), modem.getBlockPos(), pose, buffers, from, back, false);
        from = from.add(CableRenderer.step(back, 0.07));
        Vec3 to = Vec3.atLowerCornerOf(modem.antennaPos().subtract(modem.getBlockPos())).add(0.5, 0.06, 0.5);
        CableRenderer.draw(modem.getLevel(), modem.getBlockPos(), pose, buffers, from, to, CableRenderer.step(back, 0.2),
                Math.min(0.6, 0.05 * from.distanceTo(to)), 0.022, 0xFF1E1E20);
    }

    @Override
    public AABB getRenderBoundingBox(RadioModemBlockEntity modem) {
        AABB box = new AABB(modem.getBlockPos());
        return modem.antennaPos() == null ? box : box.minmax(new AABB(modem.antennaPos()));
    }
}
