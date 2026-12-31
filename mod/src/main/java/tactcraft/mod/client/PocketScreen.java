package tactcraft.mod.client;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import tactcraft.console.PocketKhlop;
import tactcraft.console.Simeiko;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.PocketPayloads;
import tactcraft.mod.network.PocketPayloads.Action;

/** The pocket console in the hands of the player. While the window is closed, the game waits. */
final class PocketScreen extends Screen {
    private static final ResourceLocation BODY = TactCraft.id("textures/gui/gui_pocket_khlop.png"), COLOUR_BODY = TactCraft.id("textures/gui/gui_pocket_khlop_color.png");
    private static final int WIDTH = 184, HEIGHT = 240, LCD_X = 12, LCD_Y = 18, GAP = 12, PANEL = 112, GREY = 0xFFA0A0A0;

    /** The buttons of the picture, to light them up. */
    private record Spot(int button, int x, int y, int width, int height) { }

    private static final Spot[] SPOTS = {new Spot(PocketKhlop.UP, 32, 184, 12, 13), new Spot(PocketKhlop.DOWN, 32, 209, 12, 13), new Spot(PocketKhlop.LEFT, 19, 197, 13, 12),
            new Spot(PocketKhlop.RIGHT, 44, 197, 13, 12), new Spot(PocketKhlop.A, 150, 187, 18, 18), new Spot(PocketKhlop.B, 126, 199, 18, 18),
            new Spot(PocketKhlop.SELECT, 70, 224, 18, 6), new Spot(PocketKhlop.START, 95, 224, 18, 6)};
    private static final Map<Integer, Integer> SAME = Map.of(Simeiko.A, PocketKhlop.A, Simeiko.B, PocketKhlop.B, Simeiko.SELECT, PocketKhlop.SELECT, Simeiko.START,
            PocketKhlop.START, Simeiko.UP, PocketKhlop.UP, Simeiko.DOWN, PocketKhlop.DOWN, Simeiko.LEFT, PocketKhlop.LEFT, Simeiko.RIGHT, PocketKhlop.RIGHT);

    private final PocketGame game;
    private final Set<Integer> held = new HashSet<>();
    private Button unplug;
    private int down, left, top;
    private float scale;

    PocketScreen(PocketGame game) {
        super(Component.translatable(game.isColoured() ? "item.tactcraft.console_handheld_color" : "item.tactcraft.console_handheld"));
        this.game = game;
    }

    @Override
    protected void init() {
        // Each dot of its screen becomes a square of whole dots of the player's
        double gui = minecraft.getWindow().getGuiScale();
        int whole = (int) Math.max(1, Math.min((height - 6) * gui / HEIGHT, (width - 2 * GAP - PANEL) * gui / WIDTH));
        scale = (float) (whole / gui);
        left = Math.round((width - WIDTH * scale - GAP - PANEL) / 2);
        top = Math.round((height - HEIGHT * scale) / 2);
        int x = side(), y = (int) (top + HEIGHT * scale) - 18;
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(x, y, PANEL, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.tactcraft.pocket_off"), b -> leave(Action.OFF)).bounds(x, y - 20, PANEL, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.tactcraft.pocket_eject"), b -> leave(Action.EJECT)).bounds(x, y - 40, PANEL, 18).build());
        unplug = addRenderableWidget(Button.builder(Component.translatable("gui.tactcraft.pocket_unplug"),
                b -> PacketDistributor.sendToServer(new PocketPayloads.Press(game.device(), Action.UNPLUG))).bounds(x, y - 60, PANEL, 18).build());
        unplug.visible = false;
        setFocused(null);
    }

    private int side() { return (int) (left + WIDTH * scale) + GAP; }

    private void leave(Action action) {
        game.end(() -> PacketDistributor.sendToServer(new PocketPayloads.Press(game.device(), action)));
        onClose();
    }

    @Override
    public void tick() {
        game.tick();
        unplug.visible = game.isLinked();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(left, top, 0);
        pose.scale(scale, scale, 1);
        graphics.blit(game.isColoured() ? COLOUR_BODY : BODY, 0, 0, 0, 0, WIDTH, HEIGHT);
        ResourceLocation picture = game.texture();
        if (picture != null) {
            graphics.blit(picture, LCD_X, LCD_Y, 0, 0, PocketKhlop.WIDTH, PocketKhlop.HEIGHT, PocketKhlop.WIDTH, PocketKhlop.HEIGHT);
        }
        if (game.isWaiting()) {
            int y = LCD_Y + PocketKhlop.HEIGHT / 2 - 12;
            graphics.fill(LCD_X, y - 6, LCD_X + PocketKhlop.WIDTH, y + 26, game.isColoured() ? 0xE0202038 : 0xE00F380F);
            for (var line : font.split(Component.translatable("gui.tactcraft.pocket_waiting"), PocketKhlop.WIDTH - 12)) {
                graphics.drawCenteredString(font, line, LCD_X + PocketKhlop.WIDTH / 2, y, game.isColoured() ? 0xFFFFFFFF : 0xFFB8D060);
                y += 10;
            }
        }
        for (Spot spot : SPOTS) {
            if ((down & spot.button) != 0) {
                graphics.fill(spot.x, spot.y, spot.x + spot.width, spot.y + spot.height, 0x50FFFFFF);
            }
        }
        pose.popPose();
        int side = side(), y = top + 2;
        for (String line : new String[] {"move", "a", "b", "start", "select"}) {
            for (var part : font.split(Component.translatable("gui.tactcraft.gamepad_" + line), PANEL)) {
                graphics.drawString(font, part, side, y, GREY);
                y += 10;
            }
            y += 3;
        }
    }

    private boolean press(int key, boolean pressed) {
        if (!ConsoleScreen.KEYS.containsKey(key)) {
            return false;
        }
        if (pressed) {
            held.add(key);
        } else {
            held.remove(key);
        }
        down = 0;
        for (int each : held) {
            down |= SAME.get(ConsoleScreen.KEYS.get(each));
        }
        game.press(down);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) { return press(key, true) || super.keyPressed(key, scan, modifiers); }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) { return press(key, false) || super.keyReleased(key, scan, modifiers); }

    @Override
    public void removed() { game.end(null); }

    @Override
    public boolean isPauseScreen() { return false; }
}
