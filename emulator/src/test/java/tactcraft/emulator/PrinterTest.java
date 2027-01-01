package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import tactcraft.emulator.PrintedPage.Action;

class PrinterTest {
    private static Action send(PrintedPage page, String text) {
        Action last = Action.NOTHING;
        for (char c : text.toCharArray()) {
            last = page.accept(c);
        }
        return last;
    }

    @Test
    void printsLines() {
        PrintedPage page = new PrintedPage();
        assertFalse(page.isUsed());
        assertEquals(Action.FEED, send(page, "Hello\r\n"));
        send(page, "\tworld\bD_\b_");
        assertEquals("Hello\n        worlD_", page.finish());
        assertFalse(page.isUsed());
    }

    @Test
    void longLinesGoOn() {
        PrintedPage page = new PrintedPage();
        send(page, "x".repeat(85) + "\r\nend");
        assertEquals("x".repeat(80) + "\nxxxxx\nend", page.finish());
    }

    @Test
    void aSheetHas66Lines() {
        PrintedPage page = new PrintedPage();
        assertEquals(Action.FEED, send(page, "a\r\n".repeat(65)));
        assertEquals(Action.PAGE, send(page, "b\r\n"));
        assertEquals(66, page.finish().lines().count());
        assertEquals(Action.PAGE, send(page, "c\f"));
        assertEquals("c", page.finish());
    }

    @Test
    void commandsLeaveNoTrace() {
        PrintedPage page = new PrintedPage();
        send(page, "\u001B@\u001BE\u001B-\u0001a\u001BC\u0000\u000Bb\u001BD\u0008\u0010\u0000c\u001BK\u0003\u0000XYZd\u001B*\u0001\u0002\u0000XYe\u000Ff");
        assertEquals("abcdef", page.finish());
    }

    @Test
    void remembersAHalfPrintedSheet() {
        PrintedPage page = new PrintedPage(), other = new PrintedPage();
        send(page, "one\r\ntw");
        other.load(page.save(), 81 + 2);  // as older versions kept it
        send(other, "o");
        assertEquals("one\ntwo", other.finish());
        other.load(page.save(), page.picture(), page.state());
        send(other, "o");
        assertEquals("one\ntwo", other.finish());
        other.load("", -1);
        assertFalse(other.isUsed());
    }

    /** The ink of a dot. */
    private static int dot(byte[] picture, int x, int y) {
        return picture[(y * PrintedPage.WIDTH + x) / 2] >> (x % 2 == 0 ? 4 : 0) & 7;
    }

    @Test
    void printsPicturesInColour() {
        PrintedPage page = new PrintedPage();
        String yellow = "\u001BA\u0008\u001Br\u0004\u001B*\u0005\u0003\u0000\u0080\u0001\u00FF\r";
        send(page, yellow);
        assertEquals(7, dot(page.picture(), 0, 0), "a black ribbon knows no colours");
        page.finish();
        page.setColourRibbon(true);
        send(page, yellow + "\u001Br\u0002\u001B*\u0005\u0001\u0000\u00C0\r\n\u001BK\u0005\u0000\u0000\u0000\u0000\u0000");
        PrintedPage other = new PrintedPage();  // the world stops in the middle of a line
        other.setColourRibbon(true);
        other.load(page.save(), page.picture(), page.state());
        assertEquals(Action.DOTS, other.accept(0x80));
        byte[] picture = other.picture();
        assertEquals(6, dot(picture, 0, 0), "yellow and blue are green");
        assertEquals(2, dot(picture, 0, 1));
        assertEquals(4, dot(picture, 1, 7));
        assertEquals(0, dot(picture, 1, 0));
        assertEquals(4, dot(picture, 2, 3));
        assertEquals(2, dot(picture, 4, 8), "60 dots in an inch, eight lines lower");
        send(other, "\u001B@\r\ntext");
        assertEquals("\ntext", other.finish());
        assertEquals(0, other.picture().length);
    }

    @Test
    void printsLabels() {
        PrintedPage page = new PrintedPage();
        page.setLabel(true);
        page.setColourRibbon(true);
        assertEquals(Action.PAGE, send(page, "\u001BA\u0008\u001Br\u0001\u001B*\u0005\u0020\u0000" + "\u0080".repeat(32) + "\r\n\n\n\n\u001B2 Snake\f"));
        assertEquals(1, page.label()[31]);
        assertEquals(0, page.label()[32]);
        assertEquals("Snake", page.finish().strip());
        assertEquals(Action.PAGE, send(page, "1\n2\n3\n4\n"));
    }

    private static void strobe(PrinterLink link, int c) {
        link.write(c, ParallelDevice.STROBE, 0);
        link.write(c, 0, 0);
    }

    @Test
    void theBufferMakesTheComputerWait() {
        PrinterLink link = new PrinterLink();
        assertEquals(0, link.status(0) & ParallelDevice.READY);
        strobe(link, 'x');
        assertTrue(link.isEmpty(), "it is off");
        link.set(true, false);
        assertTrue((link.status(0) & ParallelDevice.NO_PAPER) != 0 && (link.status(0) & ParallelDevice.READY) == 0);
        link.set(true, true);
        for (int i = 0; i < PrinterLink.CAPACITY; i++) {
            assertTrue((link.status(0) & ParallelDevice.READY) != 0);
            strobe(link, i);
        }
        assertEquals(0, link.status(0) & ParallelDevice.READY);
        PrinterLink copy = new PrinterLink();
        copy.load(link.save());
        assertEquals(0, copy.poll());
        assertEquals(1, copy.poll());
        copy.clear();
        assertEquals(-1, copy.poll());
    }
}
