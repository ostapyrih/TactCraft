package tactcraft.mod.client;

import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import tactcraft.mod.network.ScanPayload;
import tactcraft.mod.network.SpectrumPayload;
import tactcraft.mod.radio.AnalyzerBlockEntity;

/** The screen of a spectrum analyser with a marker at the mouse. */
final class AnalyzerScreen extends Screen {
    private static final double[] SPANS = {0.1, 0.2, 0.5, 1, 2, 5, 10, 20, 50, 100, 200};
    private static final int FRAME = 6, LINE = 11;
    /** The hand may shake so much during a click, in pixels. */
    private static final int SHAKE = 3;

    private enum Range {
        CB(27.2, 0.5), VHF(145, 2), UHF(435, 10), M900(915, 50);

        final double middle, span;

        Range(double middle, double span) {
            this.middle = middle;
            this.span = span;
        }
    }

    private final BlockPos pos;
    /** What was asked for last; NaN until the first line shows how it is set. */
    private double middle = Double.NaN, span;
    private int left, top, wide, high;
    /** A button of the mouse went down here. The click that opens this screen comes up in it, too, and is not for it. */
    private boolean pressed;
    private double dragged;
    private EditBox field;
    /** What the field shows while nobody types. */
    private double shown;

    AnalyzerScreen(BlockPos pos) {
        super(Component.empty());
        this.pos = pos;
    }

    @Override
    protected void init() {
        double scale = Math.min(2, Math.min((width - 40.0) / Spectra.WIDTH, (height - 90.0) / Spectra.HEIGHT));
        wide = (int) (Spectra.WIDTH * scale);
        high = (int) (Spectra.HEIGHT * scale);
        left = (width - wide) / 2;
        top = (height - high - 44) / 2;
        int each = wide / Range.values().length;
        for (Range range : Range.values()) {
            String name = range == Range.M900 ? "900 MHz" : range.name();
            addRenderableWidget(Button.builder(Component.literal(name), button -> tune(range.middle, range.span))
                    .bounds(left + each * range.ordinal(), top + high + FRAME + LINE + 3, each - 2, 16).build());
        }
        int row = top + high + FRAME + LINE + 22;
        field = addRenderableWidget(new EditBox(font, left + 1, row + 1, 2 * each - 4, 14, field, Component.translatable("gui.tactcraft.analyzer_frequency")));
        field.setMaxLength(9);
        field.setHint(Component.translatable("gui.tactcraft.analyzer_frequency").withStyle(ChatFormatting.DARK_GRAY));
        field.setFilter(text -> text.matches("[0-9]*[.,]?[0-9]*"));
        addRenderableWidget(Button.builder(Component.translatable("gui.tactcraft.analyzer_listen"), button -> listenToTyped()).bounds(left + 2 * each, row, each - 2, 16).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.tactcraft.analyzer_silence"), button -> listen(0)).bounds(left + 3 * each, row, each - 2, 16).build());
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (!(minecraft.level.getBlockEntity(pos) instanceof AnalyzerBlockEntity) || !minecraft.player.canInteractWithBlock(pos, 1)) {
            onClose();
        }
    }

    private void tune(double newMiddle, double newSpan) {
        span = Math.clamp(newSpan, AnalyzerBlockEntity.MIN_SPAN, AnalyzerBlockEntity.MAX_SPAN);
        middle = Math.clamp(newMiddle, AnalyzerBlockEntity.MIN_MHZ + span / 2, AnalyzerBlockEntity.MAX_MHZ - span / 2);
        PacketDistributor.sendToServer(new ScanPayload(pos, middle, span, Double.NaN));
    }

    /** @param mhz 0 for silence */
    private void listen(double mhz) {
        setFocused(null);
        PacketDistributor.sendToServer(new ScanPayload(pos, middle, span, mhz));
    }

    private void listenToTyped() {
        double mhz;
        try {
            mhz = Double.parseDouble(field.getValue().replace(',', '.'));
        } catch (NumberFormatException e) {
            mhz = 0;
        }
        if (Double.isNaN(middle) || mhz != 0 && !(mhz >= AnalyzerBlockEntity.MIN_MHZ && mhz <= AnalyzerBlockEntity.MAX_MHZ)) {
            return;
        }
        if (mhz != 0 && Math.abs(mhz - middle) > span / 2) {
            tune(mhz, span);
        }
        listen(mhz);
    }

    private boolean isInside(double x, double y) { return x >= left && x < left + wide && y >= top && y < top + high; }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (Double.isNaN(middle)) {
            return true;
        }
        int nearest = 0;
        for (int i = 1; i < SPANS.length; i++) {
            nearest = Math.abs(Math.log(SPANS[i] / span)) < Math.abs(Math.log(SPANS[nearest] / span)) ? i : nearest;
        }
        double next = SPANS[Math.clamp(nearest + (dy > 0 ? -1 : 1), 0, SPANS.length - 1)];
        double place = isInside(x, y) ? (x - left) / wide - 0.5 : 0;  // what is under the mouse stays there
        tune(middle + place * (span - next), next);
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!pressed) {
            return super.mouseDragged(x, y, button, dx, dy);
        }
        dragged += Math.abs(dx);
        if (dragged >= SHAKE) {
            tune(middle - dx / wide * span, span);
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        dragged = 0;
        pressed = isInside(x, y) && !Double.isNaN(middle);
        if (pressed) {
            setFocused(null);
        }
        return pressed || super.mouseClicked(x, y, button);
    }

