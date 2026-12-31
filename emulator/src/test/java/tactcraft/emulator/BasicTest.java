package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** BASIC.COM from the programming floppy. */
class BasicTest {
    private static final int ESC = 0x01, ENTER = 0x1C;
    private Console c;

    /** The floppy with more files on it. */
    private static byte[] floppy(String... files) throws Exception {
        byte[] disk = Files.readAllBytes(Path.of(System.getProperty("software"), "dev.img"));
        int root = 5 * 512, data = 12 * 512, cluster = 2;
        for (int i = 0; i < files.length; i += 2) {
            byte[] text = files[i + 1].replace("\n", "\r\n").getBytes(StandardCharsets.ISO_8859_1);
            while (disk[root] != 0) {
                root += 32;
            }
            String[] name = files[i].split("\\.");
            System.arraycopy(String.format("%-8s%-3s", name[0], name[1]).getBytes(StandardCharsets.US_ASCII), 0, disk, root, 11);
            disk[root + 11] = 0x20;
            disk[root + 28] = (byte) text.length;
            disk[root + 29] = (byte) (text.length >> 8);
            int last = 0;
            for (int at = 0; at < text.length; at += 1024) {
                while (fat(disk, cluster) != 0) {
                    cluster++;
                }
                if (last == 0) {
                    disk[root + 26] = (byte) cluster;
                    disk[root + 27] = (byte) (cluster >> 8);
                } else {
                    fat(disk, last, cluster);
                }
                fat(disk, cluster, 0xFFF);
                last = cluster;
                System.arraycopy(text, at, disk, data + (cluster - 2) * 1024, Math.min(1024, text.length - at));
            }
        }
        return disk;
    }

    private static int fat(byte[] disk, int cluster) {
        int at = 512 + cluster * 3 / 2, word = (disk[at] & 0xFF) | (disk[at + 1] & 0xFF) << 8;
        return cluster % 2 == 0 ? word & 0xFFF : word >> 4;
    }

    private static void fat(byte[] disk, int cluster, int value) {
        for (int copy = 0; copy < 2; copy++) {
            int at = 512 + copy * 1024 + cluster * 3 / 2;
            if (cluster % 2 == 0) {
                disk[at] = (byte) value;
                disk[at + 1] = (byte) (disk[at + 1] & 0xF0 | value >> 8);
            } else {
                disk[at] = (byte) (disk[at] & 0x0F | value << 4);
                disk[at + 1] = (byte) (value >> 4);
            }
        }
    }

    private void boot(String... files) throws Exception {
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA,
                List.of(FloppyType.F360K, FloppyType.F360K), List.of(), List.of(IoPort.COM1), new byte[128],
                () -> java.time.LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image"))), true));
        c.machine.insertFloppy(1, new MemoryDisk(FloppyType.F360K.geometry(), floppy(files), false));
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.run(40);
    }

    private void run(String command, String expected) {
        c.type("cls\r" + command + "\r");
        c.await("end.", 60);
        c.run(20);
        String screen = c.screen();
        int from = screen.indexOf(command) + command.length() + 1;
        assertEquals(expected.strip(), screen.substring(from, screen.indexOf("end.", from)).strip());
    }

