package tactcraft.mod.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.SpectrumPayload;

/** Pictures of the spectrum analysers nearby: the levels now, and below them how they were, newest first. Render thread only. */
final class Spectra {
    static final int WIDTH = 160, HEIGHT = 108;
    /** Height of the part that shows the levels now. */
    static final int TRACE = 44;
    private static final int LOWEST = -140, HIGHEST = -30;
    private static final int GRID = 0xFF203828, BACK = 0xFF08120C, LIGHT = 0xFF70F090, FILL = 0xFF1C5030;
    private static final int[] COLORS = {0x04060C, 0x102060, 0x1070A0, 0x20B060, 0xE0D030, 0xF05020, 0xFFFFFF};
    /** An analyser that has sent nothing for so long is dark. */
    private static final long SILENCE_MILLIS = 1500;

    private static final Map<BlockPos, Picture> PICTURES = new HashMap<>();
    private static int nextTexture;

    private Spectra() { }

    static void receive(SpectrumPayload payload) { PICTURES.computeIfAbsent(payload.pos(), pos -> new Picture()).add(payload); }

    /** Null when the analyser is dark. */
    static Picture get(BlockPos pos) {
        Picture picture = PICTURES.get(pos);
        if (picture != null && Util.getMillis() - picture.time > SILENCE_MILLIS) {
            PICTURES.remove(pos).texture.close();
            return null;
        }
        return picture;
    }

    static void clear() {
        Minecraft.getInstance().execute(() -> {
            PICTURES.values().forEach(picture -> picture.texture.close());
            PICTURES.clear();
        });
    }

    static final class Picture {
        private final DynamicTexture texture = new DynamicTexture(WIDTH, HEIGHT, true);
        private final ResourceLocation location = TactCraft.id("spectrum/" + nextTexture++);
        private SpectrumPayload line;
        private long time;

        private Picture() { Minecraft.getInstance().getTextureManager().register(location, texture); }

        ResourceLocation texture() { return location; }

        SpectrumPayload line() { return line; }

        private void add(SpectrumPayload next) {
            NativeImage image = texture.getPixels();
            for (int y = HEIGHT - 1; y > TRACE; y--) {
                for (int x = 0; x < WIDTH; x++) {
                    image.setPixelRGBA(x, y, image.getPixelRGBA(x, y - 1));
                }
            }
            int before = -1;
            for (int x = 0; x < WIDTH; x++) {
                double level = Math.clamp((next.dbm(x) - LOWEST) / (double) (HIGHEST - LOWEST), 0, 1);
                int top = (int) Math.round((TRACE - 1) * (1 - level)), from = before < 0 ? top : Math.min(before, top), to = before < 0 ? top : Math.max(before, top);
                for (int y = 0; y < TRACE; y++) {
                    boolean grid = x % (WIDTH / 10) == 0 || y % (TRACE / 4) == 0;
                    image.setPixelRGBA(x, y, swapped(y >= from && y <= to ? LIGHT : y > top ? FILL : grid ? GRID : BACK));
                }
                before = top;
                image.setPixelRGBA(x, TRACE, swapped(color(level)));
            }
            texture.upload();
            line = next;
            time = Util.getMillis();
        }

        private static int color(double level) {
            double place = level * (COLORS.length - 1);
            int i = Math.min(COLORS.length - 2, (int) place), result = 0xFF;
            for (int shift = 16; shift >= 0; shift -= 8) {
                int a = COLORS[i] >> shift & 0xFF, b = COLORS[i + 1] >> shift & 0xFF;
                result = result << 8 | (int) Math.round(a + (b - a) * (place - i));
            }
            return result;
        }

        /** Images keep blue where colours have red. */
        private static int swapped(int argb) { return argb & 0xFF00FF00 | argb >> 16 & 0xFF | (argb & 0xFF) << 16; }
    }
}
