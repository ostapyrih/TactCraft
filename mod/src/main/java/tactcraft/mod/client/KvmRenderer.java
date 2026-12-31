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
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.KvmBlockEntity;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.PeripheralBlockEntity.Port;
import tactcraft.mod.client.PartModels.Plug;

/** Draws the cables from a switch box to its computers. Each has three plugs at both ends. */
final class KvmRenderer implements BlockEntityRenderer<KvmBlockEntity> {
    private static final int COLOR = 0xFF55524A;

    @Override
    public void render(KvmBlockEntity box, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = box.getLevel();
        BlockPos pos = box.getBlockPos();
        Direction back = box.getBlockState().getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        for (int i = 0; i < KvmBlockEntity.COMPUTERS; i++) {
            if (box.computer(i) == null || !(level.getBlockEntity(box.computer(i)) instanceof PcCaseBlockEntity computer) || computer.videoCard() < 0) {
                continue;
            }
            BlockState state = computer.getBlockState();
            Direction caseBack = state.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
            Vec3 corner = Vec3.atLowerCornerOf(box.computer(i).subtract(pos));
            for (Port port : Port.values()) {
                Plug plug = port == Port.VIDEO ? Plug.DE15 : Plug.PS2;
                Vec3 from = box.socket(i, port);
                Vec3 to = corner.add(CaseBack.socket(state, port == Port.VIDEO ? computer.videoCard() : port == Port.MOUSE ? CaseBack.MOUSE : CaseBack.KEYBOARD_PS2));
                CableRenderer.hang(level, pos, pose, buffers, from, back, to, caseBack, port == Port.VIDEO ? 0.02 : 0.012, COLOR);
                PartModels.plug(plug, level, pos, pose, buffers, from, back, true);
                PartModels.plug(plug, level, pos, pose, buffers, to, caseBack, port == Port.VIDEO && CaseBack.isLying(computer.type()));
            }
        }
    }

    @Override
    public AABB getRenderBoundingBox(KvmBlockEntity box) { return new AABB(box.getBlockPos()).inflate(KvmBlockEntity.CABLE_LENGTH + 1); }

    @Override
    public int getViewDistance() { return 32; }
}
