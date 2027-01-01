package tactcraft.mod.client;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import tactcraft.console.Simeiko;
import tactcraft.mod.ClientConfig;
import tactcraft.mod.console.ConsoleBlockEntity;
import tactcraft.mod.network.ConsolePayloads;

/** With a gamepad in the hands: the picture of the console fills the window. */
final class ConsoleScreen extends Screen {
    private static final int FRAME = 0xFF2C2C30, FRAME_DARK = 0xFF141416, GLASS = 0xFF08080A, GREY = 0xFFA0A0A0;
    private static final int BORDER = 5, MARGIN = BORDER + 3, GAP = 12, PANEL = 92;
    static final Map<Integer, Integer> KEYS = Map.ofEntries(
            Map.entry(GLFW.GLFW_KEY_UP, Simeiko.UP), Map.entry(GLFW.GLFW_KEY_W, Simeiko.UP),
            Map.entry(GLFW.GLFW_KEY_DOWN, Simeiko.DOWN), Map.entry(GLFW.GLFW_KEY_S, Simeiko.DOWN),
            Map.entry(GLFW.GLFW_KEY_LEFT, Simeiko.LEFT), Map.entry(GLFW.GLFW_KEY_A, Simeiko.LEFT),
            Map.entry(GLFW.GLFW_KEY_RIGHT, Simeiko.RIGHT), Map.entry(GLFW.GLFW_KEY_D, Simeiko.RIGHT),
            Map.entry(GLFW.GLFW_KEY_X, Simeiko.A), Map.entry(GLFW.GLFW_KEY_K, Simeiko.A), Map.entry(GLFW.GLFW_KEY_SPACE, Simeiko.A),
            Map.entry(GLFW.GLFW_KEY_Z, Simeiko.B), Map.entry(GLFW.GLFW_KEY_J, Simeiko.B),
            Map.entry(GLFW.GLFW_KEY_ENTER, Simeiko.START), Map.entry(GLFW.GLFW_KEY_KP_ENTER, Simeiko.START),
            Map.entry(GLFW.GLFW_KEY_BACKSPACE, Simeiko.SELECT), Map.entry(GLFW.GLFW_KEY_RIGHT_SHIFT, Simeiko.SELECT));

    private final BlockPos pos;
    private final int gamepad;
    private final Set<Integer> held = new HashSet<>();
    private int sent, left, top, pictureWidth, pictureHeight;

    ConsoleScreen(BlockPos pos, int gamepad) {
        super(Component.translatable("block.tactcraft.console_8bit"));
        this.pos = pos;
        this.gamepad = gamepad;
    }

    @Override
    protected void init() {
        pictureHeight = Math.min(height - 2 * MARGIN, (width - 2 * MARGIN - GAP - PANEL) * 3 / 4);
        pictureWidth = pictureHeight * 4 / 3;
        left = (width - pictureWidth - GAP - PANEL) / 2;
        top = (height - pictureHeight) / 2;
        addRenderableWidget(Button.builder(crt(), b -> {
            ClientConfig.CRT.set(!ClientConfig.CRT.get());
            ClientConfig.CRT.save();
            b.setMessage(crt());
            setFocused(null);  // Space and Enter are for the game
        }).bounds(left + pictureWidth + GAP, top + pictureHeight - 39, PANEL, 18).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(left + pictureWidth + GAP, top + pictureHeight - 18, PANEL, 18).build());
    }

    private static Component crt() { return CommonComponents.optionStatus(Component.translatable("gui.tactcraft.crt"), ClientConfig.CRT.get()); }

    private ConsoleBlockEntity console() { return minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof ConsoleBlockEntity console ? console : null; }

    @Override
    public void tick() {
        if (console() == null || minecraft.player == null || !console().isPlugged(gamepad)
                || console().hand(gamepad) != null && !console().hand(gamepad).equals(minecraft.player.getUUID())) {
            onClose();
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        int right = left + pictureWidth, bottom = top + pictureHeight;
        graphics.fill(left - BORDER, top - BORDER, right + BORDER, bottom + BORDER, FRAME_DARK);
        graphics.fill(left - BORDER + 1, top - BORDER + 1, right + BORDER - 1, bottom + BORDER - 1, FRAME);
        graphics.fill(left, top, right, bottom, GLASS);
        Component problem = console() == null ? null : console().problem();
        ResourceLocation picture = problem == null ? ConsoleGames.picture(pos) : null;
        if (picture != null) {
            Crt.draw(graphics, picture, left, top, pictureWidth, pictureHeight, ConsoleGames.WIDTH, ConsoleGames.HEIGHT, ClientConfig.CRT.get());
        } else if (problem != null) {
            int y = top + pictureHeight / 2 - 8;
            for (var line : font.split(problem, pictureWidth - 16)) {
                graphics.drawCenteredString(font, line, left + pictureWidth / 2, y, 0xFFE0E0E0);
                y += 10;
            }
        }
        int side = right + GAP, y = top + 1;
        graphics.drawString(font, Component.translatable("gui.tactcraft.gamepad", gamepad + 1), side, y, 0xFFE0E0E0);
        y += 16;
        for (String line : new String[] {"move", "a", "b", "start", "select"}) {
            for (var part : font.split(Component.translatable("gui.tactcraft.gamepad_" + line), PANEL)) {
                graphics.drawString(font, part, side, y, GREY);
                y += 10;
            }
            y += 3;
        }
    }

    private void press(int key, boolean down) {
        if (down) {
            held.add(key);
        } else {
            held.remove(key);
        }
        int buttons = 0;
        for (int each : held) {
            buttons |= KEYS.get(each);
        }
        // A real gamepad cannot be pressed on both sides at once, and games rely on it
        for (int pair : new int[] {Simeiko.LEFT | Simeiko.RIGHT, Simeiko.UP | Simeiko.DOWN}) {
            if ((buttons & pair) == pair) {
                buttons &= ~pair;
            }
        }
        if (buttons != sent) {
            sent = buttons;
            PacketDistributor.sendToServer(new ConsolePayloads.Buttons(pos, (byte) buttons, true));
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (KEYS.containsKey(key)) {
            press(key, true);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (KEYS.containsKey(key)) {
            press(key, false);
            return true;
        }
        return super.keyReleased(key, scan, modifiers);
    }

    @Override
    public void removed() {
        if (Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new ConsolePayloads.Buttons(pos, (byte) 0, false));
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