    @Test
    void theLanguage() throws Exception {
        String program = """
                ' numbers
                PRINT 1 + 2 * 3; " "; (1 + 2) * 3; " "; 7 / 2; " "; -7 / 2; " "; -7 MOD 3; " "; 2147483647
                PRINT 100000 * 3000 / 70000; " "; 123456789 / 100000; " "; -5 + 3; " "; - 5 - -3; " "; &H1F; " "; HEX$(48879); " "; HEX$(-1)
                PRINT 1 < 2; 2 < 1; -1 < 1; 70000 > 69999; 5 = 5 AND 3 <> 3; NOT 0; 6 XOR 3; 5 OR 2; NOT 1 = 2
                PRINT ABS(-70000); " "; SGN(-4); SGN(0); SGN(9); " "; VAL(" -12x"); " "; VAL("2000000000")
                ' texts
                a$ = "Hello": b$ = a$ + ", " + "world"
                PRINT b$; " "; LEN(b$); LEFT$(b$, 2); RIGHT$(b$, 3); MID$(b$, 4, 5); MID$(b$, 8); "|"; MID$(b$, 99); "|"; INSTR(b$, "wor"); INSTR(b$, "xx")
                PRINT UCASE$(a$); LCASE$(a$); CHR$(65); ASC("a"); STR$(-5) + "x"; STRING$(3, "*"); STRING$(2, 66); SPACE$(2); "|"
                PRINT "abc" < "abd"; "abc" < "ab"; "" = ""; a$ = "Hello"; a$ <> "Hello"
                IF a$ > "A" THEN PRINT "yes"; ELSE PRINT "no";
                IF a$ > "a" THEN PRINT "yes" ELSE PRINT "no"
                ' ways
                FOR i = 1 TO 3: FOR j = 3 TO 1 STEP -1: PRINT i * j; : NEXT j, i
                FOR i = 5 TO 1: PRINT "never": NEXT
                PRINT "|"; i
                WHILE i < 9: i = i + 1: IF i = 7 THEN PRINT "seven ";
                WEND
                DO: i = i - 1: IF i = 4 THEN EXIT DO
                LOOP
                DO UNTIL i = 0: i = i - 1: LOOP
                DO: i = i + 2: LOOP WHILE i < 7
                PRINT i
                FOR k = 1 TO 4
                  IF k = 1 THEN
                    PRINT "one ";
                  ELSEIF k = 2 THEN
                    PRINT "two ";
                  ELSE
                    IF k = 3 THEN GOSUB three ELSE PRINT "many"
                  END IF
                NEXT k
                FOR k = 0 TO 3: ON k GOTO first, 200: PRINT "none ";
                back: NEXT k
                PRINT
                GOTO data_part
                three: PRINT "three "; : RETURN
                first: PRINT "first "; : GOTO back
                200 PRINT "second "; : GOTO back
                data_part:
                DATA 5, apple pie , "a, b", -7
                READ n, a$, b$, m: PRINT n; a$; "|"; b$; "|"; m
                DATA last
                READ a$: PRINT a$;
                RESTORE more: READ a$: PRINT a$;
                RESTORE: READ n: PRINT n
                more: DATA here
                ' arrays
                DIM grid(20, 10), names$(300)
                FOR y = 0 TO 10: FOR x = 0 TO 20: grid(x, y) = x * 1000 + y: NEXT x, y
                names$(300) = "end of it": few(10) = 9
                PRINT grid(20, 10); " "; grid(3, 7); " "; names$(300); names$(1); few(10); few(1)
                FOR i = 1 TO 400: t$ = "": FOR j = 1 TO 20: t$ = t$ + "ab": names$(j) = t$: NEXT j, i
                PRINT LEN(names$(20)); names$(2)
                OPEN "T.TXT" FOR OUTPUT AS #1
                FOR i = 1 TO 100: PRINT #1, "line "; i; ", x": NEXT: CLOSE #1
                OPEN "T.TXT" FOR APPEND AS #1: PRINT #1, "last": CLOSE
                OPEN "T.TXT" FOR INPUT AS #2: INPUT #2, a$, b$: n = 1
                WHILE NOT EOF(2): LINE INPUT #2, l$: n = n + 1: WEND: CLOSE #2
                PRINT a$; "|"; b$; "|"; l$; n
                PRINT DATE$; " "; COMMAND$; " "; PEEK(64, 73)
                PRINT "end."
                """;
        boot("T.BAS", program, "BAD1.BAS", "PRINT 1\nIF 2 PRINT\n", "BAD2.BAS", "x = 0\nPRINT 5 / x\n", "BAD3.BAS", "GOTO nowhere\n",
                "BAD4.BAS", "FOR i = 1 TO 3\nPRINT i\n", "BAD5.BAS", "a$ = 5\n");
        String expected = """
                7 9 3 -3 -1 2147483647
                4285 1234 -2 -2 31 BEEF FFFFFFFF
                -10-1-10-157-1
                70000 -101 -12 2000000000
                Hello, world 12Herldlo, wworld||80
                HELLOhelloA97-5x***BB  |
                -10-1-10
                yesno
                321642963|5
                seven 8
                one two three many
                none first second none
                5apple pie|a, b|-7
                lasthere5
                20010 3007 end of it90
                40abab
                line 1|x|last101
                12-24-1990 some words 3
                """;
        run("basic t some words", expected);
        c.type("cls\rbasic /c t\r");
        c.await("t.COM is ready", 20);
        c.run(20);
        c.type("del t.txt\r");
        c.run(60);
        run("t some words", expected);

        see("basic bad1", "Line 2: There should be THEN here.\nIF 2 PRINT");
        see("basic bad2", "Line 2: Nothing can be divided by 0.");
        see("basic bad3", "There is no line or label NOWHERE");
        see("basic bad4", "Line 1: This IF, FOR, WHILE or DO has no end.");
        see("basic bad5", "Line 1: There should be a text, not a number.");
        see("basic none", "There is no such program.");
    }

