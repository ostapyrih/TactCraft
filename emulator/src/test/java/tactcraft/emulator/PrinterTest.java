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
        other.load(page.save(), page.position());
        send(other, "o");
        assertEquals("one\ntwo", other.finish());
        other.load("", -1);
        assertFalse(other.isUsed());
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
