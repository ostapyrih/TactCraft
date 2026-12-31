package tactcraft.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;

/** What only the pocket console with colours has, with small programs for its processor. */
class ColourTest {
    private static final int BOOT = 110;

    /** Writes a program, byte by byte. */
    private static final class Program {
        final byte[] file = new byte[0x8000];
        int at = 0x150;

        Program add(int... bytes) {
            for (int b : bytes) {
                file[at++] = (byte) b;
            }
            return this;
        }

        Program put(int address, int value) { return add(0x3E, value, 0xEA, address & 0xFF, address >> 8); }

        Program port(int port, int value) { return add(0x3E, value, 0xE0, port); }

        /** Keeps what a register or a place in memory has, for the test to look at: in FF80 and after. */
        Program keep(int address, int slot) { return add(0xFA, address & 0xFF, address >> 8, 0xE0, 0x80 + slot); }

        /** Until this line of the picture begins. */
        Program line(int number) { return add(0xF0, 0x44, 0xFE, number, 0x20, 0xFA); }

        PocketKhlop run(int frames, int kind) {
            add(0x18, 0xFE);
            file[0x101] = (byte) 0xC3;
            file[0x102] = 0x50;
            file[0x103] = 0x01;
            file[0x143] = (byte) kind;
            int sum = 0;
            for (int i = 0x134; i < 0x14D; i++) {
                sum = sum - file[i] - 1;
            }
            file[0x14D] = (byte) sum;
            PocketKhlop console = new PocketKhlop(PocketRom.of(file), 0, true);
            for (int i = 0; i < BOOT + frames; i++) {
                console.frame(0);
            }
            return console;
        }
    }

    private static int[] picture(PocketKhlop console) {
        int[] pixels = new int[PocketKhlop.WIDTH * PocketKhlop.HEIGHT];
        console.render(pixels);
        return pixels;
    }

    private static int red(int abgr) { return abgr & 0xFF; }

    private static int green(int abgr) { return abgr >> 8 & 0xFF; }

    private static int blue(int abgr) { return abgr >> 16 & 0xFF; }

    /** A palette with one plain colour for each of its four. */
    private static void palette(Program p, int port, int number, int... colours) {
        p.port(port, 0x80 | number * 8);
        for (int colour : colours) {
            p.port(port + 1, colour & 0xFF).port(port + 1, colour >> 8);
        }
    }

