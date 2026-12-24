package tactcraft.mod.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import tactcraft.mod.computer.CaseHeat;
import tactcraft.mod.computer.CaseMenu;

/** The open case. Drawn without a texture until gui_pc_assembly exists. */
final class CaseScreen extends AbstractContainerScreen<CaseMenu> {
    private static final int TEXT = 0xFF404040, HOT = 0xFFB02020;

    CaseScreen(CaseMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = CaseMenu.HEIGHT;
        inventoryLabelY = 120;
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(Button.builder(Component.translatable("gui.tactcraft.power"),
                        b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, CaseMenu.POWER_BUTTON))
                .bounds(leftPos + 8, topPos + 96, 60, 18).build());
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int right = leftPos + imageWidth, bottom = topPos + imageHeight;
        g.fill(leftPos, topPos, right, bottom, 0xFF555555);
        g.fill(leftPos + 1, topPos + 1, right - 1, bottom - 1, 0xFFC6C6C6);
        g.fill(leftPos + 4, topPos + 24, leftPos + 102, topPos + 80, 0xFF3F7A4A);  // the motherboard
        g.fill(leftPos + 76, topPos + 24, leftPos + 148, topPos + 48, 0xFF3F7A4A);
        for (Slot slot : menu.slots) {
            int x = leftPos + slot.x, y = topPos + slot.y;
            g.fill(x - 1, y - 1, x + 17, y + 17, 0xFF373737);
            g.fill(x, y, x + 17, y + 17, 0xFFFFFFFF);
            g.fill(x, y, x + 16, y + 16, 0xFF8B8B8B);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        super.renderLabels(g, mouseX, mouseY);
        g.drawString(font, Component.translatable(menu.isOn() ? "gui.tactcraft.on" : "gui.tactcraft.off"), 74, 101, TEXT, false);
        Component status = Component.translatable("gui.tactcraft.status", menu.celsius(), menu.watts());
        if (menu.batteryPercent() >= 0) {
            Component battery = Component.translatable("gui.tactcraft.battery", menu.batteryPercent());
            g.drawString(font, battery, imageWidth - 8 - font.width(battery), 15, TEXT, false);
        }
        int color = menu.celsius() >= CaseHeat.UNSTABLE ? HOT : TEXT;
        g.drawString(font, status, imageWidth - 8 - font.width(status), inventoryLabelY, color, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (hoveredSlot instanceof CaseMenu.PartSlot slot && !slot.hasItem() && menu.getCarried().isEmpty()) {
            g.renderComponentTooltip(font, List.of(Component.translatable(slot.translationKey())), mouseX, mouseY);
        } else {
            renderTooltip(g, mouseX, mouseY);
        }
    }
}
