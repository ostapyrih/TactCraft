package tactcraft.mod.client;

import tactcraft.mod.block.ServerRackBlockEntity;
import tactcraft.mod.block.ServerRackBlock;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.CaseFront;
import tactcraft.mod.block.DeviceButton;
import tactcraft.mod.radio.BaseStationBlock;
import tactcraft.mod.block.CaseFront.Drive;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.palmtop.PalmtopBlock;
import tactcraft.mod.palmtop.PalmtopBlockEntity;

/** Outlines the button or port of a case under the cross-hair and says what it is. */
final class CaseHighlight {
    private CaseHighlight() { }

    static void outline(RenderHighlightEvent.Block event) {
        var level = Minecraft.getInstance().level;
        BlockHitResult hit = event.getTarget();
        DeviceButton button = level == null ? null : DeviceButton.at(level, hit);
        if (button != null) {
            LevelRenderer.renderLineBox(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()),
                    button.box().move(button.pos()).move(event.getCamera().getPosition().reverse()), 1, 1, 0.6F, 0.9F);
            event.setCanceled(true);
            return;
        }
        AABB card = level == null ? null : PalmtopBlock.cardAt(level, hit);
        if (card != null) {
            LevelRenderer.renderLineBox(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()),
                    card.move(hit.getBlockPos()).move(event.getCamera().getPosition().reverse()), 1, 1, 0.6F, 0.9F);
            event.setCanceled(true);
            return;
        }
        ServerRackBlockEntity rack = level == null ? null : ServerRackBlock.rack(level, hit.getBlockPos());
        AABB inRack = rack == null ? null : RackLabels.outline(rack, hit);
        if (inRack != null) {
            LevelRenderer.renderLineBox(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()),
                    inRack.move(rack.getBlockPos()).move(event.getCamera().getPosition().reverse()), 1, 1, 0.6F, 0.9F);
            event.setCanceled(true);
            return;
        }
        if (level == null || !(level.getBlockEntity(hit.getBlockPos()) instanceof PcCaseBlockEntity computer)) {
            return;
        }
        Direction facing = level.getBlockState(hit.getBlockPos()).getValue(HorizontalDirectionalBlock.FACING);
        CaseFront part = CaseFront.at(level, hit);
        int port = CaseBack.at(level, hit);
        if (part == null && (port < 0 || label(level, hit, port) == null)) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        AABB box = (part != null ? part.outline(computer) : CaseFront.turned(CaseBack.outline(computer.type(), port, computer.serial().hasSeveral(port)).inflate(0, 0, 0.1), facing))
                .move(hit.getBlockPos()).move(camera.reverse());
        LevelRenderer.renderLineBox(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()), box, 1, 1, 0.6F, 0.9F);
        event.setCanceled(true);
    }

    static void name(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || mc.level == null || !(mc.hitResult instanceof BlockHitResult hit)) {
            return;
        }
        DeviceButton button = DeviceButton.at(mc.level, hit);
        Component text = button != null ? Component.translatable(button.label(), button.index() + 1)
                : mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof BaseStationBlock ? Component.translatable("gui.tactcraft.hold_to_talk")
                : label(mc.level, hit, CaseBack.at(mc.level, hit));
        if (text != null) {
            graphics.drawCenteredString(mc.font, text, graphics.guiWidth() / 2, graphics.guiHeight() / 2 + 12, 0xFFFFFFFF);
        }
    }

    /** What is under the cross-hair, or null for nothing special. */
    private static Component label(Level level, BlockHitResult hit, int port) {
        if (PalmtopBlock.cardAt(level, hit) != null) {
            return Component.translatable(((PalmtopBlockEntity) level.getBlockEntity(hit.getBlockPos())).hasCard()
                    ? "gui.tactcraft.take_card_a" : "gui.tactcraft.card_slot");
        }
        if (ServerRackBlock.rack(level, hit.getBlockPos()) != null) {
            return RackLabels.label(ServerRackBlock.rack(level, hit.getBlockPos()), hit);
        }
        if (!(level.getBlockEntity(hit.getBlockPos()) instanceof PcCaseBlockEntity computer)) {
            return null;
        }
        CaseFront part = CaseFront.at(level, hit);
        if (part != null) {
            return Component.translatable(key(part, computer));
        }
        return port < 0 ? null : port(computer, port);
    }

    /** What a place at the back of a computer is, or null. */
    static Component port(PcCaseBlockEntity computer, int port) {
        if (port == CaseBack.KEYBOARD) {
            return Component.translatable("gui.tactcraft.port_keyboard");
        }
        if (port == CaseBack.KEYBOARD_PS2 || port == CaseBack.MOUSE) {
            return Component.translatable(port == CaseBack.MOUSE ? "gui.tactcraft.port_mouse" : "gui.tactcraft.port_keyboard_ps2");
        }
        return switch (computer.card(port)) {
            case NONE, FLOPPY, DISK, DISK_AT, IDE, SCSI -> null;  // nothing to connect
            case MDA -> Component.translatable("gui.tactcraft.port_mda");
            case CGA -> Component.translatable("gui.tactcraft.port_cga");
            case EGA -> Component.translatable("gui.tactcraft.port_ega");
            case VGA -> Component.translatable("gui.tactcraft.port_vga");
            case SERIAL, SERIAL_AT, MULTI_SERIAL -> Component.translatable(computer.serial().cable(port) == null ? "gui.tactcraft.port_com"
                    : "gui.tactcraft.port_com_taken", computer.serial().number(port));
            case PARALLEL -> Component.translatable(computer.parallel().cable(port) == null ? "gui.tactcraft.port_lpt"
                    : "gui.tactcraft.port_lpt_taken", computer.parallel().number(port));
            case SOUND -> Component.translatable(computer.soundOutput() == null ? "gui.tactcraft.port_sound" : "gui.tactcraft.port_sound_taken");
            case READER -> Component.translatable(computer.hasMemoryCard() ? "gui.tactcraft.take_card" : "gui.tactcraft.card_slot");
            case WAVELAN -> Component.translatable(computer.network().antenna(port) == null ? "gui.tactcraft.port_antenna" : "gui.tactcraft.port_antenna_taken");
            case ETHERNET, NE2000 -> Component.translatable("gui.tactcraft.port_network", computer.network().text(port, computer.network().state(port)));
        };
    }

    static String key(CaseFront part, PcCaseBlockEntity computer) {
        if (part == CaseFront.POWER) {
            return "gui.tactcraft.power";
        }
        if (part == CaseFront.RESET) {
            return "gui.tactcraft.reset";
        }
        if (part == CaseFront.TAPE) {
            return computer.hasCassette() ? "gui.tactcraft.take_tape" : "gui.tactcraft.streamer";
        }
        Drive drive = computer.drive(part.drive);
        return drive == Drive.EJECTED ? "gui.tactcraft.take_floppy"
                : drive == Drive.EMPTY ? part.drive == 0 ? "gui.tactcraft.drive_a" : "gui.tactcraft.drive_b"
                : part.isLever() ? "gui.tactcraft.eject" : part.drive == 0 ? "gui.tactcraft.drive_a" : "gui.tactcraft.drive_b";
    }
}