    @Test
    void memoryHasBanks() {
        Program p = new Program().port(0x40, 0);
        for (int bank = 1; bank < 8; bank++) {
            p.port(0x70, bank).put(0xD000, 0x10 + bank);
        }
        p.put(0xC000, 0x99).port(0x70, 3).keep(0xD000, 0).port(0x70, 0).keep(0xD000, 1).keep(0xC000, 2).keep(0xFF70, 3);
        p.port(0x4F, 1).put(0x8000, 0x55).port(0x4F, 0).put(0x8000, 0x66).port(0x4F, 1).keep(0x8000, 4).port(0x4F, 0).keep(0x8000, 5);
        PocketKhlop console = p.run(2, 0xC0);
        int[] expected = {0x13, 0x11, 0x99, 0xF9, 0x55, 0x66};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], console.look(0xFF80 + i), "slot " + i);
        }
    }

    /** Its clock runs twice as fast after that, measured in lines of the picture. */
    @Test
    void doubleSpeed() {
        Program p = new Program();
        p.line(10).port(0x04, 0).line(60).keep(0xFF04, 0);
        p.port(0x4D, 1).keep(0xFF4D, 1).add(0x10, 0).keep(0xFF4D, 2);
        p.line(10).port(0x04, 0).line(60).keep(0xFF04, 3);
        PocketKhlop console = p.run(6, 0x80);
        assertEquals(50 * 456 / 256, console.look(0xFF80), 1);
        assertEquals(0x7F, console.look(0xFF81));
        assertEquals(0xFE, console.look(0xFF82));
        assertEquals(50 * 456 / 128, console.look(0xFF83), 1);
        PocketKhlop again = PocketKhlop.load(PocketRom.of(p.file), console.save());
        assertNotNull(again);
        for (int i = 0; i < 5; i++) {
            console.frame(0);
            again.frame(0);
        }
        assertEquals(console.checksum(), again.checksum());
    }

    @Test
    void copiesIntoTheVideoMemory() {
        Program p = new Program();
        for (int i = 0; i < 64; i++) {
            p.file[0x4000 + i] = (byte) (i + 1);
        }
        // At once, with the screen off
        p.line(145).port(0x40, 0).port(0x51, 0x40).port(0x52, 0).port(0x53, 0x01).port(0x54, 0).port(0x55, 0x01).keep(0xFF55, 0);
        // Then two times 16 bytes, after two lines
        p.port(0x40, 0x91).line(20).port(0x51, 0x40).port(0x52, 0x20).port(0x53, 0x02).port(0x54, 0).port(0x55, 0x81).keep(0xFF55, 1);
        p.line(30).keep(0xFF55, 2).line(145).keep(0x8200, 3).keep(0x821F, 4);
        PocketKhlop console = p.run(6, 0xC0);
        assertEquals(1, console.look(0x8100));
        assertEquals(32, console.look(0x811F));
        assertEquals(0, console.look(0x8120));
        assertEquals(0xFF, console.look(0xFF80));
        assertEquals(1, console.look(0xFF81));
        assertEquals(0xFF, console.look(0xFF82));
        assertEquals(33, console.look(0xFF83));
        assertEquals(64, console.look(0xFF84));
    }

    @Test
    void whoStandsInFront() {
        Program p = new Program().line(145).port(0x40, 0);
        for (int i = 0; i < 16; i++) {
            p.put(0x8010 + i, 0xFF);  // tile 1 is all of colour 3
        }
        palette(p, 0x68, 0, 0x7FFF, 0, 0, 0x001F);
        palette(p, 0x68, 1, 0x7FFF, 0, 0, 0x03E0);
        palette(p, 0x6A, 0, 0, 0, 0, 0x7C00);
        palette(p, 0x6A, 1, 0, 0, 0, 0x7FFF);
        // Tiles: red, green in front of sprites, red
        p.put(0x9800, 1).put(0x9801, 1).put(0x9802, 1).port(0x4F, 1).put(0x9801, 0x81).port(0x4F, 0);
        // The first sprite is blue and lies over the second, though it is farther right; a third one hides behind the background
        int[] sprites = {16, 12, 1, 0, 16, 8, 1, 1, 16, 24, 1, 0x80, 16, 40, 1, 0x80};
        for (int i = 0; i < 160; i++) {
            p.put(0xFE00 + i, i < sprites.length ? sprites[i] : 0);
        }
        int[] pixels = picture(p.port(0x40, 0x93).run(4, 0xC0));
        assertTrue(red(pixels[2]) > 200 && green(pixels[2]) > 200, "white, the second sprite");
        assertTrue(blue(pixels[5]) > 150 && red(pixels[5]) < 90, "blue, the first one");
        assertTrue(green(pixels[10]) > 130 && blue(pixels[10]) < 90, "the green tile is in front of both");
        assertTrue(red(pixels[18]) > 150 && blue(pixels[18]) < 90, "red, the third one is behind it");
        assertTrue(blue(pixels[34]) > 150 && red(pixels[34]) < 90, "but not behind nothing");
        assertEquals(pixels[60], pixels[159]);
    }

    private static byte[] file(String game) throws IOException {
        try (InputStream in = PocketRom.class.getResourceAsStream("/tactcraft/cartridge/pocket_" + game + ".gb")) {
            return in.readAllBytes();
        }
    }

    private static long different(int[] pixels) { return java.util.Arrays.stream(pixels).distinct().count(); }

    /** Each console plays the same cartridge its own way, and both can play together. */
    @Test
    void oneCartridgeForBothConsoles() throws IOException {
        PocketRom rom = PocketRom.of(file("snake"));
        assertTrue(rom.colours() && !rom.onlyColours());
        PocketKhlop green = new PocketKhlop(rom, 1), coloured = new PocketKhlop(rom, 1, true);
        int[][] steps = {{0, 0, 130}, {8, 8, 3}, {0, 0, 3}, {16, 0, 3}, {0, 0, 30}, {0, 16, 3}, {0, 0, 100}};
        for (int[] step : steps) {
            for (int i = 0; i < step[2]; i++) {
                PocketKhlop.frame(green, step[0], coloured, step[1]);
            }
        }
        for (int i = 0x9820; i < 0x9A40; i++) {
            assertEquals(green.look(i), coloured.look(i), "the same field");
        }
        assertTrue(different(picture(green)) <= 4 && different(picture(coloured)) > 6);
        assertTrue(PocketKhlop.load(rom, coloured.save()).isColoured());
        assertFalse(PocketKhlop.load(rom, green.save()).isColoured());
    }

    /** A game without colours gets some, and a button held at the start chooses others. */
    @Test
    void oldGamesGetColours() throws IOException {
        byte[] file = file("snake");
        file[0x143] = 0;
        file[0x14D] += (byte) 0x80;
        PocketRom rom = PocketRom.of(file);
        assertFalse(rom.colours());
        int[][] pictures = new int[2][];
        for (int i = 0; i < 2; i++) {
            PocketKhlop console = new PocketKhlop(rom, 1, true);
            for (int f = 0; f < 200; f++) {
                console.frame(i == 1 && f < 60 ? PocketKhlop.LEFT : f > 130 && f < 134 ? PocketKhlop.A : 0);
            }
            pictures[i] = picture(console);
            assertEquals(4, different(pictures[i]));
        }
        assertFalse(java.util.Arrays.equals(pictures[0], pictures[1]));
    }
}
