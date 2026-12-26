package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Memory cards, the portable floppy drive and the drives of another computer, as DOS sees them. */
class DrivesTest {
    private static final Path SOFTWARE = Path.of(System.getProperty("software"));

    private static MemoryDisk floppy(FloppyType type, String name) throws Exception {
        return new MemoryDisk(type.geometry(), Files.readAllBytes(SOFTWARE.resolve(name)), true);
    }

    private static MemoryDisk card(DiskGeometry geometry) { return new MemoryDisk(geometry, MemoryCards.formatted(geometry), false); }

    private static Console computer(Processor processor, int speed, List<FloppyType> drives, IoPort... ports) throws Exception {
        byte[] image = Files.readAllBytes(SOFTWARE.resolve("../freedos/palmtop.img"));
        if (!drives.equals(List.of(FloppyType.CARD))) {  // only palmtops are sold with the driver
            replace(image, "DEVICE=C:\\FREEDOS\\DRVLINK.SYS", "REM");
            replace(image, "DRVLINK SYS", "NOTHING OLD");
        }
        MemoryDisk hard = new MemoryDisk(DiskGeometry.PALMTOP_2MB, Arrays.copyOf(image, 122 * 2 * 17 * 512), false);
        return new Console(new Machine(new Machine.Config(processor, speed, 640, VideoCard.CGA, drives, List.of(hard), List.of(ports),
                new byte[128], () -> LocalDateTime.of(1992, 12, 24, 10, 30, 15))));
    }

    private static void replace(byte[] image, String old, String text) {
        byte[] from = old.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        for (int i = 0; i < image.length - from.length; i++) {
            if (Arrays.equals(image, i, i + from.length, from, 0, from.length)) {
                byte[] to = (text + " ".repeat(old.length() - text.length())).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                System.arraycopy(to, 0, image, i, to.length);
                return;
            }
        }
        throw new AssertionError("no " + old);
    }

    private static Console palmtop() throws Exception { return computer(Processor.I8086, Machine.XT_SPEED, List.of(FloppyType.CARD), IoPort.COM1); }

    private Runnable others = () -> { };

    private void run(Console c, int ticks) {
        for (int i = 0; i < ticks; i++) {
            c.run(1);
            others.run();
        }
    }

    private void await(Console c, String text, int seconds) {
        for (int i = 0; i < seconds * 20 && !c.screen().contains(text); i++) {
            run(c, 1);
        }
        assertTrue(c.screen().contains(text), "no \"" + text + "\":\n" + c.screen());
    }

    /** The cable goes on working while somebody types. */
    private void type(Console c, String text) {
        for (char key : text.toCharArray()) {
            c.type(String.valueOf(key));
            others.run();
            others.run();
        }
    }

    private void command(Console c, String text, String answer) {
        type(c, "cls\r");
        run(c, 6);
        type(c, text + "\r");
        await(c, answer, 90);
        for (int quiet = 0; quiet < 40; quiet++) {  // until it reads the keyboard again
            long before = c.executed;
            run(c, 1);
            if (c.executed - before > 6000) {
                quiet = 0;
            }
        }
    }

    private void install(Console c, String line) {
        c.await("C:\\>", 90);
        c.type("a:\rinstall" + line + "\r");
        c.await("Ready. Restart", 60);
        c.run(40);
        c.type("c:\r");
        c.run(20);
    }

