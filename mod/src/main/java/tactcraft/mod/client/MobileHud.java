package tactcraft.mod.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.chat.Component;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.mobile.MobileItem;
import tactcraft.mod.network.MobilePayload;
import tactcraft.mod.walkie.Rechargeable;

/** Says that somebody calls, wherever the telephone is. */
final class MobileHud {
    private MobileHud() { }

    static void registerModels() {
        Registry.mobiles().forEach(item -> ItemProperties.register(item, TactCraft.id("on"),
                (stack, level, entity, seed) -> MobileItem.memory(stack).on() && Rechargeable.charge(stack) > 0 ? 1 : 0));
    }

    static void draw(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        MobilePayload state = MobilePayload.ringing();
        if (state == null || mc.options.hideGui || mc.player == null || mc.screen instanceof MobileScreen) {
            return;
        }
        String name = mc.player.getInventory().items.stream().filter(stack -> stack.getItem() instanceof MobileItem)
                .map(stack -> MobileItem.memory(stack).name(state.party())).filter(n -> !n.equals(state.party())).findFirst().orElse(state.party());
        Component text = Component.translatable("gui.tactcraft.mobile_calls", name);
        int width = mc.font.width(text), x = (graphics.guiWidth() - width) / 2, y = 24;
        graphics.fill(x - 6, y - 5, x + width + 6, y + 13, 0xC0101410);
        graphics.drawString(mc.font, text, x, y, 0xFF8CE08C, false);
    }
}
