package tactcraft.mod.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.TvKeyPayload;
import tactcraft.mod.tv.TvKey;
import tactcraft.mod.tv.TvRemoteItem;

/** The remote control, big enough for its keys. It stays at the side so that one sees the television. */
final class TvRemoteScreen extends Screen {
    private static final ResourceLocation PANEL = TactCraft.id("textures/gui/tv_remote.png");
    private static final int WIDTH = 78, HEIGHT = 200, KEY_WIDTH = 16, KEY_HEIGHT = 12;

    /** @param x middle of the key */
    private record Key(TvKey key, int x, int y) { }

    private static final java.util.List<Key> KEYS = new java.util.ArrayList<>();

    static {
        KEYS.add(new Key(TvKey.POWER, 59, 20));
        for (int i = 0; i < 9; i++) {
            KEYS.add(new Key(TvKey.channel(i + 1), 19 + 20 * (i % 3), 48 + 17 * (i / 3)));
        }
        KEYS.add(new Key(TvKey.INPUT, 39, 99));
        KEYS.add(new Key(TvKey.VOLUME_UP, 19, 122));
        KEYS.add(new Key(TvKey.VOLUME_DOWN, 19, 139));
        KEYS.add(new Key(TvKey.CHANNEL_UP, 59, 122));
        KEYS.add(new Key(TvKey.CHANNEL_DOWN, 59, 139));
    }

    private final boolean offHand;
    private int left, top;

    TvRemoteScreen(boolean offHand) {
        super(Component.empty());
        this.offHand = offHand;
    }

    @Override
    protected void init() {
        left = width - WIDTH - 16;
        top = (height - HEIGHT) / 2;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (!(minecraft.player.getItemInHand(offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND).getItem() instanceof TvRemoteItem)) {
            onClose();
        }
    }

    private void press(TvKey key) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.6F, 0.2F));
        PacketDistributor.sendToServer(new TvKeyPayload(offHand, key));
    }

    private Key at(double x, double y) {
        for (Key key : KEYS) {
            if (Math.abs(x - left - key.x) <= KEY_WIDTH / 2.0 && Math.abs(y - top - key.y) <= KEY_HEIGHT / 2.0) {
                return key;
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Key key = at(x, y);
        if (key != null) {
            press(key.key);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9) {
            press(TvKey.channel(key - GLFW.GLFW_KEY_0));
            return true;
        }
        if (minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    /** Without the blur of other windows, which would hide the television. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.blit(PANEL, left, top, 0, 0, WIDTH, HEIGHT);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        Key key = at(mouseX, mouseY);
        if (key != null) {
            graphics.fill(left + key.x - KEY_WIDTH / 2, top + key.y - KEY_HEIGHT / 2, left + key.x + KEY_WIDTH / 2, top + key.y + KEY_HEIGHT / 2, 0x40FFFFFF);
            graphics.renderTooltip(font, Component.translatable(key.key.label(), key.key.channel()), mouseX, mouseY);
        }
    }
}
