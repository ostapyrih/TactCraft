package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class TerminalTest {
    private final Terminal terminal = new Terminal();

    private void receive(String text) { terminal.receive(text.getBytes(StandardCharsets.ISO_8859_1)); }

    private String line(int row) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < 80; i++) {
            line.append((char) (terminal.frame().data()[(row * 80 + i) * 2] & 0xFF));
        }
        return line.toString().stripTrailing();
    }

    private int attribute(int row, int column) { return terminal.frame().data()[(row * 80 + column) * 2 + 1]; }

    @Test
    void obeysAnsi() {
        receive("junk\033[2J\033[HOne\r\nTwo\b\b\033[1mWO\033[0m\033[5;10Hhere\033[1;31;7mred\033[m\033[2;2H\033[K");
        assertEquals("One", line(0));
        assertEquals("T", line(1));
        assertEquals("         herered", line(4));
        assertEquals(0x78, attribute(4, 14));
        assertEquals(7, attribute(4, 9));
        assertEquals(81, terminal.frame().cursor());
        assertTrue(terminal.frame().isValid());
        assertSame(terminal.frame(), terminal.frame());
        receive("\r\n".repeat(30) + "\007");
        assertEquals("", line(0));
        assertTrue(terminal.takeBell() && !terminal.takeBell());
        Terminal copy = new Terminal();
        receive("kept");
        copy.load(terminal.save());
        assertTrue(copy.frame().sameAs(terminal.frame()));
    }

    @Test
    void sendsKeys() {
        assertArrayEquals(new byte[] {'a'}, terminal.key(0x1E));
        assertEquals(0, terminal.key(0x9E).length);
        terminal.key(0x2A);
        assertArrayEquals(new byte[] {'A'}, terminal.key(0x1E));
        terminal.key(0xAA);
        terminal.key(0x1D);
        assertArrayEquals(new byte[] {3}, terminal.key(0x2E));
        terminal.key(0x9D);
        assertArrayEquals(new byte[] {'\r'}, terminal.key(0x1C));
        assertArrayEquals("\033[A".getBytes(), terminal.key(0x48));
        assertArrayEquals("\033[21~".getBytes(), terminal.key(0x44));
        for (int i = 0; i < 256; i++) {
            terminal.key(i);
        }
    }
}
