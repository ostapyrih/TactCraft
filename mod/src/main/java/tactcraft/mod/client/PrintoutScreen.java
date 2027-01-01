package tactcraft.mod.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import tactcraft.emulator.PrintedPage;
import tactcraft.emulator.ScreenRenderer;
import tactcraft.mod.TactCraft;
import tactcraft.mod.console.Cartridges;
import tactcraft.mod.network.PrintedPicturePayload;

/** Reads printed sheets, in the letters that the computer itself shows. The wheel moves the sheet. */
final class PrintoutScreen extends Screen {
    private static final int CELL = 9, MARGIN = 36;
    private static final int WIDTH = PrintedPage.COLUMNS * CELL + 2 * MARGIN;
    private static final int HEIGHT = PrintedPage.LINES * ScreenRenderer.GLYPH_HEIGHT + 2 * 14;
    /** As the image wants them: alpha, blue, green, red. */
    private static final int PAPER = 0xFFEAF2F4, STRIPE = 0xFFDCEBD8, HOLE = 0xFF6A6E70, TEAR = 0xFFC3CCCF, INK = 0xFF4A3230;
    private static final int BUTTONS = 26;

    private final List<String> pages, pictures;
    /** What the server has sent so far, unpacked. */
    private final Map<String, byte[]> received = new HashMap<>();
    private final ResourceLocation location = TactCraft.id("printout");
    private DynamicTexture texture;
    private Button previous, next;
    private int page, left, paperWidth, paperHeight;
    private double scroll;

    PrintoutScreen(List<String> pages, List<String> pictures) {
        super(Component.translatable("item.tactcraft.printout"));
        this.pages = pages;
        this.pictures = pictures;
    }

    static void receive(PrintedPicturePayload payload) {
        if (Minecraft.getInstance().screen instanceof PrintoutScreen screen) {
            byte[] picture = Cartridges.unpack(payload.packed());
            if (picture != null && picture.length == PrintedPage.PICTURE_SIZE) {
                screen.received.put(payload.id(), picture);
                if (screen.picture() == picture) {
                    screen.redraw();
                }
            }
        }
    }

    private byte[] picture() { return page < pictures.size() ? received.get(pictures.get(page)) : null; }

    private void redraw() {
        draw(texture.getPixels(), pages.get(page), picture());
        texture.upload();
        texture.setFilter(true, false);
    }

    @Override
    protected void init() {
        paperWidth = Math.min(width - 20, 480);
        paperHeight = paperWidth * HEIGHT / WIDTH;
        left = (width - paperWidth) / 2;
        int y = height - 22;
        previous = addRenderableWidget(Button.builder(Component.literal("<"), b -> show(page - 1)).bounds(width / 2 - 90, y, 30, 18).build());
        next = addRenderableWidget(Button.builder(Component.literal(">"), b -> show(page + 1)).bounds(width / 2 + 60, y, 30, 18).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 - 50, y, 100, 18).build());
        if (texture == null) {
            texture = new DynamicTexture(WIDTH, HEIGHT, false);
            minecraft.getTextureManager().register(location, texture);
        }
        show(page);
    }

    private void show(int number) {
        page = Mth.clamp(number, 0, pages.size() - 1);
        scroll = 0;
        previous.active = page > 0;
        next.active = page < pages.size() - 1;
        redraw();
    }

    private static void draw(NativeImage image, String text, byte[] picture) {
        for (int y = 0; y < HEIGHT; y++) {
            boolean stripe = (y - 14 + 42) / 42 % 2 == 1;
            for (int x = 0; x < WIDTH; x++) {
                int side = Math.min(x, WIDTH - 1 - x), dx = side - 14, dy = y % 42 - 21;
                image.setPixelRGBA(x, y, dx * dx + dy * dy < 30 ? HOLE : side == 27 && y % 4 < 2 ? TEAR
                        : stripe && side > 27 ? STRIPE : PAPER);
            }
        }
        int printedWidth = PrintedPage.COLUMNS * CELL, printedHeight = PrintedPage.LINES * ScreenRenderer.GLYPH_HEIGHT;
        for (int y = 0; picture != null && y < printedHeight; y++) {
            int row = y * PrintedPage.HEIGHT / printedHeight * PrintedPage.WIDTH;
            for (int x = 0; x < printedWidth; x++) {
                int dot = row + x * PrintedPage.WIDTH / printedWidth, ink = picture[dot / 2] >> (dot % 2 == 0 ? 4 : 0) & PrintedPage.BLACK;
                if (ink != 0) {
                    image.setPixelRGBA(MARGIN + x, 14 + y, Stickers.ink(ink));
                }
            }
        }
        List<String> lines = text.lines().toList();
        for (int row = 0; row < Math.min(lines.size(), PrintedPage.LINES); row++) {
            String line = lines.get(row);
            for (int column = 0; column < Math.min(line.length(), PrintedPage.COLUMNS); column++) {
                glyph(image, line.charAt(column), MARGIN + column * CELL, 14 + row * ScreenRenderer.GLYPH_HEIGHT);
            }
        }
    }

    private static void glyph(NativeImage image, char c, int left, int top) {
        for (int y = 0; y < ScreenRenderer.GLYPH_HEIGHT; y++) {
            int row = ScreenRenderer.glyphRow(c, y) << 1;
            if (c >= 0xC0 && c <= 0xDF) {
                row |= row >> 1 & 1;  // line drawing joins up
            }
            for (int x = 0; x < CELL; x++) {
                if ((row & 0x100 >> x) != 0) {
                    image.setPixelRGBA(left + x, top + y, INK);
                }
            }
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        int bottom = height - BUTTONS;
        graphics.enableScissor(0, 0, width, bottom);
        graphics.blit(location, left, 6 - (int) scroll, paperWidth, paperHeight, 0, 0, WIDTH, HEIGHT, WIDTH, HEIGHT);
        graphics.disableScissor();
        graphics.drawString(font, page + 1 + " / " + pages.size(), width / 2 + 98, height - 17, 0xFFE0E0E0);
    }

    private void move(double by) { scroll = Mth.clamp(scroll + by, 0, Math.max(0, paperHeight + 12 - (height - BUTTONS))); }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        move(-24 * dy);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_PAGE_UP -> show(page - 1);
            case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_PAGE_DOWN -> show(page + 1);
            case GLFW.GLFW_KEY_UP -> move(-24);
            case GLFW.GLFW_KEY_DOWN -> move(24);
            default -> {
                return super.keyPressed(key, scan, modifiers);
            }
        }
        return true;
    }

    @Override
    public void removed() {
        Minecraft.getInstance().getTextureManager().release(location);
        texture = null;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
