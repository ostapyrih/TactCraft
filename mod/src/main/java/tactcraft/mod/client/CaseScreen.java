package tactcraft.mod.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import tactcraft.emulator.FloppyType;
import tactcraft.mod.Registry;
import tactcraft.mod.computer.CaseHeat;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.computer.CaseMenu;
import tactcraft.mod.computer.CaseType;
import tactcraft.mod.computer.Connector;
import tactcraft.mod.computer.HardwareCheck;

/**
 * The open case seen from above. Empty places show faintly what belongs there, places that take the item in
 * hand light up, and the panel at the side says what is still missing.
 */
final class CaseScreen extends AbstractContainerScreen<CaseMenu> {
    private static final int TEXT = 0xFF3A3626, PALE = 0xFFE4DFC8, RED = 0xFFB02020, GREEN = 0xFF2E7D32, AMBER = 0xFF9A6200;
    private static final int SHELL = 0xFFD2C9A8, LIGHT = 0xFFF0EAD2, SHADE = 0xFF857B5C;
    private static final int METAL = 0xFF6E716F, METAL_DARK = 0xFF4A4D4B, BOARD = 0xFF2F6B40, BOARD_LINE = 0xFF3F8553;
    private static final int SIDE = 188, SIDE_WIDTH = 68, LINE = 10;

    private Button reset;

    CaseScreen(CaseMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = CaseMenu.WIDTH;
        imageHeight = CaseMenu.HEIGHT;
        titleLabelX = 10;
        titleLabelY = 7;
        inventoryLabelX = 11;
        inventoryLabelY = CaseMenu.INVENTORY_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(button("gui.tactcraft.power", CaseMenu.POWER_BUTTON, 18));
        reset = addRenderableWidget(button("gui.tactcraft.reset", CaseMenu.RESET_BUTTON, 39));
    }

