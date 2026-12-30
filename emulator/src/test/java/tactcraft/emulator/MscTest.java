package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tactcraft.telephone.Exchange;
import tactcraft.telephone.HomeRegister;
import tactcraft.telephone.MobileSwitch;
import tactcraft.telephone.MobileSwitch.News;
import tactcraft.telephone.Tone;

/** The MSC program runs a real switching centre, and PBX on another computer the telephone exchange next to it. */
class MscTest implements MobileSwitch.Network {
    private final MobileSwitch centre = new MobileSwitch(this);
    private final Exchange exchange = new Exchange();
    private final HomeRegister home = new HomeRegister();
    private final List<String> told = new ArrayList<>();
    private Console msc, pbx;
    private String away = "";

    @Override
    public String find(String number) {
        HomeRegister.Subscriber s = home.find(number);
        return s == null ? "NONE" : s.isBarred() ? "BARRED" : number.equals(away) ? "OFF" : s.kind() == HomeRegister.Kind.PAGER ? "PAGER" : "ON";
    }

    @Override
    public String ring(String number, String from) { return home.find(number).kind() == HomeRegister.Kind.PAGER ? "PAGER" : null; }

    @Override
    public void tell(String number, News news) { told.add(number + " " + news); }

    @Override
    public String store(String from, String to, String text) { return home.store(null, from, to, text); }

    @Override
    public Exchange exchange() { return pbx == null ? null : exchange; }

    @Override
    public List<String> status() { return List.of("LINK 1 HLR ON", "LINK 2 TOWER ON"); }

    private static Console boot(String software) throws Exception {
        Console c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA,
                List.of(FloppyType.F360K, FloppyType.F360K), List.of(), List.of(IoPort.COM1), new byte[128],
                () -> LocalDateTime.of(1993, 5, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image"))), true));
        c.machine.insertFloppy(1, new MemoryDisk(FloppyType.F360K.geometry(),
                Files.readAllBytes(Path.of(System.getProperty("software"), software + ".img")), false));
        c.await("Press any key", 60);
        c.press(0x01);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.run(20);
        return c;
    }

    private static byte[] sent(Console c) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (SerialEvent event : c.machine.takeSerial(IoPort.COM1)) {
            if (event.kind() == SerialEvent.Kind.DATA) {
                out.write(event.value());
            }
        }
        return out.toByteArray();
    }

