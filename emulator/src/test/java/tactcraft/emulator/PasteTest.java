package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Text copied outside the game reaches programs without losing a letter. */
class PasteTest {
    private static final int F2 = 0x3C, ESC = 0x01, CAPS_LOCK = 0x3A;

    private static MemoryDisk disk(String property, String name) throws Exception {
        return new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty(property), name)), false);
    }

    private static Console boot(Processor processor) throws Exception {
        Console c = new Console(new Machine(new Machine.Config(processor, Machine.XT_SPEED * (processor.isAt() ? 4 : 1), 640,
                processor.isAt() ? VideoCard.VGA : VideoCard.CGA, List.of(FloppyType.F360K, FloppyType.F360K), List.of(), List.of(),
                new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, disk("freedos.image", ""));
        c.machine.insertFloppy(1, disk("software", "office.img"));
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
        return c;
    }

    @ParameterizedTest
    @EnumSource(value = Processor.class, names = {"I8086", "I80386"})
    void nothingIsLost(Processor processor) throws Exception {
        Console c = boot(processor);
        c.press(CAPS_LOCK);
        c.machine.paste(PastedText.of("echo Pasted: {\"ok\"} ~100%\necho second\n").text());
        c.await("\nPasted: {\"ok\"} ~100%", 20);
        c.await("\nsecond", 20);

        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            text.append("Line ").append(i).append(": The quick brown fox, (jumps) over_the [lazy] dog!\n");
        }
        c.machine.paste("edit new.txt\r");
        c.await("A new file.", 20);
        c.machine.paste(PastedText.of(text.toString()).text());
        c.await("Line 61 ", 60);
        c.press(F2);
        c.await("Saved.", 20);
        c.press(ESC);
        c.await("B:\\>", 20);
        c.machine.paste("cls\rfind /c \"jumps\" new.txt\rdir new.txt\r");
        int size = text.length() + 60;
        c.await(size / 1000 + "," + size % 1000, 30);
    }

    @Test
    void aKeyStopsIt() throws Exception {
        Console c = boot(Processor.I8086);
        c.machine.paste("rem " + "x".repeat(100) + " end");
        c.run(3);
        c.press(ESC);
        c.run(60);
        assertFalse(c.screen().contains("end"));
        assertTrue(c.screen().contains("rem xx"), c.screen());
    }

    @Test
    void makesTextFitTheKeyboard() {
        PastedText text = PastedText.of("a\tb\r\n\u201Ccaf\u00E9\u201D \u2014 it\u2019s\u2026\uFEFF \u0457\uD83D\uDE00");
        assertEquals("a       b\r\"cafe\" - it's... ??", text.text());
        assertEquals(2, text.replaced());
        assertFalse(text.cut());
        PastedText big = PastedText.of("x".repeat(PastedText.LIMIT + 1));
        assertTrue(big.cut());
        assertEquals(PastedText.LIMIT, big.text().length());
        for (char c = ' '; c < 0x7F; c++) {
            assertTrue(PastedText.key(c) != 0, "no key for " + c);
        }
    }
}
