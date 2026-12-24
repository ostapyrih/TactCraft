package tactcraft.mod.client;

import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.network.StationPayload;
import tactcraft.mod.radio.TunableRadio;
import tactcraft.mod.walkie.WalkieItem;

/** Frequency and signal of the walkie-talkie in hand or of the base station that one looks at. */
final class WalkieHud {
    private static final int BARS = 9;

    private WalkieHud() { }

    static void registerModels() {
        for (var item : List.of(Registry.WALKIE_CB, Registry.WALKIE_VHF, Registry.WALKIE_UHF)) {
            ItemProperties.register(item.get(), TactCraft.id("transmitting"),
                    (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack ? 1 : 0);
        }
    }

    static void draw(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.player.isSpectator()) {
            return;
        }
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && mc.level.getBlockEntity(hit.getBlockPos()) instanceof TunableRadio radio && !radio.isJammer()) {
            RadioPayload state = StationPayload.latest(hit.getBlockPos());
            if (state != null) {
                show(graphics, mc, WalkieItem.frequency(radio.band(), radio.settings()), state);
            }
            return;
        }
        ItemStack stack = mc.player.getMainHandItem().getItem() instanceof WalkieItem ? mc.player.getMainHandItem() : mc.player.getOffhandItem();
        if (!(stack.getItem() instanceof WalkieItem walkie) || !walkie.settings(stack).on() || WalkieItem.charge(stack) <= 0) {
            return;
        }
        show(graphics, mc, walkie.frequency(stack), RadioPayload.latest(walkie.band()));
    }

    private static void show(GuiGraphics graphics, Minecraft mc, String text, RadioPayload state) {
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