    private static void give(Console c, byte[] bytes) {
        List<SerialEvent> events = new ArrayList<>();
        for (byte b : bytes) {
            events.add(SerialEvent.data(0, b, 12, SerialEvent.FORMAT_8N1));
        }
        c.machine.receiveSerial(IoPort.COM1, events);
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            msc.run(1);
            centre.receive(sent(msc));
            give(msc, centre.takeOutput());
            centre.tick();
            if (pbx != null) {
                pbx.run(1);
                exchange.receive(sent(pbx));
                give(pbx, exchange.takeOutput());
            }
        }
    }

    private void type(Console c, String text) {
        for (int i = 0; i < text.length(); i += 12) {
            c.type(text.substring(i, Math.min(text.length(), i + 12)));
            run(15);
        }
        run(30);
    }

    private static void see(Console c, String text) { assertTrue(c.screen().contains(text), "no \"" + text + "\" in\n" + c.screen()); }

    private void told(String... what) {
        assertEquals(List.of(what), told);
        told.clear();
    }

    private void begin() throws Exception {
        for (int i = 0; i < 3; i++) {
            home.issue(HomeRegister.Kind.SIM);  // 5001 to 5003
        }
        home.issue(HomeRegister.Kind.PAGER);
        msc = boot("operator");
        centre.start();
        type(msc, "msc\r");
        run(60);
        see(msc, "The switching centre is ready");
        see(msc, "LINK 2 TOWER ON");
    }

    @Test
    void connectsMobileTelephones() throws Exception {
        begin();
        assertTrue(centre.dial("5001", "5002"));
        run(20);
        told("5001 RINGING");
        centre.answer("5002");
        run(20);
        told("5001 TALKING", "5002 TALKING");
        see(msc, "5002 answers");
        centre.dial("5003", "5001");
        run(20);
        told("5003 BUSY");
        run(40);
        see(msc, "5003 -> 5001 busy");
        type(msc, "list\r");
        see(msc, "5001 -> 5002  talk");
        run(61 * 20);
        centre.hangUp("5002");
        run(30);
        told("5001 END", "5002 END");
        see(msc, "5001 -> 5002  01:");

        type(msc, "cls\r");
        see(msc, "FWD number number");
        centre.dial("5001", "5004");
        run(20);
        told("5001 PAGED");
        centre.dial("5001", "777");
        run(20);
        told("5001 ERROR");
        away = "5002";
        centre.dial("5001", "5002");
        run(20);
        told("5001 ABSENT");
        type(msc, "find 5002\r");
        see(msc, "HOME 5002 OFF");

        type(msc, "fwd 5002 5003\r");
        centre.dial("5001", "5002");
        run(20);
        told("5001 RINGING");
        see(msc, "5001 -> 5003 calls");
        centre.hangUp("5001");
        run(20);
        run(40);
        see(msc, "5001 -> 5003 no answer");
        told.clear();
        type(msc, "save\r");
        run(60);
        see(msc, "Saved.");

        assertTrue(centre.message("5001", "5002", "Hello"));
        run(40);
        assertEquals("Hello", home.find("5002").waiting().getFirst().text());
        centre.message("5001", "5999", "Hello");
        run(40);
        see(msc, "Message not delivered: NUMBER");

        type(msc, "exit\r");
        type(msc, "cls\r");
        type(msc, "msc\r");
        run(60);
        type(msc, "list\r");
        see(msc, "5002 goes to 5003");
        type(msc, "fwd 5002 -\r");
        type(msc, "list\r");
        see(msc, "No calls");
        type(msc, "exit\r");
        type(msc, "type msc.log\r");
        run(40);
        see(msc, "05-24 10:3");
        see(msc, "5001 -> 5002 message");
    }

    @Test
    void callsLandlinesAndBack() throws Exception {
        begin();
        pbx = boot("pbx");
        exchange.start();
        exchange.trunk(true, centre);
        type(pbx, "pbx\r");
        run(60);
        see(pbx, "TRUNK MOBILE");

        exchange.hook(0, true);
        run(15);
        for (char digit : "5002".toCharArray()) {
            exchange.digit(0, digit);
            run(12);
        }
        run(30);
        see(pbx, "101 calls 5002");
        see(msc, "T101 -> 5002 calls");
        assertEquals(Tone.RINGING, exchange.tone(0));
        centre.answer("5002");
        run(30);
        assertEquals(Tone.OFF, exchange.tone(0));
        assertEquals("T1", centre.peer("5002"));
        type(pbx, "list\r");
        see(pbx, "mobile");
        exchange.hook(0, false);
        run(30);
        assertNull(centre.peer("5002"));
        see(pbx, "101 -> 5002  00:");

        told.clear();
        centre.dial("5001", "103");
        run(40);
        told("5001 RINGING");
        assertTrue(exchange.isRinging(2));
        exchange.hook(2, true);
        run(40);
        told("5001 TALKING");
        assertEquals("5001", centre.subscriber(0));
        centre.hangUp("5001");
        run(40);
        assertEquals(Tone.BUSY, exchange.tone(2));
        see(pbx, "5001 -> 103  00:");
        exchange.hook(2, false);
        run(20);

        centre.dial("5001", "104");
        run(40);
        assertTrue(exchange.isRinging(3));
        centre.hangUp("5001");
        run(40);
        assertTrue(!exchange.isRinging(3));
        see(pbx, "5001 -> 104 no answer");

        told.clear();
        centre.dial("5001", "999");
        run(40);
        told("5001 RINGING", "5001 ERROR");  // for a moment, until PBX says that nobody has the number

        exchange.hook(0, true);  // nobody there
        run(15);
        for (char digit : "5999".toCharArray()) {
            exchange.digit(0, digit);
            run(12);
        }
        run(30);
        assertEquals(Tone.ERROR, exchange.tone(0));
    }
}
