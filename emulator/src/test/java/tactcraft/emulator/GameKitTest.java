package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import tactcraft.console.Rom;
import tactcraft.console.Simeiko;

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

    /** A game in BASIC is translated on the computer and played on the console. */
    @Test
    void basicMakesGames() throws Exception {
        boot();
        c.type("gbasic caves\r");
        c.await("CAVES.NES is ready", 60);
        byte[] game = file("caves");
        Simeiko console = new Simeiko(Rom.of(game));
        for (int i = 0; i < 240; i++) {
            console.frame(0, 0);
        }
        assertEquals('C', console.tile(1, 1));
        assertEquals('0', console.tile(7, 1));
        assertEquals(1, console.tile(4, 8), "a wall");
    }

    /** Writes a file on the floppy with the console of DOS. */
    private void write(String name, String... lines) {
        c.type("cls\rcopy con " + name + "\r");
        c.run(60);
        for (String line : lines) {
            for (int i = 0; i < line.length(); i += 8) {  // not faster than the screen of an XT
                c.type(line.substring(i, Math.min(i + 8, line.length())));
                c.run(6);
            }
            c.type("\r");
            c.run(6);
        }
        c.machine.key(0x1D);
        c.press(0x2C);
        c.machine.key(0x9D);
        c.type("\rcls\r");
        c.run(60);
    }

    private static String row(Simeiko console, int row) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 32; i++) {
            text.append((char) Math.max(' ', console.tile(i, row)));
        }
        return text.toString().stripTrailing();
    }

    private Simeiko play(String name, int frames) throws Exception {
        Simeiko console = new Simeiko(Rom.of(file(name)));
        for (int i = 0; i < frames; i++) {
            console.frame(0, 0);
        }
        return console;
    }

    @Test
    void basicCalculates() throws Exception {
        boot();
        write("chk.bas",
                "DIM m(20, 9), v(300)",
                "PRINT 7*6; \" \"; -7/2; \" \"; -7 MOD 3; \" \"; 300*100; \" \"; 200-500",
                "PRINT 5>3; 5<3; -5<3; -30000<30000; 12 AND 10; \" \"; 5 XOR 1; ABS(-9); SGN(-4)",
                "FOR i = 0 TO 20: FOR j = 0 TO 9: m(i,j)=i*100+j: NEXT j: NEXT i",
                "s=0: FOR i = 20 TO 0 STEP -5: s=s+m(i,9): NEXT i: PRINT s",
                "v(300)=77: v(0)=5: a(10)=3: PRINT v(300)+v(0)+a(10)",
                "READ a, b: RESTORE two: READ d: PRINT a; b; d",
                "GOSUB sub: ON 2 GOTO one, ok",
                "one: PRINT \"WRONG\"",
                "ok: n=0: DO: n=n+1: IF n=4 THEN EXIT DO",
                "LOOP UNTIL n=9",
                "WHILE n<8: n=n+1: WEND",
                "IF n=1 THEN", "PRINT \"WRONG\"", "ELSEIF n=8 THEN", "PRINT \"YES\"", "ELSE", "PRINT \"WRONG\"", "END IF",
                "TILE 31,29,65: PRINT TILE(31,29)",
                "SPRITE 1,50,60,1: SPRITE 2,57,53,1: SPRITE 3,58,60,1: PRINT TOUCH(1,2);TOUCH(1,3)",
                "RECORD 3, 1234: PRINT RECORD(3); \" \"; -32767-1",
                "t=TICKS: WAIT 10: PRINT TICKS-t", "WAIT 5: PRINT 1/s2",
                "sub: PRINT \"SUB\": RETURN", "DATA 10, -20", "two: DATA 32000");
        c.type("gbasic chk\r");
        c.await("CHK.NES is ready", 60);
        Simeiko console = new Simeiko(Rom.of(file("chk")));
        String[] rows = {"42 -3 -1 30000 -300", "-10-1-18 49-1", "5045", "85", "10-2032000", "SUB", "YES", "65", "-10", "1234 -32768", "10"};
        for (int i = 0; i < 240 && !row(console, rows.length - 1).equals(rows[rows.length - 1]); i++) {
            console.frame(0, 0);
        }
        for (int i = 0; i < rows.length; i++) {
            assertEquals(rows[i], row(console, i));
        }
        String shown = "";
        for (int i = 0; i < 60 && !shown.startsWith("In line"); i++) {
            console.frame(0, 0);
            shown = row(console, 2);
        }
        assertEquals("In line 24", shown);
        assertEquals("Nothing can be divided by 0", row(console, 4));
    }

    @Test
    void basicSaysWhatIsWrong() throws Exception {
        boot();
        String[][] wrong = {{"SCREEN 1", "does not know this word"}, {"PRINT 40000", "from -32768 to 32767"}, {"x = 1 +", "missing here"},
                {"DATA hello", "only numbers"}, {"GOTO nowhere", "no line or label NOWHERE"}};
        for (String[] each : wrong) {
            c.type("cls\recho " + each[0] + ">x.bas\rgbasic x\r");
            c.await(each[1], 60);
            c.run(20);
        }
    }

    private void keys(int... codes) {
        for (int code : codes) {
            c.press(code);
            c.run(2);
        }
    }

    /** What the editors for pictures and music save is what BASIC reads. */
    @Test
    void picturesAndMusic() throws Exception {
        boot();
        c.type("tiles my\r");
        c.run(200);
        c.type("3");  // the ball gets a white dot in its corner, and turns
        keys(0x0F);
        c.run(40);
        c.type("x");
        keys(0x3C);
        c.run(80);
        keys(0x01);
        c.run(40);
        c.type("cls\rfind \"257 ball\" my.til\r");
        c.await("257 ball", 60);
        c.type("cls\rtunes my\r");
        c.await("A new song", 60);
        c.type("zx ");
        c.await("D-3", 5);
        keys(0x0F);
        c.type("q");
        c.await("C-4", 5);
        keys(0x3F);
        c.await("Any key stops", 5);
        c.run(20);
        keys(0x01, 0x3C);
        c.await("Saved", 20);
        keys(0x42);
        c.await("SOUND 8", 5);
        c.type("+");
        c.await("sharp", 5);
        keys(0x01);
        c.await("Save it?", 5);
        c.type("y");
        c.await("B:\\>", 20);
        c.type("cls\rtype my.sng\r");
        c.await(".byte C3, 8, D3, 8, 0, 240", 20);
        c.await(".byte 0, 24, C4, 232", 20);
        write("my.bas", "MUSIC ON", "TILE 0, 0, 1", "DO: WAIT: SPRITE 1, 50, 60, 1: LOOP");
        c.type("gbasic my\r");
        c.await("MY.NES is ready", 60);
        byte[] game = file("my");
        assertEquals(3, (game[16 + 32768 + 4096 + 16] >> 7 & 1) | (game[16 + 32768 + 4096 + 24] >> 7 & 1) << 1, "the dot");
        assertEquals(1, play("my", 60).tile(0, 0));
    }

    @Test
    void menuMakesAGame() throws Exception {
        boot();
        c.type("path a:\\;b:\\;%path%\rgame\r");
        c.await("Pixelon GAME", 60);
        c.type("n");
        c.await("Its name", 5);
        c.type("mine\r");
        c.await("In BASIC", 5);
        c.type("b");
        c.await("Here it is", 60);
        c.type("b");
        c.await("MINE.NES is ready", 60);
        c.await("Press any key", 20);
        c.type(" ");
        c.await("cartridge     ", 60);
        ChipLink cartridge = new ChipLink(ChipLink.CARTRIDGE, data -> ChipLink.OK);
        cartridge.setOn(true);
        c.machine.connect(IoPort.LPT_FIRST, cartridge);
        c.type("t");
        for (int i = 0; i < 3000 && cartridge.file() == null; i++) {
            c.run(1);
        }
        assertEquals("MINE", cartridge.file().name());
        c.await("Pixelon GAME", 60);
        keys(0x01);
        c.await("B:\\>", 10);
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
