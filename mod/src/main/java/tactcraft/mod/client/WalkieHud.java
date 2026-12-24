package tactcraft.mod.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.world.item.ItemStack;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.walkie.WalkieItem;

/** Frequency, signal and battery of the walkie-talkie in hand, above the hotbar. */
final class WalkieHud {
    private static final int BARS = 9;

    private WalkieHud() { }

    static void registerModels() {
        for (var item : java.util.List.of(Registry.WALKIE_CB, Registry.WALKIE_VHF, Registry.WALKIE_UHF)) {
            ItemProperties.register(item.get(), TactCraft.id("transmitting"),
                    (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack ? 1 : 0);
        }
    }

    static void draw(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.player.isSpectator()) {
            return;
        }
        ItemStack stack = mc.player.getMainHandItem().getItem() instanceof WalkieItem ? mc.player.getMainHandItem() : mc.player.getOffhandItem();
        if (!(stack.getItem() instanceof WalkieItem walkie) || !walkie.settings(stack).on() || WalkieItem.charge(stack) <= 0) {
            return;
        }
        RadioPayload state = RadioPayload.latest(walkie.band());
        String text = walkie.frequency(stack);
        int width = mc.font.width(text) + 8 + BARS * 3 + 14;
        int x = 8, y = graphics.guiHeight() - 18;
        graphics.fill(x - 4, y - 4, x + width + 2, y + 12, 0xA0101410);
        graphics.drawString(mc.font, text, x, y, 0xFF8CE08C, false);
        meter(graphics, x + mc.font.width(text) + 8, y, state.meter());
        graphics.drawString(mc.font, state.talking() ? "TX" : state.open() ? "RX" : "", x + width - 12, y,
                state.talking() ? 0xFFFF6050 : 0xFF60FF70, false);
    }

    static void meter(GuiGraphics graphics, int x, int y, int level) {
        for (int i = 0; i < BARS; i++) {
            graphics.fill(x + i * 3, y + 7 - i * 6 / (BARS - 1), x + i * 3 + 2, y + 8, i < level ? 0xFF8CE08C : 0xFF304030);
        }
    }
}
