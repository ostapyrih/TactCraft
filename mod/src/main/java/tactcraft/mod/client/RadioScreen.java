package tactcraft.mod.client;

import com.mojang.math.Axis;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.WalkieItem;
import tactcraft.mod.walkie.WalkieSettings;

/** The panel of a radio. The wheel or a click turns its knobs; the lamps are buttons. */
final class RadioScreen extends Screen {
    private static final ResourceLocation PANEL = TactCraft.id("textures/gui/gui_radio.png");
    private static final ResourceLocation KNOB = TactCraft.id("textures/gui/gui_radio_knob.png");
    private static final int WIDTH = 238, HEIGHT = 140, U = 9, V = 57, KNOB_SIZE = 44;

    private enum Knob {
        CHANNEL(199, 32), VOLUME(45, 91), SQUELCH(199, 91);

        final int x, y;

        Knob(int x, int y) {
            this.x = x;
            this.y = y;
        }
    }

    /** The lamps, from the left. */
    private enum Button {
        POWER, SHIFT, BAND;

        int x() { return 18 + 15 * ordinal(); }
    }

    private static final int BUTTON_Y = 125, BUTTON_REACH = 7;

    private final RadioControls radio;
    private int left, top;

    RadioScreen(RadioControls radio) {
        super(Component.empty());
        this.radio = radio;
    }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (!radio.exists()) {
            onClose();
        }
    }

    private void set(Band band, WalkieSettings settings) { radio.set(band, settings.within(band)); }

    private void turn(Knob knob, int steps) {
        if (!radio.exists()) {
            return;
        }
        WalkieSettings s = radio.settings();
        Band band = radio.band();
        int squelch = radio.isJammer() ? (steps > 0 ? 1 : 0) : s.squelch() + steps;
        set(band, switch (knob) {
            case CHANNEL -> new WalkieSettings(s.on(), Math.floorMod(s.channel() + steps * (hasShiftDown() ? 10 : 1), band.channels()),
                    s.volume(), s.squelch(), s.shift());
            case VOLUME -> new WalkieSettings(s.on(), s.channel(), Math.max(radio.isJammer() ? 1 : 0, s.volume() + steps), s.squelch(), s.shift());
            case SQUELCH -> new WalkieSettings(s.on(), s.channel(), s.volume(), squelch, s.shift());
        });
    }

    private boolean isUseful(Button button) {
        return switch (button) {
            case POWER -> true;
            case SHIFT -> radio.band().hasRepeaters() && !radio.isJammer();
            case BAND -> radio.canChangeBand();
        };
    }

    private void press(Button button) {
        if (!radio.exists() || !isUseful(button)) {
            return;
        }
        WalkieSettings s = radio.settings();
        Band band = radio.band();
        switch (button) {
            case POWER -> set(band, new WalkieSettings(!s.on(), s.channel(), s.volume(), s.squelch(), s.shift()));
            case SHIFT -> set(band, new WalkieSettings(s.on(), s.channel(), s.volume(), s.squelch(), !s.shift()));
            case BAND -> {
                Band next = Band.values()[(band.ordinal() + 1) % Band.values().length];
                set(next, new WalkieSettings(s.on(), WalkieSettings.usual(next).channel(), s.volume(), s.squelch(), s.shift()));
            }
        }
    }

    private Knob knobAt(double x, double y) {
        for (Knob knob : Knob.values()) {
            if (Math.hypot(x - left - knob.x, y - top - knob.y) <= KNOB_SIZE / 2.0) {
                return knob;
            }
        }
        return null;
    }

    private Button buttonAt(double x, double y) {
        for (Button button : Button.values()) {
            if (Math.abs(x - left - button.x()) <= BUTTON_REACH && Math.abs(y - top - BUTTON_Y) <= BUTTON_REACH && isUseful(button)) {
                return button;
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Knob knob = knobAt(x, y);
        if (knob != null) {
            turn(knob, button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? -1 : 1);
            return true;
        }
        if (radio.exists() && buttonAt(x, y) != null) {
            press(buttonAt(x, y));
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        Knob knob = knobAt(x, y);
        // Anywhere else the wheel tunes, because that is what one does most.
        turn(knob == null ? Knob.CHANNEL : knob, dy + dx > 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_LEFT -> turn(Knob.CHANNEL, -1);
            case GLFW.GLFW_KEY_RIGHT -> turn(Knob.CHANNEL, 1);
            case GLFW.GLFW_KEY_UP -> turn(Knob.VOLUME, 1);
            case GLFW.GLFW_KEY_DOWN -> turn(Knob.VOLUME, -1);
            default -> {
                if (minecraft.options.keyInventory.matches(key, scanCode)) {
                    onClose();
                    return true;
                }
                return super.keyPressed(key, scanCode, modifiers);
            }
        }
        return true;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.render(graphics, mouseX, mouseY, partial);
        if (!radio.exists()) {
            return;
        }
        WalkieSettings s = radio.settings();
        Band band = radio.band();
        boolean on = s.on() && radio.battery() != 0, jammer = radio.isJammer();
        graphics.blit(PANEL, left, top, U, V, WIDTH, HEIGHT, 256, 256);
        graphics.fill(left + 19, top + 18, left + 167, top + 46, 0xFF1C3020);  // the scale turns into digits
        if (on) {
            RadioPayload state = radio.state();
            graphics.drawString(font, WalkieItem.frequency(band, s), left + 25, top + 23, 0xFF9CF09C, false);
            if (!jammer) {
                WalkieHud.meter(graphics, left + 25, top + 35, state.meter());
                graphics.drawString(font, "S" + state.meter(), left + 56, top + 35, 0xFF6CB06C, false);
                graphics.drawString(font, state.talking() ? "TX" : state.open() ? "RX" : "", left + 76, top + 35,
                        state.talking() ? 0xFFFF6050 : 0xFF60FF70, false);
            }
        }
        String corner = radio.battery() < 0 ? band.name() : radio.battery() + "%";
        graphics.drawString(font, corner, left + 163 - font.width(corner), top + 35, on ? 0xFF6CB06C : 0xFF405040, false);
        knob(graphics, Knob.CHANNEL, 360F * s.channel() / Math.min(40, band.channels()),
                Component.translatable("gui.tactcraft.walkie_channel", s.channel() + 1));
        knob(graphics, Knob.VOLUME, -135 + 27F * s.volume(), jammer ? Component.translatable("gui.tactcraft.jammer_power", 2 * s.volume())
                : Component.translatable("gui.tactcraft.walkie_volume", s.volume()));
        knob(graphics, Knob.SQUELCH, jammer ? (s.squelch() > 0 ? 135 : -135) : -135 + 30F * s.squelch(),
                jammer ? Component.translatable(s.squelch() > 0 ? "gui.tactcraft.jammer_wide" : "gui.tactcraft.jammer_narrow")
                        : Component.translatable("gui.tactcraft.walkie_squelch", s.squelch()));
        for (Button button : Button.values()) {
            boolean lit = button == Button.POWER ? on : button == Button.SHIFT ? s.shift() : isUseful(button);
            if (!lit) {
                graphics.fill(left + button.x() - 5, top + BUTTON_Y - 5, left + button.x() + 5, top + BUTTON_Y + 5, 0xB0000000);
            }
        }
        Knob knob = knobAt(mouseX, mouseY);
        Button button = buttonAt(mouseX, mouseY);
        String help = button != null ? "walkie_" + button.name() : knob == null ? null
                : (jammer && knob != Knob.CHANNEL ? "jammer_" : "walkie_") + knob.name() + "_help";
        if (help != null) {
            graphics.renderTooltip(font, Component.translatable("gui.tactcraft." + help.toLowerCase(Locale.ROOT)), mouseX, mouseY);
        }
    }

    private void knob(GuiGraphics graphics, Knob knob, float degrees, Component label) {
        graphics.pose().pushPose();
        graphics.pose().translate(left + knob.x, top + knob.y, 0);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(degrees));
        graphics.blit(KNOB, -KNOB_SIZE / 2, -KNOB_SIZE / 2, 0, 0, KNOB_SIZE, KNOB_SIZE, KNOB_SIZE, KNOB_SIZE);
        graphics.pose().popPose();
        graphics.drawString(font, label, left + knob.x - font.width(label) / 2, top + knob.y + (knob == Knob.VOLUME ? -33 : 24), 0xFFC8D0C8, false);
    }
}