    @Test
    void cardGoesFromTheDesktopToThePalmtop() throws Exception {
        for (DiskGeometry size : List.of(DiskGeometry.CARD_512K, DiskGeometry.CARD_1MB)) {
            Console desktop = computer(Processor.I80286, Machine.AT_SPEED, List.of(FloppyType.F1200K), IoPort.COM1, IoPort.CARD_READER);
            desktop.machine.insertFloppy(0, floppy(FloppyType.F360K, "drives.img"));
            install(desktop, " card");
            desktop.machine.insertFloppy(0, null);
            desktop.restart();
            await(desktop, "reader is a drive", 60);
            desktop.await("C:\\>", 60);
            command(desktop, "dir d:", "not ready");
            desktop.type("f");
            run(desktop, 40);
            desktop.type("f");
            run(desktop, 40);
            MemoryDisk card = card(size);
            desktop.machine.insertCard(card);
            command(desktop, "echo from the desktop > d:hello.txt", "C:\\>");
            command(desktop, "copy c:\\freedos\\command.com d:", "=>> d:command.com");
            command(desktop, "dir d:", size == DiskGeometry.CARD_1MB ? "9" : "4");
            desktop.machine.insertCard(null);

            Console palmtop = palmtop();
            palmtop.machine.insertFloppy(0, card);  // it does not try to start from it
            palmtop.await("C:\\>", 90);
            assertFalse(palmtop.screen().contains("bootable"), palmtop.screen());
            command(palmtop, "type a:hello.txt", "from the desktop");
            command(palmtop, "copy /b a:command.com c:\\x.com", "=>> c:\\x.com");
            command(palmtop, "c:\\x /c echo it runs", "\nit runs");
            command(palmtop, "echo and back > a:back.txt", "C:\\>");
            assertTrue(palmtop.machine.activity().floppyMotors() == 0, "nothing turns");
            palmtop.machine.insertFloppy(0, null);
            desktop.machine.insertCard(card);
            command(desktop, "type d:back.txt", "and back");
            MemoryDisk other = card(DiskGeometry.CARD_512K);
            desktop.machine.insertCard(other);
            command(desktop, "dir d:", "File not found");
            assertFalse(desktop.screen().contains("BACK"), "another card, another directory:\n" + desktop.screen());
        }
    }

    @Test
    void batteryCommand() throws Exception {
        Console c = palmtop();
        c.await("A: memory card   C: disk", 90);
        c.await("C:\\>", 60);
        command(c, "battery", "no battery");
        c.machine.setBattery(new BatteryGauge(70, false, false, 302));
        command(c, "battery", "about 5 h 2 min");
        assertTrue(c.screen().contains(" 70%") && !c.screen().contains("Low!"), c.screen());
        c.machine.setBattery(new BatteryGauge(7, false, false, 30));
        command(c, "battery", "Low!");
        assertTrue(c.screen().contains("about 30 min"), c.screen());
        c.machine.setBattery(new BatteryGauge(100, true, false, BatteryGauge.UNKNOWN));
        command(c, "battery", "battery full");

        // The floppy gives it to an older one.
        Console desktop = computer(Processor.I80286, Machine.AT_SPEED, List.of(FloppyType.F1200K), IoPort.COM1);
        desktop.machine.insertFloppy(0, floppy(FloppyType.F360K, "drives.img"));
        desktop.await("C:\\>", 90);
        command(desktop, "del freedos\\battery.com", "C:\\>");
        desktop.type("a:\rinstall battery\r");
        desktop.await("Ready. Type BATTERY", 60);
        desktop.run(40);
        command(desktop, "c:\\freedos\\battery", "no battery");
    }

    @Test
    void portableDrive() throws Exception {
        portableDrive(palmtop());

        // A desktop computer needs the driver first. With a card reader as well there are four new drives.
        Console c = computer(Processor.I80286, Machine.AT_SPEED, List.of(FloppyType.F1200K), IoPort.COM1, IoPort.CARD_READER);
        others = () -> { };
        c.machine.insertFloppy(0, floppy(FloppyType.F360K, "drives.img"));
        install(c, " link");
        type(c, "a:\rinstall card\r");
        run(c, 200);
        c.machine.insertFloppy(0, null);
        c.restart();
        c.machine.insertCard(card(DiskGeometry.CARD_1MB));
        portableDrive(c);
        command(c, "echo on the card > g:x.txt", "D:\\>");
        command(c, "type g:x.txt", "\non the card");
    }

