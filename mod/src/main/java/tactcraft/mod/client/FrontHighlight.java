package tactcraft.mod.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import tactcraft.mod.block.CaseFront;
import tactcraft.mod.block.CaseFront.Drive;
import tactcraft.mod.block.PcCaseBlockEntity;

/** Outlines the button of a case under the cross-hair and says what it does. */
final class FrontHighlight {
    private FrontHighlight() { }

    static void outline(RenderHighlightEvent.Block event) {
        var level = Minecraft.getInstance().level;
        BlockHitResult hit = event.getTarget();
        CaseFront part = level == null ? null : CaseFront.at(level, hit);
        if (part == null) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        AABB box = part.outline(level.getBlockState(hit.getBlockPos()).getValue(HorizontalDirectionalBlock.FACING))
                .move(hit.getBlockPos()).move(camera.reverse());
        LevelRenderer.renderLineBox(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()), box, 1, 1, 0.6F, 0.9F);
        event.setCanceled(true);
    }

    static void name(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || mc.level == null || !(mc.hitResult instanceof BlockHitResult hit)) {
            return;
        }
        CaseFront part = CaseFront.at(mc.level, hit);
        if (part != null && mc.level.getBlockEntity(hit.getBlockPos()) instanceof PcCaseBlockEntity computer) {
            graphics.drawCenteredString(mc.font, Component.translatable(key(part, computer)),
                    graphics.guiWidth() / 2, graphics.guiHeight() / 2 + 12, 0xFFFFFFFF);
        }
    }

    private static String key(CaseFront part, PcCaseBlockEntity computer) {
        if (part == CaseFront.POWER) {
            return "gui.tactcraft.power";
        }
        Drive drive = computer.drive(part.drive);
        return drive == Drive.EJECTED ? "gui.tactcraft.take_floppy"
                : drive == Drive.EMPTY ? part.drive == 0 ? "gui.tactcraft.drive_a" : "gui.tactcraft.drive_b"
                : part.isLever() ? "gui.tactcraft.eject" : part.drive == 0 ? "gui.tactcraft.drive_a" : "gui.tactcraft.drive_b";
    }
}