    /** A click without a drag plays exactly what is there, and once more stops it. The right button finds the signal nearby. */
    @Override
    public boolean mouseReleased(double x, double y, int button) {
        boolean click = pressed && dragged < SHAKE && isInside(x, y);
        pressed = false;
        Spectra.Picture picture = Spectra.get(pos);
        if (click && picture != null) {
            double mhz = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? picture.line().signalNear(place(x)) : picture.line().at(place(x));
            listen(Math.abs(mhz - picture.line().listening()) < 1e-6 ? 0 : mhz);
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    /** From 0 to 1 across the screen, at the middle of the pixel under the mouse. */
    private double place(double x) { return Math.clamp((Math.floor(x) + 0.5 - left) / wide, 0, 1); }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (field.isFocused() && key != GLFW.GLFW_KEY_ESCAPE) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                listenToTyped();
            } else {
                super.keyPressed(key, scanCode, modifiers);
            }
            return true;
        }
        Spectra.Picture picture = Spectra.get(pos);
        if ((key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) && picture != null && picture.line().listening() != 0) {
            double now = picture.line().listening(), raster = SpectrumPayload.raster(now);
            listen(Math.clamp(now + (key == GLFW.GLFW_KEY_UP ? raster : -raster), AnalyzerBlockEntity.MIN_MHZ, AnalyzerBlockEntity.MAX_MHZ));
            return true;
        }
        if ((key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) && !Double.isNaN(middle)) {
            tune(middle + (key == GLFW.GLFW_KEY_LEFT ? -span : span) / 10, span);
            return true;
        }
        if (minecraft.options.keyInventory.matches(key, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private static String mhz(double value) { return String.format(Locale.ROOT, "%.3f", value); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.render(graphics, mouseX, mouseY, partial);
        graphics.fill(left - FRAME, top - FRAME - LINE, left + wide + FRAME, top + high + FRAME + LINE, 0xFF2C3034);
        graphics.fill(left - 1, top - 1, left + wide + 1, top + high + 1, 0xFF08120C);
        Spectra.Picture picture = Spectra.get(pos);
        if (picture == null) {
            graphics.drawCenteredString(font, Component.translatable("gui.tactcraft.analyzer_dark"), width / 2, top + high / 2, 0xFF708070);
            return;
        }
        SpectrumPayload line = picture.line();
        if (Double.isNaN(middle)) {
            middle = (line.from() + line.to()) / 2;
            span = line.to() - line.from();
        }
        if (!field.isFocused() && shown != line.listening()) {
            shown = line.listening();
            field.setValue(shown == 0 ? "" : String.format(Locale.ROOT, "%.4f", shown));
        }
        graphics.blit(picture.texture(), left, top, wide, high, 0, 0, Spectra.WIDTH, Spectra.HEIGHT, Spectra.WIDTH, Spectra.HEIGHT);
        int below = top + high + 4;
        String center = mhz((line.from() + line.to()) / 2) + " MHz", end = mhz(line.to());
        graphics.drawString(font, mhz(line.from()), left, below, 0xFFA0B0A0, false);
        graphics.drawCenteredString(font, center, width / 2, below, 0xFFE0F0E0);
        graphics.drawString(font, end, left + wide - font.width(end), below, 0xFFA0B0A0, false);
        int above = top - FRAME - LINE + 5;
        double heard = (line.listening() - line.from()) / (line.to() - line.from());
        if (line.listening() != 0) {
            String text = "\u266A " + String.format(Locale.ROOT, "%.4f", line.listening());
            graphics.drawString(font, text, left + wide - font.width(text), above, 0xFF60FF90, false);
            if (heard > 0 && heard < 1) {
                graphics.vLine(left + (int) (heard * wide), top - 1, top + high, 0xC060FF90);
            }
        }
        if (isInside(mouseX, mouseY)) {
            int step = Math.clamp((mouseX - left) * Spectra.WIDTH / wide, 0, Spectra.WIDTH - 1);
            graphics.vLine(mouseX, top - 1, top + high, 0x80FFFFFF);
            graphics.drawString(font, String.format(Locale.ROOT, "%.4f", line.at(place(mouseX))) + " MHz   " + line.dbm(step) + " dBm", left, above, 0xFFFFE080, false);
        } else {
            graphics.drawString(font, Component.translatable("gui.tactcraft.analyzer_help"), left, above, 0xFF809080, false);
        }
    }
}