    private void portableDrive(Console c) throws Exception {
        c.await("three drives", 90);
        c.await("C:\\>", 60);
        command(c, "dir d:", "not ready");  // no cable
        type(c, "f");
        run(c, 40);
        type(c, "f");
        run(c, 40);
        PortableDrive drive = new PortableDrive();
        c.machine.receiveSerial(IoPort.COM1, List.of(SerialEvent.lines(0, SerialEvent.DSR | SerialEvent.CTS | SerialEvent.DCD)));
        others = () -> {
            drive.receive(c.machine.takeSerial(IoPort.COM1));
            c.machine.receiveSerial(IoPort.COM1, drive.tick());
        };
        drive.insert(floppy(FloppyType.F720K, "pbx_720.img"));
        command(c, "dir d:*.com", "VPBX");
        long before = c.ticks;
        command(c, "copy d:vpbx.com c:\\", "=>> c:\\vpbx.com");
        assertTrue(c.ticks - before < 20 * 12, "copying took " + (c.ticks - before) / 20 + " s");
        command(c, "d:", "D:\\>");
        command(c, "install", "Installed in C:");
        command(c, "echo x > d:x.txt", "write-protection");
        type(c, "f");
        run(c, 60);
        drive.insert(new MemoryDisk(FloppyType.F720K.geometry(), MemoryCards.formatted(FloppyType.F720K.geometry()), false));
        command(c, "dir d:", "File not found");
        command(c, "copy c:\\freedos\\command.com d:", "=>> d:");
        command(c, "copy d:command.com c:\\y.com", "=>> c:\\y.com");
        assertTrue(drive.takeMoved());
        command(c, "echo compare > d:two.txt", "D:\\>");
        command(c, "type d:two.txt", "\ncompare");
    }

    @Test
    void drivesOfAnotherComputer() throws Exception {
        Console desktop = computer(Processor.I8086, Machine.XT_SPEED, List.of(FloppyType.F360K), IoPort.COM1, IoPort.COM2);
        Console c = palmtop();
        c.await("three drives", 90);
        c.await("C:\\>", 60);
        desktop.await("C:\\>", 90);
        desktop.type("md secret\recho deep > secret\\note.txt\r");
        desktop.run(60);
        desktop.machine.insertFloppy(0, floppy(FloppyType.F360K, "drives.img"));
        desktop.type("a:drvlink 2\r");
        desktop.await("Leave this running", 60);
        desktop.machine.insertFloppy(0, floppy(FloppyType.F360K, "comm.img"));
        c.machine.announceLines(IoPort.COM1);
        desktop.machine.announceLines(IoPort.COM2);
        others = () -> {
            desktop.run(1);
            desktop.machine.receiveSerial(IoPort.COM2, c.machine.takeSerial(IoPort.COM1).stream().map(SerialEvent::crossed).toList());
            c.machine.receiveSerial(IoPort.COM1, desktop.machine.takeSerial(IoPort.COM2).stream().map(SerialEvent::crossed).toList());
        };
        run(c, 5);
        command(c, "type d:\\secret\\note.txt", "deep");
        long before = c.ticks;
        command(c, "copy e:vcomm.com c:\\", "=>> c:\\vcomm.com");
        assertTrue(c.ticks - before < 20 * 12, "copying took " + (c.ticks - before) / 20 + " s");
        desktop.machine.insertFloppy(0, floppy(FloppyType.F360K, "pbx.img"));
        command(c, "dir e:*.com", "VPBX");
        command(c, "copy c:\\freedos\\command.com d:\\secret", "=>> d:\\secret\\command.com");
        command(c, "echo written far away > d:\\secret\\far.txt", "C:\\>");
        command(c, "dir f:", "unknown unit");
        type(c, "f");
        run(c, 40);
        long idle = desktop.executed;
        run(c, 100);
        assertTrue((desktop.executed - idle) / 100 < 400, "waiting costs little: " + (desktop.executed - idle) / 100);
        desktop.press(0x01);
        desktop.await("yours again", 10);
        others = () -> { };
        desktop.type("cls\rtype secret\\far.txt\rsecret\\command /c echo the copy runs\r");
        desktop.await("written far away", 20);
        desktop.await("\nthe copy runs", 60);
        command(c, "dir d:", "not ready");
    }
}
