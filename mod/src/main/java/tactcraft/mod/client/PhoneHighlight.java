package tactcraft.mod.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import tactcraft.mod.block.CaseFront;
import tactcraft.mod.telephone.ExchangeBlockEntity;
import tactcraft.mod.telephone.ExchangeSockets;
import tactcraft.mod.telephone.PhoneBlock;
import tactcraft.mod.telephone.PhoneKeys;

/** Outlines the key of a telephone or the socket of an exchange under the cross-hair and says what it is. */
final class PhoneHighlight {
    private PhoneHighlight() { }

    static void outline(RenderHighlightEvent.Block event) {
        Level level = Minecraft.getInstance().level;
        BlockHitResult hit = event.getTarget();
        if (level == null) {
            return;
        }
        int socket = ExchangeSockets.at(level, hit);
        AABB box = socket >= 0 ? ExchangeSockets.box(socket) : PhoneKeys.box(level, hit);
        if (box != null) {
            Direction facing = level.getBlockState(hit.getBlockPos()).getValue(HorizontalDirectionalBlock.FACING);
            LevelRenderer.renderLineBox(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()),
                    CaseFront.turned(box, facing).move(hit.getBlockPos()).move(event.getCamera().getPosition().reverse()), 1, 1, 0.6F, 0.9F);
            event.setCanceled(true);
        }
    }

    static void name(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || mc.level == null || !(mc.hitResult instanceof BlockHitResult hit)) {
            return;
        }
        Component text = label(mc.level, hit);
        if (text != null) {
            graphics.drawCenteredString(mc.font, text, graphics.guiWidth() / 2, graphics.guiHeight() / 2 + 12, 0xFFFFFFFF);
        }
    }

    private static Component label(Level level, BlockHitResult hit) {
        int socket = ExchangeSockets.at(level, hit);
        if (socket >= 0) {
            boolean taken = level.getBlockEntity(hit.getBlockPos()) instanceof ExchangeBlockEntity exchange && exchange.device(socket) != null;
            return Component.translatable(taken ? "gui.tactcraft.line_taken" : "gui.tactcraft.line", socket + 1);
        }
        char key = PhoneKeys.at(level, hit);
        if (key != PhoneKeys.NONE) {
            return Component.literal(String.valueOf(key));
        }
        var state = level.getBlockState(hit.getBlockPos());
        return !(state.getBlock() instanceof PhoneBlock) ? null
                : Component.translatable(state.getValue(PhoneBlock.OFF_HOOK) ? "gui.tactcraft.hang_up" : "gui.tactcraft.pick_up");
    }
}