    private void see(String command, String text) {
        c.type("cls\r" + command + "\r");
        c.await(text, 20);
        c.await("B:\\>", 5);
    }

    @Test
    void thePrompt() throws Exception {
        boot("ASK.BAS", "INPUT \"Two\"; a, b$\nLINE INPUT \"Line: \"; c$\nPRINT a * 2; b$; \"|\"; c$\n");
        c.type("basic\r");
        c.await("Ok", 20);
        c.type("print 6*7\r");
        c.await("\n42\nOk", 5);
        c.type("a=5:b$=\"x\"\rcls\rprint a+1;b$\r");
        c.await("\n6x\nOk", 5);
        c.type("cls\r20 print i;\r10 for i=1 to 3\r30 next\r25 print \"no\"\r25\r20 print i;\"-\";\rlist\r");
        c.await("Ok\n10 for i=1 to 3\n20 print i;\"-\";\n30 next\nOk".substring(3), 10);
        assertEquals(1, c.screen().split("print \"no\"", -1).length - 1, "only where it was typed");
        c.type("cls\rrun\r");
        c.await("1-2-3-\nOk", 10);
        c.type("save my\rnew\rcls\rlist\r");
        c.run(20);
        c.type("load my\rlist 20\r");
        c.await("list 20\n20 print", 10);
        c.type("cls\r5 do\r6 loop\rrun\r");
        c.run(40);
        c.machine.key(0x1D);
        c.press(0x2E);
        c.machine.key(0x1D | 0x80);
        c.await("Stopped.", 5);
        c.type("cls\rprin 5\r");
        c.await("There should be '=' here.\nprin 5\nOk", 5);
        c.type("cls\rload ask\rrun\r");
        c.await("Two?", 10);
        c.type("21, me\r");
        c.await("Line:", 5);
        c.type("one, two\r");
        c.await("42me|one, two\nOk", 5);
        c.type("cls\rfiles\r");
        c.await("SNAKE.BAS", 20);
        c.type("system\r");
        c.await("B:\\>", 10);
    }

    @Test
    void theExamples() throws Exception {
        boot();
        c.type("basic hello\r");
        c.await("name?", 20);
        c.type("Olena\r");
        c.await("5. Hello, Olena!", 5);
        c.run(20);
        c.type("cls\rbasic picture\r");
        c.run(400);
        assertTrue(c.machine.frame().isGraphics());
        VgaTest.shot(c.machine.frame(), "basic-picture");
        c.press(ENTER);
        c.await("B:\\>", 10);
        c.type("basic guess\r");
        c.await("Your guess?", 20);
        for (int low = 1, high = 99; !c.screen().contains("Another one"); ) {
            int guess = (low + high) / 2;
            c.type(guess + "\r");
            c.run(6);
            if (c.screen().contains("Another one")) {
                break;
            }
            if (c.screen().lastIndexOf("bigger") > c.screen().lastIndexOf("smaller")) {
                low = guess + 1;
            } else {
                high = guess - 1;
            }
            assertTrue(low <= high, c.screen());
        }
        c.type("n\r");
        c.await("B:\\>", 10);
        c.type("basic snake\r");
        c.await("SNAKE  ", 20);
        c.await("####", 5);
        VgaTest.shot(c.machine.frame(), "basic-snake");
        c.press(0x48);
        c.run(20);
        VgaTest.shot(c.machine.frame(), "basic-snake2");
        c.await("Again (y/n)?", 30);
        c.type("n");
        c.await("B:\\>", 10);
    }

    @Test
    void installs() throws Exception {
        byte[] image = java.util.Arrays.copyOf(Files.readAllBytes(Path.of(System.getProperty("software"), "../freedos/palmtop.img")), 122 * 2 * 17 * 512);
        c = new Console(new Machine(Console.config(Machine.XT_SPEED * 4, FloppyType.F360K, List.of(new MemoryDisk(DiskGeometry.PALMTOP_2MB, image, false)), new byte[128])));
        c.await("C:\\>", 90);
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), floppy(), true));
        c.type("a:\r");
        c.await("A:\\>", 20);
        c.type("install\r");
        c.await("Installed. Type C:", 120);
        c.run(20);
        c.type("c:\r");
        c.run(20);
        c.machine.insertFloppy(0, null);
        c.type("cd \\basic\rbasic hello\r");
        c.await("name?", 20);
        c.type("\r");
        c.await("5. Hello, stranger!", 5);
        c.run(20);
        c.type("cls\rcd \\asm\rbuild hello\r");
        c.await("hello.com is ready", 90);
    }
}
