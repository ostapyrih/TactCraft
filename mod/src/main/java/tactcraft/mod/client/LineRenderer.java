package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.telephone.ExchangeBlock;
import tactcraft.mod.telephone.ExchangeSockets;
import tactcraft.mod.telephone.LineDevice;
import tactcraft.mod.telephone.PhoneModemBlockEntity;

/** Draws the telephone cable from a device to the exchange. */
final class LineRenderer<T extends BlockEntity & LineDevice> implements BlockEntityRenderer<T> {
    private static final int COLOR = 0xFFC9BFA0;

    @Override
    public void render(T device, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockPos pos = device.getBlockPos(), exchange = device.exchangePos();
        Level level = device.getLevel();
        if (exchange == null) {
            return;
        }
        BlockState state = level.getBlockState(exchange);
        if (!(state.getBlock() instanceof ExchangeBlock)) {
            return;  // its chunk is not loaded here
        }
        Direction front = state.getValue(HorizontalDirectionalBlock.FACING);
        Direction back = device.getBlockState().getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        // The socket of a modem is to the left of the middle, seen from behind
        Vec3 from = device instanceof PhoneModemBlockEntity
                ? new Vec3(0.5, 1.7 / 16, 0.5).add(CableRenderer.step(back, 5.3 / 16)).add(CableRenderer.step(back.getClockWise(), 4.3 / 16))
                : new Vec3(0.5, 1.4 / 16, 0.5).add(CableRenderer.step(back, 5.8 / 16));
        Vec3 to = Vec3.atLowerCornerOf(exchange.subtract(pos)).add(ExchangeSockets.socket(front, device.line()));
        PartModels.plug(PartModels.Plug.RJ11, level, pos, pose, buffers, from, back, false);
        PartModels.plug(PartModels.Plug.RJ11, level, pos, pose, buffers, to, front, false);
        CableRenderer.hang(level, pos, pose, buffers, from, back, to, front, 0.012, COLOR);
    }

    @Override
    public AABB getRenderBoundingBox(T device) {
        AABB box = new AABB(device.getBlockPos());
        return device.exchangePos() == null ? box : box.minmax(new AABB(device.exchangePos())).inflate(0.5);
    }
}
