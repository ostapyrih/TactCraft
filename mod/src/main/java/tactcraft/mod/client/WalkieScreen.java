package tactcraft.mod.client;

import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.network.TunePayload;
import tactcraft.mod.walkie.WalkieItem;
import tactcraft.mod.walkie.WalkieSettings;

/** The knobs of a walkie-talkie. The wheel or a click turns them; the lamps switch it on and off. */
final class WalkieScreen extends Screen {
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

    private final boolean offHand;
    private int left, top;

    WalkieScreen(boolean offHand) {
        super(Component.empty());
        this.offHand = offHand;
    }

    private ItemStack stack() { return minecraft.player.getItemInHand(offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND); }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (!(stack().getItem() instanceof WalkieItem)) {
            onClose();
        }
    }

    private void set(WalkieSettings settings) {
        ItemStack stack = stack();
        if (stack.getItem() instanceof WalkieItem walkie) {
            WalkieSettings possible = settings.within(walkie.band());
            stack.set(Registry.WALKIE.get(), possible);  // shown at once; the server does the same
            PacketDistributor.sendToServer(new TunePayload(offHand, possible));
        }
    }

    private void turn(Knob knob, int steps) {
        if (!(stack().getItem() instanceof WalkieItem walkie)) {
            return;
        }
        WalkieSettings s = walkie.settings(stack());
        set(switch (knob) {
            case CHANNEL -> new WalkieSettings(s.on(), Math.floorMod(s.channel() + steps * (hasShiftDown() ? 10 : 1), walkie.band().channels()),
                    s.volume(), s.squelch());
            case VOLUME -> new WalkieSettings(s.on(), s.channel(), s.volume() + steps, s.squelch());
            case SQUELCH -> new WalkieSettings(s.on(), s.channel(), s.volume(), s.squelch() + steps);
        });
    }

    private void toggle() {
        if (stack().getItem() instanceof WalkieItem walkie) {
            WalkieSettings s = walkie.settings(stack());
            set(new WalkieSettings(!s.on(), s.channel(), s.volume(), s.squelch()));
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

    private boolean isPower(double x, double y) {
        return x >= left + 10 && x < left + 58 && y >= top + 117 && y < top + 133;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Knob knob = knobAt(x, y);
        if (knob != null) {
            turn(knob, button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? -1 : 1);
            return true;
        }
        if (isPower(x, y)) {
            toggle();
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
        if (!(stack().getItem() instanceof WalkieItem walkie)) {
            return;
        }
        WalkieSettings s = walkie.settings(stack());
        boolean on = s.on() && WalkieItem.charge(stack()) > 0;
        graphics.blit(PANEL, left, top, U, V, WIDTH, HEIGHT, 256, 256);
        graphics.fill(left + 19, top + 18, left + 167, top + 46, 0xFF1C3020);  // the scale turns into digits
        if (on) {
            RadioPayload state = RadioPayload.latest(walkie.band());
            graphics.drawString(font, walkie.frequency(stack()), left + 25, top + 23, 0xFF9CF09C, false);
            WalkieHud.meter(graphics, left + 25, top + 35, state.meter());
            graphics.drawString(font, "S" + state.meter(), left + 56, top + 35, 0xFF6CB06C, false);
            graphics.drawString(font, state.open() ? "RX" : "", left + 76, top + 35, 0xFF60FF70, false);
        }
        String battery = WalkieItem.percent(stack()) + "%";
        graphics.drawString(font, battery, left + 163 - font.width(battery), top + 35, on ? 0xFF6CB06C : 0xFF405040, false);
        knob(graphics, Knob.CHANNEL, 360F * s.channel() / Math.min(40, walkie.band().channels()), "channel", String.valueOf(s.channel() + 1));
        knob(graphics, Knob.VOLUME, -135 + 27F * s.volume(), "volume", String.valueOf(s.volume()));
        knob(graphics, Knob.SQUELCH, -135 + 30F * s.squelch(), "squelch", String.valueOf(s.squelch()));
        if (!on) {
            graphics.fill(left + 13, top + 120, left + 54, top + 130, 0xB0000000);
        }
        if (isPower(mouseX, mouseY)) {
            graphics.renderTooltip(font, Component.translatable("gui.tactcraft.walkie_power"), mouseX, mouseY);
        } else if (knobAt(mouseX, mouseY) != null) {
            Knob knob = knobAt(mouseX, mouseY);
            graphics.renderTooltip(font, Component.translatable("gui.tactcraft.walkie_" + knob.name().toLowerCase(java.util.Locale.ROOT) + "_help"), mouseX, mouseY);
        }
    }

    private void knob(GuiGraphics graphics, Knob knob, float degrees, String name, String value) {
        graphics.pose().pushPose();
        graphics.pose().translate(left + knob.x, top + knob.y, 0);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(degrees));
        graphics.blit(KNOB, -KNOB_SIZE / 2, -KNOB_SIZE / 2, 0, 0, KNOB_SIZE, KNOB_SIZE, KNOB_SIZE, KNOB_SIZE);
        graphics.pose().popPose();
        Component label = Component.translatable("gui.tactcraft.walkie_" + name, value);
        graphics.drawString(font, label, left + knob.x - font.width(label) / 2, top + knob.y + (knob == Knob.VOLUME ? -33 : 24), 0xFFC8D0C8, false);
    }
}
