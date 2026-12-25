package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Every mode of the EGA and VGA, set and drawn through the BIOS. */
class VgaTest {
    private static final int[] MODES = {0, 1, 2, 3, 7, 4, 5, 6, 0x0D, 0x0E, 0x0F, 0x10, 0x11, 0x12, 0x13};

    static Machine.Config config(VideoCard card) {
        return new Machine.Config(Processor.I80386, Machine.SPEED_386, 1024, card, List.of(FloppyType.F360K), List.of(),
                List.of(), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15));
    }

    private static Console boot(VideoCard card) throws IOException {
        byte[] disk = new byte[360 * 1024];
        try (InputStream in = VgaTest.class.getResourceAsStream("/video.bin")) {
            System.arraycopy(in.readAllBytes(), 0, disk, 0, 512);
        }
        Console c = new Console(new Machine(config(card)));
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), disk, true));
        return c;
    }

    static int[] shot(ScreenFrame frame, String name) throws IOException {
        assertTrue(frame.isValid(), name);
        int width = frame.width(), height = frame.height();
        int[] pixels = new int[width * height];
        ScreenRenderer.render(frame, true, pixels);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);
        Path folder = Files.createDirectories(Path.of("build/screens"));
        ImageIO.write(image, "png", folder.resolve(name + ".png").toFile());
        return pixels;
    }

    @ParameterizedTest
    @EnumSource(value = VideoCard.class, names = {"EGA", "VGA"})
    void everyModeShowsColoursTextAndPixels(VideoCard card) throws Exception {
        Console c = boot(card);
        c.await("Mode 00", 20);
        String[] sizes = card == VideoCard.VGA
                ? new String[] {"360x400", "360x400", "720x400", "720x400", "720x400", "320x200", "320x200", "640x200",
                        "320x200", "640x200", "640x350", "640x350", "640x480", "640x480", "320x200"}
                : new String[] {"320x350", "320x350", "640x350", "640x350", null, "320x200", "320x200", "640x200",
                        "320x200", "640x200", "640x350", "640x350", null, null, null};
        for (int i = 0; i < MODES.length; i++) {
            c.run(20);
            ScreenFrame frame = c.machine.frame();
            if (sizes[i] != null) {
                String name = card + "_" + Integer.toHexString(MODES[i]);
                int[] pixels = shot(frame, name);
                assertEquals(sizes[i], frame.width() + "x" + frame.height(), name);
                long colours = java.util.Arrays.stream(pixels).distinct().count();
                int expected = switch (MODES[i]) { case 4, 5 -> 4; case 6 -> 2; case 7 -> 4; case 0x0F -> 3; case 0x11 -> 2; default -> 16; };
                assertEquals(expected, colours, name);
            }
            c.press(0x1C);
        }
        c.run(40);
        shot(c.machine.frame(), card + "_small");
        assertEquals(card == VideoCard.VGA ? 50 : 43, c.machine.frame().rows());
        assertTrue(c.screen().contains("02 line\n01 line\n" + (card == VideoCard.VGA ? "1A08" : "00")), c.screen());
        assertTrue(c.screen().contains("03"), c.screen());

        ByteArrayOutputStream state = new ByteArrayOutputStream();
        c.machine.save(new DataOutputStream(state));
        Machine copy = new Machine(config(card));
        copy.load(new DataInputStream(new ByteArrayInputStream(state.toByteArray())));
        assertTrue(copy.frame().sameAs(c.machine.frame()));
    }

    /** Programs for a CGA write to its memory themselves and must see the same picture. */
    @ParameterizedTest
    @EnumSource(value = VideoCard.class, names = {"EGA", "VGA"})
    void oldGraphicsLookTheSame(VideoCard card) throws Exception {
        Console old = boot(VideoCard.CGA), c = boot(card);
        old.await("Mode 00", 20);
        c.await("Mode 00", 20);
        for (int mode : MODES) {
            old.run(20);
            c.run(20);
            if (mode == 4 || mode == 6) {
                ScreenFrame before = old.machine.frame(), now = c.machine.frame();
                int[] expected = shot(before, "CGA_" + mode), pixels = shot(now, card + "_" + mode);
                for (int y = 0; y < 200; y++) {
                    for (int x = 0; x < 640; x++) {
                        assertEquals(expected[y * 640 + x], pixels[y * now.width() + x * now.width() / 640], x + "," + y);
                    }
                }
            }
            old.press(0x1C);
            c.press(0x1C);
        }
    }

    /** The planes work like the real ones: latches, masks, functions and both ways to read. */
    @Test
    void writeModes() {
        VgaAdapter a = new VgaAdapter(true);
        a.write(0x3C2, 0x63);
        index(a, 0x3C4, 4, 6);
        index(a, 0x3C4, 2, 15);
        index(a, 0x3CE, 6, 5);
        index(a, 0x3CE, 8, 0xFF);
        index(a, 0x3CE, 5, 2);
        a.poke(0xA0000, 5);
        assertArrayEquals(new int[] {0xFF, 0, 0xFF, 0}, planes(a, 0));
        a.peek(0xA0000);
        index(a, 0x3CE, 5, 1);
        a.poke(0xA0001, 0);
        assertArrayEquals(new int[] {0xFF, 0, 0xFF, 0}, planes(a, 1));
        index(a, 0x3CE, 5, 0);
        index(a, 0x3CE, 8, 0x0F);
        index(a, 0x3CE, 3, 0x18);
        a.peek(0xA0000);
        a.poke(0xA0000, 0xFF);
        assertArrayEquals(new int[] {0xF0, 0x0F, 0xF0, 0x0F}, planes(a, 0));
        index(a, 0x3CE, 2, 5);
        index(a, 0x3CE, 7, 15);
        index(a, 0x3CE, 5, 8);
        assertEquals(0xF0, a.peek(0xA0000));
        index(a, 0x3CE, 5, 3);
        index(a, 0x3CE, 3, 0);
        index(a, 0x3CE, 0, 8);
        index(a, 0x3CE, 8, 0xFF);
        a.peek(0xA0002);
        a.poke(0xA0002, 0x81);
        assertArrayEquals(new int[] {0, 0, 0, 0x81}, planes(a, 2));
    }

    private static int[] planes(VgaAdapter a, int address) {
        int[] result = new int[4];
        a.write(0x3CE, 5);
        int mode = a.read(0x3CF, 0);
        a.write(0x3CF, 0);
        for (int i = 0; i < 4; i++) {
            index(a, 0x3CE, 4, i);
            result[i] = a.peek(0xA0000 + address);
        }
        index(a, 0x3CE, 5, mode);
        return result;
    }

    private static void index(VgaAdapter a, int port, int register, int value) {
        a.write(port, register);
        a.write(port + 1, value);
    }

    @Test
    void framesFromTheNetworkAreChecked() {
        assertFalse(new ScreenFrame(VideoCard.VGA, 2, 4, 641, -1, new byte[1000]).isValid());
        assertFalse(new ScreenFrame(VideoCard.VGA, 0, 16, 80, -1, new byte[49]).isValid());
    }
}
