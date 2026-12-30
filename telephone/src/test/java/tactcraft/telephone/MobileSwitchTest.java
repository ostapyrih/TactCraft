package tactcraft.telephone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tactcraft.telephone.MobileSwitch.News;

class MobileSwitchTest implements MobileSwitch.Network {
    private final MobileSwitch msc = new MobileSwitch(this);
    private final Exchange exchange = new Exchange();
    private final HomeRegister home = new HomeRegister();
    private final List<String> told = new ArrayList<>();
    private String anna, bohdan;

    @BeforeEach
    void start() {
        anna = home.issue(HomeRegister.Kind.SIM).number();
        bohdan = home.issue(HomeRegister.Kind.SIM).number();
        exchange.start();
        exchange.trunk(true, msc);
        msc.start();
        assertEquals("READY 16\r\n", msc());
        assertEquals("READY 24 8\r\nTRUNK MOBILE\r\n", pbx());
    }

    private String msc() { return new String(msc.takeOutput(), StandardCharsets.US_ASCII); }

    private String pbx() { return new String(exchange.takeOutput(), StandardCharsets.US_ASCII); }

    private String msc(String command) {
        msc.receive((command + "\r").getBytes(StandardCharsets.US_ASCII));
        return msc();
    }

    private String pbx(String command) {
        exchange.receive((command + "\r").getBytes(StandardCharsets.US_ASCII));
        return pbx();
    }

    @Override
    public String find(String number) {
        HomeRegister.Subscriber s = home.find(number);
        return s == null ? "NONE" : s.isBarred() ? "BARRED" : "ON";
    }

    @Override
    public String ring(String number, String from) {
        told.add(number + " rings from " + from);
        return null;
    }

    @Override
    public void tell(String number, News news) { told.add(number + " " + news); }

    @Override
    public String store(String from, String to, String text) { return home.store(home.find(from).id(), from, to, text); }

    @Override
    public Exchange exchange() { return exchange; }

    @Override
    public List<String> status() { return List.of(); }

    private void told(String... what) {
        assertEquals(List.of(what), told);
        told.clear();
    }

    @Test
    void connectsSubscribers() {
        assertTrue(msc.dial(anna, bohdan));
        assertFalse(msc.dial(anna, bohdan), "she calls already");
        assertEquals("CALL 1 5001 5002\r\n", msc());
        assertEquals("ERR NUMBER\r\n", msc("RING 1 5009"));
        assertEquals("OK\r\n", msc("RING 1 5002"));
        told("5002 rings from 5001", "5001 RINGING");
        assertNull(msc.peer(anna));
        msc.answer(anna);  // it is not she who is called
        assertNull(msc.peer(anna));
        msc.answer(bohdan);
        assertEquals("ANSWER 1\r\n", msc());
        assertEquals(bohdan, msc.peer(anna));
        assertEquals(anna, msc.peer(bohdan));
        told("5001 TALKING", "5002 TALKING");
        msc.hangUp(bohdan);
        assertEquals("END 1\r\n", msc());
        told("5001 END", "5002 END");
        assertEquals(0, msc.calls());

        msc.dial(bohdan, anna);
        assertEquals("CALL 2 5002 5001\r\n", msc());
        msc("RING 2 5001");
        told.clear();
        msc.hangUp(anna);
        told("5002 BUSY", "5001 END");
    }

    @Test
    void callsFailWithoutAProgram() {
        msc.dial(anna, bohdan);
        for (int i = 0; i <= MobileSwitch.PATIENCE; i++) {
            msc.tick();
        }
        told("5001 ERROR");
    }

    @Test
    void landlineCallsSubscriber() {
        exchange.hook(2, true);
        assertEquals("OFFHOOK 3\r\n", pbx());
        assertEquals("OK\r\n", pbx("DIAL 3 5001 103"));
        assertEquals("CALL 1 T103 5001\r\n", msc());
        msc("RING 1 5001");
        assertEquals("MOBILE 3 RINGING\r\n", pbx());
        msc.answer(anna);
        assertEquals("MOBILE 3 ANSWER\r\n", pbx());
        assertEquals("T1", msc.peer(anna));
        assertEquals(anna, msc.subscriber(0));
        assertEquals(2, exchange.lineOfChannel(0));
        exchange.hook(2, false);
        assertEquals("ANSWER 1\r\nEND 1\r\n", msc());
        assertEquals(0, msc.calls());
        assertEquals(-1, exchange.lineOfChannel(0));

        exchange.hook(2, true);
        pbx("DIAL 3 5002 103");
        msc("TONE 2 ABSENT");
        assertEquals("MOBILE 3 BUSY\r\n", pbx());
        assertEquals(-1, exchange.peer(2));
    }

    @Test
    void subscriberCallsLandline() {
        msc.dial(anna, "107");
        assertEquals("OK\r\n", msc("OUT 1 107").substring("CALL 1 5001 107\r\n".length()));
        assertEquals("INCOMING 1 107 5001\r\n", pbx());
        exchange.hook(6, true);
        pbx("CONNECT 7 T1");
        assertEquals("T1", msc.peer(anna));
        msc.hangUp(anna);
        assertEquals("MOBILE 7 END\r\n", pbx());
        assertEquals(-1, exchange.peer(6));

        msc.dial(anna, "108");
        msc("OUT 2 108");
        pbx();
        msc.hangUp(anna);
        assertEquals("GONE 1\r\n", pbx());
        msc.dial(anna, "108");
        msc("OUT 3 108");
        told.clear();
        pbx("REFUSE 1 BUSY");
        told("5001 BUSY");
    }

    @Test
    void keepsMessages() {
        msc.message(anna, bohdan, "Tea at five?");
        assertEquals("SMS 1 5001 5002\r\n", msc());
        assertEquals("OK\r\n", msc("SEND 1"));
        assertEquals("ERR SMS\r\n", msc("SEND 1"));
        HomeRegister.Sms sms = home.find(bohdan).waiting().getFirst();
        assertEquals(List.of(anna, "Tea at five?", home.find(anna).id()), List.of(sms.from(), sms.text(), sms.sender()));
        msc.message(anna, "7777", "Who is there?");
        assertEquals("ERR NUMBER\r\n", msc("SEND 2").substring("SMS 2 5001 7777\r\n".length()));
    }

    @Test
    void operatorChangesNumbers() {
        assertEquals("OK", home.command("NUM 5001 7000".split(" ")));
        assertEquals("? Taken", home.command("NUM 5002 7000".split(" ")));
        assertNull(home.find("5001"));
        assertEquals("5001", home.issue(HomeRegister.Kind.PAGER).number());
        assertEquals("OK", home.command("BAR 7000".split(" ")));
        assertEquals("BARRED", find("7000"));
        assertTrue(home.command(new String[] {"LIST"}).contains("7000    sim    barred"));
    }
}
