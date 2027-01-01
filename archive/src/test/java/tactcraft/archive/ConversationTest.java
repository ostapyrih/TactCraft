package tactcraft.archive;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tactcraft.archive.ArchivePort.Kind;

class ConversationTest {
    private final List<String> heard = new ArrayList<>();
    private final StringBuilder out = new StringBuilder();
    private boolean carrier, open = true;
    private final Conversation shop = new Conversation("SHOP", new Conversation.Listener() {
        @Override
        public void arrived(Kind way, String caller) { heard.add("+" + way + " " + caller); }

        @Override
        public void line(String text) {
            heard.add(text);
            if (text.equals("bye")) {
                shop.print("Goodbye\n");
                shop.close();
            } else {
                shop.print("You said " + text + "\n");
            }
        }

        @Override
        public void left() { heard.add("-"); }

        @Override
        public int patience() { return 60; }
    });

    private void run(Kind kind, int ticks) {
        for (int i = 0; i < ticks; i++) {
            shop.tick(kind, carrier, open);
            out.append(new String(shop.takeOutput(48), StandardCharsets.ISO_8859_1));
        }
    }

    private void type(String text) { shop.receive(text.getBytes(StandardCharsets.ISO_8859_1), carrier); }

    @Test
    void atACable() {
        run(Kind.COMPUTER, 200);
        assertEquals("", out.toString(), "it speaks when spoken to");
        type("prics\bes\r");
        run(Kind.COMPUTER, 5);
        assertEquals(List.of("+COMPUTER null", "prices"), heard);
        assertEquals("prics\b \bes\r\nYou said prices\r\n", out.toString());
        assertEquals(Kind.COMPUTER, shop.way());
        open = false;
        run(Kind.COMPUTER, 2);
        assertEquals("-", heard.getLast(), "the program is closed");
        assertFalse(shop.isBusy());
        shop.setEcho(false);
        out.setLength(0);
        type("x\r");
        shop.print("\u0416 5\n");
        run(Kind.COMPUTER, 5);
        assertEquals("You said x\r\n? 5\r\n", out.toString());
        type("half");
        run(Kind.NOTHING, 1);
        assertEquals("-", heard.getLast(), "the cable is out");
    }

    @Test
    void onTheTelephone() {
        run(Kind.TELEPHONE, 30);
        assertTrue(out.toString().contains("S0=1\r"), out.toString());
        type("\r\nOK\r\n");
        type("\r\nRING\r\n\r\nCONNECT 2400\r\n");
        assertEquals(List.of(), heard, "a modem is nobody");
        carrier = true;
        run(Kind.TELEPHONE, 40);
        assertEquals(List.of("+TELEPHONE null"), heard);
        type("list\r");
        carrier = false;
        type("\r\nNO CARRIER\r\n");
        run(Kind.TELEPHONE, 5);
        assertEquals(List.of("+TELEPHONE null", "list", "-"), heard, "what the modem says is no line");

        heard.clear();
        out.setLength(0);
        run(Kind.TELEPHONE, 60);
        assertTrue(out.toString().contains("S0=1\r"), "it waits for the next one");
        type("OK\r");
        carrier = true;
        run(Kind.TELEPHONE, 40);
        out.setLength(0);
        type("bye\r");
        boolean dropped = false;
        for (int i = 0; i < 100 && !dropped; i++) {
            run(Kind.TELEPHONE, 1);
            dropped = !shop.isReady();
        }
        assertTrue(dropped && out.toString().endsWith("Goodbye\r\n"), "first the text, then it hangs up");
        assertEquals(List.of("+TELEPHONE null", "bye"), heard, "who closes knows it");
    }

    @Test
    void silentOnesHaveToGo() {
        carrier = true;
        run(Kind.TELEPHONE, 40);
        run(Kind.TELEPHONE, 60 * 20);
        assertEquals("-", heard.getLast());
        run(Kind.TELEPHONE, 30);
        assertFalse(shop.isReady());
    }

    private void say(String who, String text) { shop.receive(Frames.text(who, "ALL", text), false); }

    private List<String> answers() {
        List<String> lines = new ArrayList<>();
        Frames frames = new Frames();
        for (byte b : out.toString().getBytes(StandardCharsets.ISO_8859_1)) {
            byte[] frame = frames.take(b & 0xFF);
            if (frame != null) {
                lines.add(Frames.sender(frame) + ":" + Frames.line(frame));
            }
        }
        return lines;
    }

    @Test
    void onTheAir() {
        run(Kind.RADIO, 20);
        out.setLength(0);
        say("IVAN", "hello all");
        say("IVAN", "shopping today?");
        say("SHOP", "SHOP me");
        assertEquals(List.of(), heard, "others talk there too");
        say("IVAN", "shop, order 5");
        say("OLHA", "SHOP prices");
        say("IVAN", "SHOP");
        run(Kind.RADIO, 20);
        assertEquals(List.of("+RADIO IVAN", "order 5", ""), heard);
        assertEquals(List.of("SHOP:You said order 5", "SHOP:Busy with IVAN. Try again soon.", "SHOP:You said "), answers());
        say("IVAN", "SHOP bye");
        say("OLHA", "SHOP prices");
        assertEquals("OLHA", shop.caller());
    }

    @Test
    void callSigns() {
        assertThrows(IllegalArgumentException.class, () -> new Conversation("TOOLONG", null));
        assertThrows(IllegalArgumentException.class, () -> new Conversation("shop", null));
    }
}
