package tactcraft.mod.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import tactcraft.emulator.ScreenFrame;
import tactcraft.emulator.ScreenRenderer;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.ScreenPayload;
import tactcraft.mod.palmtop.PalmtopBlock;

/** Pictures of the computers nearby, by position of the case. Render thread only. */
final class RemoteScreens {
    private static final long BLINK_MILLIS = 266;
    private static final Map<BlockPos, RemoteScreen> SCREENS = new HashMap<>();
    private static int[] pixels = new int[720 * 400];
    private static final int[] GREYS = {0xFFA3B08A, 0xFF76836A, 0xFF4C584A, 0xFF1C2622};
    /** Of the mode register of a CGA: a picture without colour for a television. */
    private static final int NO_BURST = 4;
    private static int nextTexture;

    private RemoteScreens() { }

    static void receive(ScreenPayload payload) {
        if (payload.off()) {
            RemoteScreen screen = SCREENS.remove(payload.pos());
            if (screen != null) {
                screen.close();
            }
            return;
        }
        RemoteScreen screen = SCREENS.computeIfAbsent(payload.pos(), pos -> new RemoteScreen(Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getBlockState(pos).getBlock() instanceof PalmtopBlock));
        ScreenFrame frame = payload.apply(screen.frame);
        if (frame.isValid()) {
            screen.frame = frame;
        }
    }

    static void clear() {
        // Unloading a level may come from another thread; textures belong to this one.
        Minecraft.getInstance().execute(() -> {
            SCREENS.values().forEach(RemoteScreen::close);
            SCREENS.clear();
        });
    }

    /** The screen of the computer whose case is here, or null when it is off. */
    static RemoteScreen get(BlockPos pcCase) {
        return SCREENS.get(pcCase);
    }

    static final class RemoteScreen {
        /** A display of dark crystals instead of a tube. */
        private final boolean crystals;
        private ScreenFrame frame;
        private ScreenFrame drawn;
        private boolean drawnBlink;
        private DynamicTexture texture;
        private ResourceLocation location;
        /** For a television at the round socket of a CGA. */
        private DynamicTexture composite;
        private ResourceLocation compositeLocation;
        private ScreenFrame compositeDrawn;
        private boolean compositeBlink;

        private RemoteScreen(boolean crystals) { this.crystals = crystals; }

        /** Four greys: what glows on a tube is dark here. */
        private static int crystal(int argb) {
            int brightness = ((argb >> 16 & 0xFF) * 3 + (argb >> 8 & 0xFF) * 6 + (argb & 0xFF)) / 10;
            return GREYS[brightness < 30 ? 0 : brightness < 90 ? 1 : brightness < 150 ? 2 : 3];
        }

        ScreenFrame frame() { return frame; }

        /** The texture with the current picture. Redrawn only when something changed. */
        ResourceLocation texture() {
            boolean blink = Util.getMillis() / BLINK_MILLIS % 2 == 0;
            int width = frame.width();
            int height = frame.height();
            int repeat = height < 300 ? 2 : 1;  // CGA pixels are tall; doubling the lines keeps their edges sharp
            if (texture != null && (texture.getPixels().getWidth() != width
                    || texture.getPixels().getHeight() != height * repeat)) {
                close();
                texture = null;
            }
            if (texture == null) {
                drawn = null;
                texture = new DynamicTexture(width, height * repeat, false);
                location = TactCraft.id("screen/" + nextTexture++);
                Minecraft.getInstance().getTextureManager().register(location, texture);
            }
            if (drawn != frame || drawnBlink != blink) {
                if (pixels.length < width * height) {
                    pixels = new int[width * height];
                }
                ScreenRenderer.render(frame, blink, pixels);
                NativeImage image = texture.getPixels();
                for (int y = 0; y < height * repeat; y++) {
                    for (int x = 0; x < width; x++) {
                        int dot = pixels[y / repeat * width + x], argb = !crystals ? dot : crystal(frame.isGraphics() ? ~dot : dot);  // white paper stays light
                        int abgr = argb & 0xFF00FF00 | (argb & 0xFF) << 16 | argb >> 16 & 0xFF;
                        image.setPixelRGBA(x, y, abgr);
                    }
                }
                texture.upload();
                drawn = frame;
                drawnBlink = blink;
            }
            return location;
        }

        /** The picture as a television shows it. */
        ResourceLocation composite() {
            boolean blink = Util.getMillis() / BLINK_MILLIS % 2 == 0;
            int width = 640, height = 200;
            if (composite == null) {
                composite = new DynamicTexture(width, height, false);
                compositeLocation = TactCraft.id("screen/" + nextTexture++);
                Minecraft.getInstance().getTextureManager().register(compositeLocation, composite);
            }
            if (compositeDrawn != frame || compositeBlink != blink) {
                ScreenRenderer.render(frame, blink, pixels);
                NativeImage image = composite.getPixels();
                for (int y = 0; y < height; y++) {
                    Composite.line(pixels, y * width, width, (frame.mode() & NO_BURST) == 0);
                    for (int x = 0; x < width; x++) {
                        int argb = pixels[y * width + x];
                        image.setPixelRGBA(x, y, argb & 0xFF00FF00 | (argb & 0xFF) << 16 | argb >> 16 & 0xFF);
                    }
                }
                composite.upload();
                composite.setFilter(true, false);  // an upload switches it off
                compositeDrawn = frame;
                compositeBlink = blink;
            }
            return compositeLocation;
        }

        /** Blends pixels when the picture is drawn at a size that does not match them; otherwise strokes vary. */
        void smooth() {
            texture();
            texture.setFilter(true, false);
        }

        private void close() {
            if (texture != null) {
                Minecraft.getInstance().getTextureManager().release(location);
            }
            if (composite != null) {
                Minecraft.getInstance().getTextureManager().release(compositeLocation);
                composite = null;
                compositeDrawn = null;
            }
        }
    }
}
