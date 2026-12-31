package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The kit for games of the 8-bit console, on an XT with a hard disk's worth of floppies. */
class GameKitTest {
    private Console c;

    private void boot() throws Exception {
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA,
                List.of(FloppyType.F360K, FloppyType.F360K), List.of(), List.of(IoPort.LPT_FIRST, IoPort.LPT_SECOND), new byte[128],
                () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image"))), false));
        c.machine.insertFloppy(1, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("software"), "gamedev.img")), false));
        c.await("Press any key", 60);
        c.press(0x01);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
    }

    @Test
    void gamesGoToChipsAndBack() throws Exception {
        boot();
        c.type("burn snake\r");
        c.await("No chip programmer", 20);
        PrinterLink printer = new PrinterLink();
        printer.set(true, true);
        ChipLink programmer = new ChipLink(ChipLink.PROGRAMMER, file -> file[0] == 'N' ? ChipLink.OK : ChipLink.REFUSED);
        programmer.setOn(true);
        programmer.report(false, 5, 0, 0, 0);
        c.machine.connect(IoPort.LPT_FIRST, printer);
        c.machine.connect(IoPort.LPT_SECOND, programmer);
        c.type("cls\rburn readme.txt\r");
        c.await("does not understand", 60);
        c.type("cls\rburn snake 3\r");
        c.await("Written: 0 of 3", 60);
        ChipLink.File file = programmer.file();
        assertEquals("SNAKE", file.name());
        assertEquals(3, programmer.takeCopies());
        programmer.report(true, 0, 2, 1, 1);
        c.await("1 of 3. Put in blank chips", 10);
        programmer.report(false, 2, 0, 3, 0);
        c.await("Done.", 10);
        programmer.setChip(file.data());
        c.type("cls\rburn /r back\r");
        c.await("The chip is in the file", 90);
        c.type("cls\rburn back\r");
        c.await("Written: ", 60);
        assertArrayEquals(file.data(), programmer.file().data());
        c.press(0x01);
        c.await("goes on alone", 10);
        c.type("cls\rburn /s\r");
        c.await("Stopped", 10);
        assertTrue(programmer.takeStop());
        assertTrue(printer.isEmpty(), "the printer must not get anything");
        c.type("cls\rtry snake\r");
        c.await("No developer cartridge", 20);
        ChipLink cartridge = new ChipLink(ChipLink.CARTRIDGE, data -> ChipLink.FORBIDDEN);
        cartridge.setOn(true);
        c.machine.connect(IoPort.LPT_FIRST, cartridge);
        c.type("cls\rtry snake\r");
        c.await("switched writing off", 60);
    }

    private byte[] file(String name) throws Exception {
        ChipLink programmer = new ChipLink(ChipLink.PROGRAMMER, file -> ChipLink.OK);
        programmer.setOn(true);
        c.machine.connect(IoPort.LPT_FIRST, programmer);
        c.type("cls\rburn " + name + "\r");
        c.await("Written: ", 60);
        c.press(0x01);
        c.await("goes on alone", 10);
        return programmer.file().data();
    }

    /** The cartridge in the village comes from the assembler of a real computer. Ours must make the same. */
    @Test
    void assemblerMakesTheSameSnake() throws Exception {
        byte[] sold = Files.readAllBytes(Path.of(System.getProperty("software"), "../../../../../../console/src/main/resources/tactcraft/cartridge/snake.nes"));
        boot();
        c.type("del snake.nes\rbuild snake\r");
        c.await("SNAKE.NES is ready", 300);
        assertArrayEquals(sold, file("snake"));
        c.type("cls\rcopy empty.* my.*\r");
        c.await("my.TIL", 60);
        c.type("cls\rbuild empty\r");
        c.await("EMPTY.NES is ready", 300);
        assertEquals(40976, file("empty").length);
    }

    @Test
    void assemblerSaysWhatIsWrong() throws Exception {
        boot();
        String[][] wrong = {{"lda nothing", "does not exist"}, {"lax 5", "Unknown instruction"}, {"stx 5,x", "does not work with that"},
                {"lda #300", "too large"}, {"lda 5 5", "wrong at the end"}, {".byte 5+", "number is wrong"}, {"beq far", "too far"}};
        for (String[] each : wrong) {
            c.type("cls\recho far = 5 >x.asm\recho " + each[0] + ">>x.asm\rasm65 x\r");
            c.await("X.ASM, line 2: ", 60);
            c.run(20);
            assertTrue(c.screen().contains(each[1]), c.screen());
        }
    }
}