    private Button button(String text, int id, int y) {
        return Button.builder(Component.translatable(text),
                        b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id))
                .bounds(leftPos + SIDE, topPos + y, SIDE_WIDTH, 18).build();
    }

    // ---- The case ----

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        panel(g, 0, 0, imageWidth, imageHeight, SHELL, LIGHT, SHADE);
        panel(g, 7, 18, 181, 128, METAL, METAL_DARK, LIGHT);
        boolean board = !menu.parts().getStackInSlot(0).isEmpty();
        panel(g, 10, 21, 112, 126, board ? BOARD : METAL_DARK, board ? BOARD_LINE : METAL_DARK, 0xFF1E2A20);
        if (board) {
            for (int y : new int[] {68, 97}) {
                g.fill(13, y, 109, y + 1, BOARD_LINE);
            }
        }
        panel(g, 117, 21, 179, 52, METAL_DARK, METAL, 0xFF2E302F);
        panel(g, 117, 54, 179, 119, METAL_DARK, METAL, 0xFF2E302F);
        if (menu.parts().type().hasTapeBay()) {
            panel(g, 91, 104, 113, 126, METAL_DARK, METAL, 0xFF2E302F);
        }
        label(g, "gui.tactcraft.cards", 14, 23);
        label(g, "gui.tactcraft.cpu", 14, 70);
        label(g, "gui.tactcraft.bios", 50, 70);
        label(g, "gui.tactcraft.board", 80, 70);
        label(g, "gui.tactcraft.memory", 14, 98);
        label(g, "gui.tactcraft.supply", 121, 23);
        label(g, "gui.tactcraft.drives", 121, 55);
        label(g, "gui.tactcraft.floppies", 121, 87);

        ItemStack carried = menu.getCarried();
        for (Slot slot : menu.slots) {
            boolean part = slot instanceof CaseMenu.PartSlot;
            boolean fits = part && !carried.isEmpty() && !slot.hasItem() && slot.mayPlace(carried);
            g.fill(slot.x - 1, slot.y - 1, slot.x + 17, slot.y + 17, fits ? 0xFF7CFF7C : part ? 0xFF1F2120 : SHADE);
            g.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, fits ? 0xFF3E7A46 : part ? 0xFF8A8D88 : 0xFFAFA685);
        }
        g.pose().popPose();
        for (Slot slot : menu.slots) {
            if (slot instanceof CaseMenu.PartSlot part && !slot.hasItem()) {
                ItemStack hint = example(part);
                int x = leftPos + slot.x, y = topPos + slot.y;
                g.renderFakeItem(hint, x, y);
                g.fill(RenderType.guiGhostRecipeOverlay(), x, y, x + 16, y + 16, 0xB8747773);
            }
        }
    }

    private static void panel(GuiGraphics g, int x1, int y1, int x2, int y2, int fill, int top, int bottom) {
        g.fill(x1, y1, x2, y2, bottom);
        g.fill(x1, y1, x2 - 1, y2 - 1, top);
        g.fill(x1 + 1, y1 + 1, x2 - 1, y2 - 1, fill);
    }

    private void label(GuiGraphics g, String key, int x, int y) {
        g.drawString(font, Component.translatable(key), x, y, PALE, false);
    }

    /** What to show in an empty place. */
    private ItemStack example(CaseMenu.PartSlot slot) {
        int index = slot.getSlotIndex();
        if (CaseInventory.isFloppy(index)) {
            var drive = HardwareCheck.driveType(menu.parts().getStackInSlot(index - CaseInventory.FIRST_FLOPPY + CaseInventory.FIRST_DRIVE));
            return (drive == FloppyType.F1200K ? Registry.FLOPPY_BLANK_1200K : drive == FloppyType.F720K ? Registry.FLOPPY_BLANK_720K
                    : drive == FloppyType.F1440K ? Registry.FLOPPY_BLANK_1440K : Registry.FLOPPY_BLANK).toStack();
        }
        return switch (menu.parts().connector(index)) {
            case BOARD_XT -> Registry.MOTHERBOARD_XT.toStack();
            case CPU_DIP40 -> Registry.CPU_8086.toStack();
            case BIOS_DIP28 -> Registry.BIOS_CHIP.toStack();
            case RAM_DIP -> Registry.RAM_256K.toStack();
            case ISA_8 -> (menu.parts().type() == CaseType.XT ? Registry.CARD_CGA : Registry.CARD_PARALLEL).toStack();
            case ISA_16 -> (menu.parts().type() == CaseType.AT ? Registry.CARD_EGA : Registry.CARD_VGA).toStack();
            case BOARD_AT -> Registry.MOTHERBOARD_286.toStack();
            case BOARD_386 -> Registry.MOTHERBOARD_386.toStack();
            case CPU_PGA68 -> Registry.CPU_286.toStack();
            case CPU_PGA132 -> Registry.CPU_386.toStack();
            case RAM_SIPP -> Registry.RAM_SIPP_256K.toStack();
            case RAM_SIMM -> Registry.RAM_SIMM_1MB.toStack();
            case BAY_FLOPPY_AT -> Registry.FLOPPY_DRIVE_1200K.toStack();
            case BAY_FLOPPY_HD -> Registry.FLOPPY_DRIVE_1440K.toStack();
            case BAY_IDE -> Registry.HARD_DRIVE_100MB.toStack();
            case BAY_SCSI -> Registry.HARD_DRIVE_300MB.toStack();
            case PSU_SERVER -> Registry.PSU_SERVER.toStack();
            case PSU_AT -> (menu.parts().type() == CaseType.AT ? Registry.PSU_AT_200W : Registry.PSU_AT_250W).toStack();
            case BAY_FLOPPY_525 -> Registry.FLOPPY_DRIVE_360K.toStack();
            case BAY_MFM -> Registry.HARD_DRIVE_20MB.toStack();
            case PSU_XT -> Registry.PSU_XT_130W.toStack();
            case BAY_TAPE -> Registry.TAPE_DRIVE.toStack();
            case FAN -> Registry.CASE_FAN.toStack();
            case UPS -> Registry.UPS.toStack();
        };
    }

    // ---- The panel at the side ----

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, TEXT, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TEXT, false);
        int y = 62;
        g.fill(SIDE, y + 1, SIDE + 6, y + 7, menu.isOn() ? 0xFF38E048 : 0xFF4A4D4B);
        g.drawString(font, Component.translatable(menu.isOn() ? "gui.tactcraft.on" : "gui.tactcraft.off"), SIDE + 9, y, TEXT, false);

        y += 13;
        boolean hot = menu.celsius() >= CaseHeat.UNSTABLE;
        g.drawString(font, Component.translatable("gui.tactcraft.status", menu.celsius(), menu.watts()), SIDE, y,
                hot ? RED : TEXT, false);
        bar(g, y + LINE, menu.celsius() / CaseHeat.LIMIT, hot ? RED : menu.celsius() > 45 ? AMBER : GREEN);
        y += 18;
        double needed = menu.parts().peakLoad(), capacity = menu.parts().capacity();
        g.drawString(font, Component.translatable("gui.tactcraft.supply_load", Math.round(needed), Math.round(capacity)),
                SIDE, y, needed > capacity ? RED : TEXT, false);
        bar(g, y + LINE, capacity == 0 ? 0 : needed / capacity, needed > capacity ? RED : GREEN);
        y += 18;
        if (menu.batteryPercent() >= 0) {
            boolean low = menu.batteryPercent() <= 20;
            g.drawString(font, Component.translatable("gui.tactcraft.battery", menu.batteryPercent()), SIDE, y,
                    low ? RED : TEXT, false);
            bar(g, y + LINE, menu.batteryPercent() / 100.0, low ? RED : GREEN);
        }
        y = 132;
        for (Note note : notes()) {
            for (FormattedCharSequence line : font.split(note.text, SIDE_WIDTH + 2)) {
                if (y > imageHeight - LINE) {
                    return;
                }
                g.drawString(font, line, SIDE, y, note.color, false);
                y += 9;
            }
            y += 3;
        }
    }

    private static void bar(GuiGraphics g, int y, double share, int color) {
        g.fill(SIDE, y, SIDE + SIDE_WIDTH, y + 4, 0xFF4A4D4B);
        g.fill(SIDE + 1, y + 1, SIDE + 1 + (int) ((SIDE_WIDTH - 2) * Math.clamp(share, 0, 1)), y + 3, color);
    }

    private record Note(Component text, int color) { }

    /** What keeps the computer from starting, then what is fitted but cannot work. */
    private List<Note> notes() {
        CaseInventory parts = menu.parts();
        List<Note> notes = new ArrayList<>();
        var fault = HardwareCheck.check(parts, true);
        fault.ifPresent(f -> notes.add(new Note(Component.translatable(f.translationKey() + ".short"), RED)));
        if (parts.has(Connector.Kind.FLOPPY_DRIVE) && !HardwareCheck.hasFloppyController(parts)) {
            notes.add(new Note(Component.translatable("gui.tactcraft.no_floppy_card"), AMBER));
        }
        if (parts.has(Connector.Kind.HARD_DISK) && !HardwareCheck.hasHardDiskController(parts)) {
            notes.add(new Note(Component.translatable("gui.tactcraft.no_disk_card"), AMBER));
        }
        if (parts.has(Connector.Kind.TAPE) && !HardwareCheck.hasHardDiskController(parts)) {
            notes.add(new Note(Component.translatable("gui.tactcraft.no_tape_card"), AMBER));
        }
        if (menu.isOn()) {
            notes.add(new Note(Component.translatable("gui.tactcraft.locked"), TEXT));
        } else if (notes.isEmpty()) {
            notes.add(new Note(Component.translatable("gui.tactcraft.ready"), GREEN));
        }
        return notes;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        reset.active = menu.isOn();
        super.render(g, mouseX, mouseY, partialTick);
        if (hoveredSlot instanceof CaseMenu.PartSlot slot && !slot.hasItem() && menu.getCarried().isEmpty()) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable(slot.translationKey()));
            lines.add(Component.translatable("gui.tactcraft.example", example(slot).getHoverName()).withStyle(ChatFormatting.GRAY));
            if (slot.isLocked()) {
                lines.add(Component.translatable("gui.tactcraft.locked").withStyle(ChatFormatting.RED));
            }
            g.renderComponentTooltip(font, lines, mouseX, mouseY);
        } else {
            renderTooltip(g, mouseX, mouseY);
        }
    }
}
