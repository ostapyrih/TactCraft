package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tactcraft.radio.Antenna;
import tactcraft.radio.Ether;
import tactcraft.radio.Material;
import tactcraft.radio.PacketModem;
import tactcraft.radio.Point;
import tactcraft.radio.Terrain;

/** The network card, also with a real packet driver and real TCP/IP programs. */
class NetworkTest {
    private static final IoPort NET = IoPort.NET_FIRST;
    private static final int DATA = 0x10, GATE_SIZE = 2397;

    // ---- The chip ----

    private static EthernetCard card(int number) {
        EthernetCard card = new EthernetCard(NET);
        card.setAddress(address(number));
        card.setCable(true);
        int[][] setup = {{0, 0x21}, {0x0E, 0x48}, {0x0C, 4}, {0x0D, 0}, {1, 0x26}, {2, 0x40}, {3, 0x26}, {7, 0xFF}, {0x0F, 0x1F},
                {0, 0x61}, {1, 0}, {2, 0}, {3, 0x1B}, {4, 1}, {5, 2}, {6, number}, {7, 0x26}, {0, 0x22}};
        for (int[] write : setup) {
            card.write(write[0], write[1], 0);
        }
        return card;
    }

    private static byte[] address(int number) { return new byte[] {0, 0, 0x1B, 1, 2, (byte) number}; }

    private static byte[] frame(int to, int from, int size) {
        byte[] frame = new byte[size];
        System.arraycopy(to < 0 ? new byte[] {-1, -1, -1, -1, -1, -1} : address(to), 0, frame, 0, 6);
        System.arraycopy(address(from), 0, frame, 6, 6);
        for (int i = 12; i < size; i++) {
            frame[i] = (byte) i;
        }
        return frame;
    }

    private static void remote(EthernetCard card, int command, int address, int count) {
        card.write(8, address & 0xFF, 0);
        card.write(9, address >> 8, 0);
        card.write(0x0A, count & 0xFF, 0);
        card.write(0x0B, count >> 8, 0);
        card.write(0, command, 0);
    }

    private static byte[] read(EthernetCard card, int address, int count) {
        remote(card, 0x0A, address, count);
        byte[] data = new byte[count];
        for (int i = 0; i < count; i++) {
            data[i] = (byte) card.read(DATA, 0);
        }
        return data;
    }

    private static void send(EthernetCard card, byte[] frame) {
        remote(card, 0x12, 0x2000, frame.length);
        for (byte b : frame) {
            card.write(DATA, b & 0xFF, 0);
        }
        card.write(4, 0x20, 0);
        card.write(5, frame.length & 0xFF, 0);
        card.write(6, frame.length >> 8, 0);
        card.write(7, 0xFF, 0);
        card.write(0, 0x26, 0);
    }

    @Test
    void framesGoFromCardToCard() {
        EthernetCard a = card(1), b = card(2);
        assertArrayEquals(address(1), read(a, 0, 6));
        byte[] frame = frame(2, 1, 100);
        send(a, frame);
        assertEquals(4, a.read(0, 0) & 4, "still on the wire");
        a.run(a.nextEvent());
        assertEquals(0, a.read(0, 0) & 4);
        assertEquals(2, a.read(7, 0) & 2);
        assertTrue(a.isInterrupting());
        List<EthernetFrame> sent = a.takeSent(0);
        assertArrayEquals(frame, sent.getFirst().data());
        b.receive(sent, 1000);
        b.run(b.nextEvent());
        assertTrue(b.isInterrupting());
        byte[] header = read(b, 0x2600, 4);
        assertArrayEquals(new byte[] {1, 0x27, 104, 0}, header);
        assertArrayEquals(frame, read(b, 0x2604, 100));
        b.receive(List.of(new EthernetFrame(0, frame(3, 1, 60))), 2000);
        b.run(9999);
        assertEquals(0x26 + 1, current(b), "not for this card");
        b.receive(List.of(new EthernetFrame(0, frame(-1, 1, 60))), 2000);
        b.run(9999);
        assertEquals(0x28, current(b));
    }

    private static int current(EthernetCard card) {
        card.write(0, 0x62, 0);
        int page = card.read(7, 0);
        card.write(0, 0x22, 0);
        return page;
    }

    @Test
    void openCableEndsInCollisions() {
        EthernetCard card = card(1);
        card.setCable(false);
        send(card, frame(2, 1, 100));
        card.run(card.nextEvent());
        assertEquals(8, card.read(7, 0) & 0x0A);
        assertEquals(8, card.read(4, 0) & 9, "aborted");
        assertTrue(card.takeSent(0).isEmpty());
    }

    /** Frames go round the ring; those that find no room are counted, and what is there stays whole. */
    @Test
    void fullMemoryLosesOnlyNewFrames() {
        EthernetCard card = card(1);
        SplittableRandom random = new SplittableRandom(3);
        List<byte[]> kept = new ArrayList<>();
        int page = 0x26, lost = 0;
        for (int round = 0; round < 300; round++) {
            byte[] frame = frame(1, 2, random.nextInt(60, 1515));
            int before = current(card);
            card.receive(List.of(new EthernetFrame(0, frame)), 0);
            card.run(0);
            if (current(card) != before) {
                kept.add(frame);
            } else {
                assertEquals(0x10, card.read(7, 0) & 0x10);
                card.write(7, 0x10, 0);
                lost++;
            }
            if (!kept.isEmpty() && random.nextInt(3) > 0) {
                byte[] header = read(card, page << 8, 4), expected = kept.removeFirst();
                int count = (header[2] & 0xFF) + ((header[3] & 0xFF) << 8);
                assertEquals(expected.length + 4, count);
                assertArrayEquals(expected, read(card, (page << 8) + 4, count - 4));
                page = header[1];
                card.write(3, page == 0x26 ? 0x3F : page - 1, 0);
            }
        }
        assertTrue(lost > 10 && lost < 200, lost + " lost");
    }

    // ---- Whole computers ----

    /** Computers on one cable. What one sends in a tick, the others get in the next. */
    private void exchange(List<Console> cable) {
        for (Console from : cable) {
            List<EthernetFrame> sent = new ArrayList<>(from.machine.takeFrames(port(from, cable)));
            sent.removeIf(f -> loss > 0 && ++frames % loss == 0);
            seen.addAll(sent);
            if (!sent.isEmpty()) {
                cable.stream().filter(c -> c != from).forEach(c -> c.machine.receiveFrames(port(c, cable), sent));
            }
        }
    }

    /** A computer on two cables has its first card on the first one. */
    private IoPort port(Console c, List<Console> cable) {
        return c.machine.networkPorts().get((int) cables.stream().takeWhile(other -> other != cable).filter(other -> other.contains(c)).count());
    }

    private final List<List<Console>> cables = new ArrayList<>();
    /** Those without a card. */
    private final List<Console> alone = new ArrayList<>();
    private Runnable link = () -> { };
    /** For whoever listens to the cable. */
    private final List<EthernetFrame> seen = new ArrayList<>();
    private int loss, frames;  // every so manieth frame gets lost

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            cables.forEach(cable -> cable.forEach(c -> c.run(1)));
            alone.forEach(c -> c.run(1));
            cables.forEach(this::exchange);
            link.run();
        }
    }

    private void await(Console at, String text, int seconds) {
        for (int i = 0; i < seconds * 20 && !at.screen().contains(text); i++) {
            run(1);
        }
        assertTrue(at.screen().contains(text), () -> "\"" + text + "\" did not appear:\n" + String.join("\n-----\n",
                java.util.stream.Stream.concat(cables.stream().flatMap(List::stream), alone.stream()).map(Console::screen).toList()));
    }

    /** Types slowly enough for programs that do other things, too. */
    private void type(Console c, String text) {
        for (char key : text.toCharArray()) {
            c.type(String.valueOf(key));
            run(2);
        }
    }

    private static Console computer(int number, MemoryDisk[] disks) throws Exception { return computer(number, disks, NET, config()); }

    private static Console computer(int number, MemoryDisk[] disks, IoPort port, Machine.Config config) throws Exception {
        Console c = new Console(new Machine(config));
        c.machine.setNetworkAddress(port, address(number));
        c.machine.setNetworkCable(port, true);
        c.machine.insertFloppy(0, disk("freedos.image", ""));
        c.machine.insertFloppy(1, disks[number] = disk("software", "net.img"));
        c.await("Press any key", 60);
        c.press(1);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
        c.type("net " + number + "\r");
        c.await("FTPSRV_PASSWORD", 60);
        c.type("cls\r");
        c.run(5);
        return c;
    }

    private static Machine.Config config() {
        return new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(FloppyType.F360K, FloppyType.F360K), List.of(),
                List.of(IoPort.COM1, NET), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15));
    }

    private static MemoryDisk disk(String property, String name) throws Exception {
        return new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty(property), name)), false);
    }

    /** One computer shows its pages, another one looks at them, also when every seventh frame gets lost. */
    @Test
    void pagesOfTheWeb() throws Exception {
        MemoryDisk[] disks = new MemoryDisk[3];
        Console server = computer(1, disks), client = computer(2, disks);
        cables.add(new ArrayList<>(List.of(server, client)));
        type(server, "websrv b:\\\r");
        await(server, "MOZAIKA 192.168.1.1", 20);
        type(client, "mozaika 192.168.1.1\r");
        await(client, "What I sell", 60);
        assertTrue(client.screen().contains("Mozaika - My first page"), client.screen());
        assertTrue(client.screen().contains("a tag like <P>"), client.screen());
        assertTrue(!client.screen().contains("comment"), client.screen());
        client.press(0x1C);  // the first link, a text file
        await(client, "Network for DOS", 60);
        client.press(0x0E);
        await(client, "What I sell", 60);
        type(client, "g192.168.1.1/nothing.htm\r");
        await(client, "There is no such page", 60);
        type(client, "g192.168.1.9\r");
        await(client, "does not answer", 60);
        type(client, " ");
        await(client, "There is no such page", 10);

        loss = 7;
        type(client, "g192.168.1.1/copying.doc\r");
        await(client, "Save as: copying.doc", 60);
        type(client, "\b".repeat(11) + "c.doc\r");
        await(client, "Saved.", 120);
        loss = 0;
        type(client, " ");
        client.press(1);
        await(client, "B:\\>", 20);
        String floppy = new String(disks[2].image(), java.nio.charset.StandardCharsets.ISO_8859_1);
        int original = floppy.indexOf("GNU GENERAL PUBLIC LICENSE");
        String text = floppy.substring(original, original + 12000);
        assertTrue(floppy.indexOf(text, original + 1) > 0, "the copy is not the same");
        server.press(1);
        await(server, "B:\\>", 20);
    }

    /** Networks 1, 2 and 3 with a router between each: an XT and a 286. */
    @Test
    void routersJoinNetworks() throws Exception {
        MemoryDisk[] disks = new MemoryDisk[5];
        List<Console> all = IntStream.rangeClosed(1, 4).parallel().mapToObj(i -> {
            boolean wide = i == 3;
            List<IoPort> ports = i == 1 || i == 4 ? List.of(NET) : wide ? List.of(IoPort.NET_FIRST_16, IoPort.NET_SECOND_16) : List.of(NET, IoPort.NET_SECOND);
            try {
                Console c = computer(i, disks, ports.getFirst(), new Machine.Config(wide ? Processor.I80286 : Processor.I8086, wide ? Machine.AT_SPEED : Machine.XT_SPEED,
                        640, VideoCard.CGA, List.of(FloppyType.F360K, FloppyType.F360K), List.of(), ports, new byte[128],
                        () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15)));
                if (ports.size() > 1) {
                    c.machine.setNetworkAddress(ports.get(1), address(i + 10));
                    c.machine.setNetworkCable(ports.get(1), true);
                }
                return c;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).toList();
        Console first = all.get(0), xt = all.get(1), at = all.get(2), last = all.get(3);
        cables.add(new ArrayList<>(List.of(first, xt)));
        cables.add(new ArrayList<>(List.of(xt, at)));
        cables.add(new ArrayList<>(List.of(at, last)));
        type(first, "net 5 gate 9\r");
        type(last, "net 3.7\r");
        await(first, "GATEWAY 192.168.1.9", 20);
        await(last, "GATEWAY 192.168.3.1", 20);
        type(first, "cls\rnet test 3.7\r");
        await(first, "Router:   DOES NOT ANSWER", 30);

        type(xt, "cls\rroute 1.9 2.1\r");
        await(xt, "This computer is a router now: 192.168.1.9 and 192.168.2.1", 30);
        type(first, "cls\rnet test 3.7\r");
        await(first, "the router 192.168.1.9 KNOWS NO WAY", 30);
        xt.press(1);
        await(xt, "Stopped", 10);
        type(xt, "cls\rroute 1.9 2.1 3=2.2\r");
        await(xt, "This computer is a router now", 30);
        type(at, "cls\rroute 2.2 3.1 * 2.1\r");
        await(at, "This computer is a router now: 192.168.2.2 and 192.168.3.1", 30);
        type(first, "cls\rnet test 3.7\r");
        await(first, "192.168.2.2 CANNOT FIND that computer", 40);

        type(last, "cls\rwebsrv b:\\\r");
        await(last, "MOZAIKA 192.168.3.7", 20);
        type(first, "cls\rnet test 3.7\r");
        await(first, "Everything works", 30);
        type(first, "mozaika 3.7\r");
        await(first, "What I sell", 60);
        first.press(1);
        run(20);
        type(first, "cls\rnet test\r");
        await(first, "Router:   192.168.1.9 answers", 30);
        first.machine.setNetworkCable(NET, false);
        type(first, "cls\rnet test 3.7\r");
        await(first, "BROKEN", 30);

        // The same as last time
        at.press(1);
        await(at, "Stopped", 10);
        type(at, "cls\rroute\r");
        await(at, "This computer is a router now: 192.168.2.2 and 192.168.3.1", 30);
    }

    /** A whole file of networks with masks, the most exact one of them, and the way through the routers. */
    @Test
    void cityOfNetworks() throws Exception {
        MemoryDisk[] disks = new MemoryDisk[5];
        List<IoPort> two = List.of(NET, IoPort.NET_SECOND);
        List<Console> all = IntStream.rangeClosed(1, 4).parallel().mapToObj(i -> {
            List<IoPort> ports = i == 1 || i == 4 ? List.of(NET) : two;
            try {
                Console c = computer(i, disks, NET, new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(FloppyType.F360K, FloppyType.F360K),
                        List.of(), ports, new byte[128], () -> LocalDateTime.of(1993, 12, 24, 10, 30, 15)));
                if (ports.size() > 1) {
                    c.machine.setNetworkAddress(IoPort.NET_SECOND, address(i + 10));
                    c.machine.setNetworkCable(IoPort.NET_SECOND, true);
                }
                return c;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).toList();
        Console first = all.get(0), near = all.get(1), far = all.get(2), last = all.get(3);
        cables.add(new ArrayList<>(List.of(first, near)));
        cables.add(new ArrayList<>(List.of(near, far)));
        cables.add(new ArrayList<>(List.of(far, last)));

        int place = new String(disks[2].image(), java.nio.charset.StandardCharsets.ISO_8859_1).indexOf("GNU GENERAL PUBLIC LICENSE") / 512 * 512;
        // 256 networks. The wide ones come first and lead nowhere, so only the most exact line is right
        StringBuilder city = new StringBuilder("; The city\r\n10.1.0.1/16   ; homes\r\n10.2.0.1/24   # between the routers\r\n\r\n"
                + "*            10.2.0.77\r\n10.0.0.0/8   10.2.0.88\r\n10.3.0.0/16  10.2.0.2  ; a whole city\r\n");
        for (int i = 0; i < 253; i++) {
            city.append("172.16.").append(i).append(".0/24 10.2.0.99\r\n");
        }
        put(disks[2], place, city.toString());
        type(near, "route check b:copying.doc\r");
        await(near, "Any key shows more", 30);
        assertTrue(near.screen().contains("10.3.0.0/16         behind 10.2.0.2") == false && near.screen().contains("10.2.0.0/24         here, as 10.2.0.1"), near.screen());
        near.press(1);
        await(near, "256 other networks. Everything is right", 20);
        type(near, "cls\rroute load copying.doc\r");
        await(near, "This computer is a router now: 10.1.0.1 and 10.2.0.1", 60);
        type(far, "cls\rroute 10.2.0.2/24 10.3.7.1/24 * 10.2.0.1\r");
        await(far, "This computer is a router now: 10.2.0.2 and 10.3.7.1", 60);
        type(first, "cls\rnet 10.1.200.5/16 gate 10.1.0.1\r");
        await(first, "NETMASK 255.255.0.0", 30);
        type(last, "cls\rnet 10.3.7.5\r");
        await(last, "GATEWAY 10.3.7.1", 30);
        run(40);
        type(last, "cls\rwebsrv b:\\\r");
        await(last, "MOZAIKA 10.3.7.5", 20);

        type(first, "cls\rtracert 10.3.7.5\r");
        await(first, "That is the computer", 60);
        String way = first.screen();
        assertTrue(way.contains(" 1  10.1.0.1 ") && way.contains(" 2  10.2.0.2 ") && way.contains(" 3  10.3.7.5 "), way);
        type(first, "cls\rmozaika 10.3.7.5\r");
        await(first, "What I sell", 60);
        first.press(1);
        run(20);
        type(first, "cls\rtracert 10.9.1.1\r");  // 10.0.0.0/8 leads to a router that is not there
        await(first, "CANNOT FIND", 60);
        type(far, "t");
        await(far, "10.3.7.0/24         here, as 10.3.7.1", 20);
        await(far, "behind 10.2.0.1", 20);
        // All lines of a large table pass by while it works
        type(near, "t");
        await(near, "T shows more", 30);
        near.press(1);
        await(near, "Stopped", 20);
        type(near, "cls\rroute way 10.3.99.1\r");
        await(near, "10.3.0.0/16         behind 10.2.0.2", 30);
        type(near, "cls\rroute\r");
        await(near, "This computer is a router now: 10.1.0.1 and 10.2.0.1", 60);
        near.press(1);
        await(near, "Stopped", 20);

        // Mistakes say where they are, and the old table stays
        put(disks[2], place, "1.1\r\n2.1\r\n3 2.9\r\n3 1.9\r\n");
        type(near, "cls\rroute load copying.doc\r");
        await(near, "Line 4: this network is there twice", 30);
        put(disks[2], place, "1.1\r\n2.1\r\n\r\n10.3.0.0/16 5.9\r\n");
        type(near, "cls\rroute load copying.doc\r");
        await(near, "Line 4: the next router has to be in one", 30);
        put(disks[2], place, "1.1\r\n2.1\r\n10.3.0.0 2.9\r\n");
        type(near, "cls\rroute load copying.doc\r");
        await(near, "Line 3: the network needs its mask", 30);
        type(near, "cls\rroute way 10.3.99.1\r");
        await(near, "10.3.0.0/16         behind 10.2.0.2", 30);
    }

    /** Writes over a long text on the Network floppy: then there is no need to make a file. */
    private static void put(MemoryDisk floppy, int start, String text) {
        byte[] image = floppy.image();
        Arrays.fill(image, start, start + 12_883, (byte) ' ');
        System.arraycopy(text.getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, image, start, text.length());
    }

    /** Two computers with the same number, and CHAT with a short address. */
    @Test
    void doubleAddressesAreFound() throws Exception {
        MemoryDisk[] disks = new MemoryDisk[3];
        build(2, 0, disks);
        Console a = cables.getFirst().get(0), b = cables.getFirst().get(1);
        type(a, "chat\r");
        await(a, "Waiting for a call", 10);
        type(b, "cls\rchat 1\r");
        run(200);
        type(b, "Hello from two\r");
        await(a, "Hello from two", 20);
        type(b, "still there\r");
        await(a, "still there", 20);
        Console c = computer(1, disks);
        cables.getFirst().set(1, c);
        type(c, "net 1\r");
        await(c, "ANOTHER COMPUTER HAS THIS ADDRESS", 20);
        type(c, "cls\rnet auto\r");
        await(c, "No server gives out addresses here", 60);
        type(c, "cls\rnet 300\r");
        await(c, "from 1 to 254", 10);
    }

    /** An 8086 with an NE1000, and a 286 and a 386 with an NE2000, on one cable. */
    @Test
    void wideCardsTalkToNarrowOnes() throws Exception {
        MemoryDisk[] disks = new MemoryDisk[4];
        List<Processor> processors = List.of(Processor.I8086, Processor.I80286, Processor.I80386);
        List<Console> all = IntStream.rangeClosed(1, 3).parallel().mapToObj(i -> {
            Processor processor = processors.get(i - 1);
            IoPort port = i == 1 ? NET : IoPort.NET_FIRST_16;
            try {
                return computer(i, disks, port, new Machine.Config(processor, i == 1 ? Machine.XT_SPEED : Machine.AT_SPEED, 640, VideoCard.CGA,
                        List.of(FloppyType.F360K, FloppyType.F360K), List.of(), List.of(port), new byte[128],
                        () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15)));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).toList();
        cables.add(new ArrayList<>(all));
        for (int i = 1; i <= 3; i++) {  // each driver has read the address of its own card
            type(all.get(i - 1), "cls\rnet test\r");
            await(all.get(i - 1), "00:00:1B:01:02:0" + i, 20);
            type(all.get(i - 1), "cls\r");
        }
        type(all.get(0), "share\r");
        await(all.get(0), "to end the server", 60);
        for (Console client : all.subList(1, 3)) {
            type(client, "ping 192.168.1.1\r");
            await(client, "Replies received: 4", 30);
        }
        type(all.get(1), "cls\r");
        fetch(all.get(1), "copying.doc", 30);
        assertTrue(all.get(1).screen().contains("12,883"), all.get(1).screen());
    }

    /** The first computers go on the first cable, the others on the second. */
    private void build(int first, int second, MemoryDisk[] disks) {
        List<Console> all = IntStream.rangeClosed(1, first + second).parallel().mapToObj(i -> {
            try {
                return computer(i, disks);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).toList();
        cables.add(new ArrayList<>(all.subList(0, first)));
        cables.add(new ArrayList<>(all.subList(first, first + second)));
    }

    /** Logs in and fetches a program. Returns whether it arrived whole. */
    private void fetch(Console client, String file, int seconds) {
        run(40);  // the copy needs their room
        type(client, "ftp 192.168.1.1\r");
        await(client, "Userid", seconds);
        type(client, "guest\r");
        await(client, "Password", seconds);
        type(client, "guest\r");
        await(client, "logged in", seconds);
        await(client, "-->", seconds);
        run(40);
        type(client, "cd drive_b\r");
        await(client, "250", seconds);
        type(client, "get " + file + " copy.bin\r");
        await(client, "226 Transfer complete", seconds * 4);
        await(client, "bytes", seconds);
        type(client, "quit\r");
        await(client, "B:\\>", seconds);
        type(client, "cls\r");
        type(client, "dir copy.bin\r");
        await(client, "file(s)", 10);
    }

    @Test
    void computersShareFilesAndTalk() throws Exception {
        MemoryDisk[] disks = new MemoryDisk[3];
        build(2, 0, disks);
        Console server = cables.getFirst().get(0), client = cables.getFirst().get(1);
        type(server, "share\r");
        await(server, "to end the server", 60);
        type(client, "ping 192.168.1.1\r");
        await(client, "Replies received: 4", 30);
        type(client, "cls\r");
        fetch(client, "copying.doc", 30);
        assertTrue(client.screen().contains("12,883"), client.screen());

        // A computer that sleeps and wakes goes on with the same connection
        ByteArrayOutputStream state = new ByteArrayOutputStream();
        server.machine.save(state);
        Machine woken = new Machine(config());
        woken.load(new ByteArrayInputStream(state.toByteArray()));
        woken.setNetworkAddress(NET, address(1));
        woken.setNetworkCable(NET, true);
        cables.getFirst().set(0, new Console(woken));
        type(client, "cls\rping 192.168.1.1\r");
        await(client, "Replies received: 4", 30);

        type(client, "cls\rchat\r");
        await(client, "Waiting for a call", 10);
        Console other = cables.getFirst().getFirst();
        other.machine.insertFloppy(0, disk("freedos.image", ""));
        other.machine.insertFloppy(1, disks[1]);
        other.machine.key(0x38);
        other.press(0x2D);
        other.machine.key(0xB8);
        await(other, "shut down or another key", 10);
        other.machine.key(0x38);
        other.press(0x2D);
        other.machine.key(0xB8);
        await(other, "B:\\>", 60);
        type(other, "cls\rchat 2\r");
        run(200);
        type(other, "Hello from one\r");
        await(client, "Hello from one", 20);
        type(client, "Hello yourself\r");
        await(other, "Hello yourself", 20);
    }

    /** The ender archive on the cable: its programs with FTP.EXE, while every ninth frame gets lost. */
    @Test
    void theArchiveIsOnTheNetwork(@org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        MemoryDisk[] disks = new MemoryDisk[3];
        Console a = computer(1, disks), b = computer(2, disks);
        cables.add(new ArrayList<>(List.of(a, b)));
        tactcraft.archive.Library library = new tactcraft.archive.Library(directory, 4_000_000);
        byte[] code = new byte[30_000];
        new java.util.Random(1).nextBytes(code);
        library.publish("SNAKE", "Eats apples", "Ivan", "XT, CGA", 1, Map.of("SNAKE.COM", code, "SNAKE.TXT", "How to play".getBytes()), "secret");
        tactcraft.archive.IpHost host = new tactcraft.archive.IpHost(new byte[] {2, 0, 0, 0, 0, 1}, 0);
        tactcraft.archive.FtpServer server = new tactcraft.archive.FtpServer(host, library, null);
        int[] count = new int[1];
        link = () -> {
            seen.forEach(frame -> host.receive(frame.data()));
            seen.clear();
            host.tick();
            server.tick();
            List<EthernetFrame> frames = host.takeFrames().stream().filter(f -> loss == 0 || ++count[0] % loss != 0).map(f -> new EthernetFrame(0, f)).toList();
            a.machine.receiveFrames(NET, frames);
            b.machine.receiveFrames(NET, frames);
        };
        run(60);
        assertEquals(250, host.number());
        type(a, "ping 192.168.1.250\r");
        await(a, "Replies received: 4", 30);
        for (Console c : List.of(a, b)) {
            type(c, "cls\rftp 192.168.1.250\r");
            await(c, "Userid", 30);
            type(c, "guest\r");
            await(c, "Password", 30);
            type(c, "guest\r");
            await(c, "logged in", 30);
        }
        assertEquals(2, server.callers());
        type(a, "dir\r");
        await(a, "SNAKE", 30);
        await(a, "226", 30);
        loss = 9;
        type(a, "cd snake\r");
        await(a, "You are in /SNAKE", 60);
        type(a, "get snake.com\r");
        await(a, "30000 bytes", 120);
        loss = 0;
        type(b, "get list.txt con\r");
        await(b, "SNAKE    Ivan: Eats apples (XT, CGA)", 60);
        type(b, "xfermode port\r");
        type(b, "cd snake\r");
        await(b, "You are in /SNAKE", 30);
        type(b, "get snake.txt\r");
        await(b, "11 bytes", 60);
        for (Console c : List.of(a, b)) {
            type(c, "quit\r");
            await(c, "B:\\>", 30);
        }
        run(40);
        assertEquals(0, server.callers());
        String floppy = new String(disks[1].image(), java.nio.charset.StandardCharsets.ISO_8859_1);
        assertTrue(floppy.contains(new String(code, 0, 512, java.nio.charset.StandardCharsets.ISO_8859_1)), "another file");
    }

    @Test
    void repoFindsTheArchiveOnTheNetwork(@org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        MemoryDisk[] disks = new MemoryDisk[2];
        Console a = computer(1, disks);
        cables.add(new ArrayList<>(List.of(a)));
        var web = new tactcraft.archive.FakeGitHub();
        byte[] code = new byte[20_000];
        new java.util.Random(1).nextBytes(code);
        web.push("Olena/cave", "First", "dist/CAVE.COM", code);
        web.push("Olena/cave", "Second", "tactcraft.json", "{\"name\":\"CAVE\",\"title\":\"Dark\",\"version\":\"1\",\"folder\":\"dist\",\"files\":[\"CAVE.COM\"]}".getBytes());
        try (var catalog = new tactcraft.archive.Catalog(directory, web, System::currentTimeMillis,
                new tactcraft.archive.Catalog.Settings("tactcraft-software", List.of(), List.of(), 8_000_000, 8_000_000))) {
            var game = new tactcraft.archive.GitHub(web, directory.resolve("key.json"), System::currentTimeMillis, ms -> { });
            var host = new tactcraft.archive.IpHost(new byte[] {2, 0, 0, 0, 0, 1}, 0);
            var server = new tactcraft.archive.RepoServer(host, new tactcraft.archive.Library(directory.resolve("library"), 4_000_000), catalog.shelf("net"), web.yes(game, new ArrayList<>()));
            int[] count = new int[1];
            link = () -> {
                seen.forEach(frame -> host.receive(frame.data()));
                seen.clear();
                host.tick();
                server.tick();
                java.util.concurrent.locks.LockSupport.parkNanos(200_000);  // the other threads
                a.machine.receiveFrames(NET, host.takeFrames().stream().filter(f -> loss == 0 || ++count[0] % loss != 0).map(f -> new EthernetFrame(0, f)).toList());
            };
            type(a, "copy tcp.cfg a:\\\r");
            await(a, "=>>", 30);
            run(60);
            type(a, "set mtcpcfg=a:\\tcp.cfg\r");
            run(100);
            a.machine.insertFloppy(1, disk("software", "dev.img"));
            type(a, "md c\r");
            run(60);
            type(a, "cd c\r");
            await(a, "B:\\C>", 30);
            type(a, "cls\r");
            loss = 9;
            type(a, "..\\repo get Olena/cave\r");
            await(a, "newest version of Olena/cave", 120);
            loss = 0;
            type(a, "cls\rdir\r");
            await(a, "20,000", 30);
            type(a, "cls\r..\\repo commit x\r");
            await(a, "Nothing has changed", 30);
            type(a, "echo x>x.txt\r..\\repo login\r");
            await(a, "Your name", 30);
            type(a, "Ivan\r");
            await(a, "Hello, Ivan", 30);
            type(a, "cls\r..\\repo commit x\r");
            await(a, "not yours", 30);
            assertFalse(web.files("Olena/cave").containsKey("dist/X.TXT"));
            // Nobody there
            type(a, "cls\rset archive=77\r..\\repo\r");
            await(a, "B:\\C>", 5);
            run(400);
            assertTrue(a.screen().strip().endsWith("B:\\C>"), a.screen());
            run(100);
            assertEquals(0, server.callers());
        }
    }

    @Test
    void gatesJoinNetworksOverACable() throws Exception {
        build(2, 2, new MemoryDisk[5]);
        Console a = cables.get(0).get(1), b = cables.get(1).get(1);
        link = () -> {
            var fromA = a.machine.takeSerial(IoPort.COM1).stream().map(SerialEvent::crossed).toList();
            b.machine.receiveSerial(IoPort.COM1, fromA);
            a.machine.receiveSerial(IoPort.COM1, b.machine.takeSerial(IoPort.COM1).stream().map(SerialEvent::crossed).toList());
        };
        useGates(a, b, 60);
    }

    @Test
    void gatesJoinNetworksByRadio() throws Exception {
        build(2, 2, new MemoryDisk[5]);
        Console[] gates = {cables.get(0).get(1), cables.get(1).get(1)};
        link = radio(9600, gates);
        useGates(gates[0], gates[1], 120);
    }

    /** Radio modems at COM1 of these computers, near enough to hear each other. */
    static Runnable radio(int baud, Console... gates) {
        Terrain sea = new Terrain() {
            @Override public double surface(int x, int z) { return 63; }
            @Override public Material material(int x, int y, int z) { return y < 63 ? Material.STONE : Material.AIR; }
        };
        Ether ether = new Ether(sea, 10, 10, 1);
        SplittableRandom random = new SplittableRandom(5);
        PacketModem[] modems = new PacketModem[gates.length];
        for (int i = 0; i < gates.length; i++) {
            modems[i] = new PacketModem(ether, ether.addSite(new Point(i * 400, 74, 0)), Antenna.whip(2, 145), 5,
                    new PacketModem.Settings(145.2, baud, "GATE" + i, false), false, random.split());
        }
        long[] time = new long[1];
        for (Console gate : gates) {
            gate.machine.receiveSerial(IoPort.COM1, List.of(SerialEvent.lines(0, SerialEvent.DSR | SerialEvent.CTS)));
        }
        return () -> {
            for (int i = 0; i < gates.length; i++) {
                byte[] sent = new byte[1024];
                int count = 0;
                for (SerialEvent event : gates[i].machine.takeSerial(IoPort.COM1)) {
                    if (event.kind() == SerialEvent.Kind.DATA) {
                        sent[count++] = (byte) event.value();
                    }
                }
                modems[i].receive(Arrays.copyOf(sent, count));
            }
            for (int step = 0; step < 5; step++) {
                ether.advance(time[0] += PacketModem.STEP);
                for (PacketModem modem : modems) {
                    modem.run();
                }
            }
            for (int i = 0; i < gates.length; i++) {
                List<SerialEvent> heard = new ArrayList<>();
                for (byte b : modems[i].takeOutput()) {
                    heard.add(SerialEvent.data(0, b & 0xFF, 12, SerialEvent.FORMAT_8N1));
                }
                gates[i].machine.receiveSerial(IoPort.COM1, heard);
            }
        };
    }

    /** A computer without a network card: a palmtop, or an XT. */
    private Console cardless(MemoryDisk network) throws Exception {
        Console c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(FloppyType.F360K, FloppyType.F360K), List.of(),
                List.of(IoPort.COM1), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, disk("freedos.image", ""));
        c.machine.insertFloppy(1, network);
        c.await("Press any key", 60);
        c.press(1);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
        alone.add(c);
        return c;
    }

    @Test
    void computersWithoutACardJoinByRadio() throws Exception {
        build(2, 0, new MemoryDisk[5]);
        Console server = cables.getFirst().getFirst(), gate = cables.getFirst().get(1);
        Console first = cardless(disk("software", "net.img"));
        first.run(37);
        Console second = cardless(disk("software", "net.img"));
        link = radio(9600, gate, first, second);
        type(gate, "gate\r");
        await(gate, "Frames sent", 10);
        type(server, "websrv b:\\\r");
        await(server, "MOZAIKA 192.168.1.1", 20);
        type(first, "net 12\r");
        await(first, "A GATE answers", 30);
        await(first, "FTPSRV_PASSWORD", 60);
        type(second, "net 13\r");
        await(second, "FTPSRV_PASSWORD", 60);
        type(first, "cls\rnet test 1\r");
        await(first, "Everything works", 60);
        type(first, "cls\rping -timeout 9 192.168.1.1\r");
        await(first, "Replies received: 4", 60);
        type(first, "cls\rmozaika 192.168.1.1\r");
        await(first, "What I sell", 60);
        type(second, "cls\rmozaika 192.168.1.1\r");
        await(second, "What I sell", 60);
        // The address of another one is noticed by radio, too
        second.press(1);
        run(20);
        type(second, "cls\rnet 12\r");
        await(second, "ANOTHER COMPUTER HAS THIS ADDRESS", 60);
        type(second, "cls\rnetcom stop\r");
        await(second, "The port is free again", 20);
        type(second, "cls\rnetcom stop\r");
        await(second, "NETCOM is not running", 20);
        type(second, "cls\rnetcom 1 9\r");
        await(second, "No GATE answers", 30);
        assertTrue(second.screen().contains("Radio modem at COM1"), second.screen());
    }

    /** Two without cards and without any gate: by radio NET does it alone, a cable wants to be told about. */
    @Test
    void twoWithoutACardHearEachOther() throws Exception {
        for (boolean radio : new boolean[] {true, false}) {
            alone.clear();
            Console a = cardless(disk("software", "net.img"));
            a.run(37);
            Console b = cardless(disk("software", "net.img"));
            link = radio ? radio(9600, a, b) : () -> {
                var out = a.machine.takeSerial(IoPort.COM1).stream().map(SerialEvent::crossed).toList();
                a.machine.receiveSerial(IoPort.COM1, b.machine.takeSerial(IoPort.COM1).stream().map(SerialEvent::crossed).toList());
                b.machine.receiveSerial(IoPort.COM1, out);
            };
            for (Console c : List.of(a, b)) {
                if (!radio) {
                    type(c, "netcom 1\r");
                    await(c, "Cable at COM1", 30);
                }
                type(c, c == a ? "net 1\r" : "net 2\r");
                await(c, "FTPSRV_PASSWORD", 60);
            }
            type(a, "cls\rwebsrv b:\\\r");
            await(a, "MOZAIKA 192.168.1.1", 20);
            type(b, "cls\rmozaika 192.168.1.1\r");
            await(b, "What I sell", 60);
        }
    }

    /** Its only port also belongs to DRVLINK, for which Vikna looks now and then. */
    @Test
    void palmtopStartsTheNetworkFromVikna(@org.junit.jupiter.api.io.TempDir Path folder) throws Exception {
        build(2, 0, new MemoryDisk[5]);
        Console server = cables.getFirst().getFirst(), gate = cables.getFirst().get(1);
        Path image = folder.resolve("net.img");
        Files.write(image, PocketViknaTest.installed(folder));
        try (FileDisk disk = new FileDisk(DiskGeometry.PALMTOP_2MB, image)) {
            Console c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(FloppyType.F720K),
                    List.of(disk), List.of(IoPort.COM1), new byte[128], () -> LocalDateTime.of(1993, 5, 14, 12, 28, 0))));
            c.machine.setBattery(new BatteryGauge(87, false, false, 110));
            alone.add(c);
            look(c, "Phone book", 120);
            run(20);
            toDos(c);
            c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F720K.geometry(),
                    Files.readAllBytes(Path.of(System.getProperty("software"), "net_720.img")), true));
            type(c, "cls\ra:\rinstall\r");
            await(c, "Ready. Take out this floppy", 120);
            type(c, "c:\rcls\rvikna\r");
            look(c, "Phone book", 30);
            menu(c);
            look(c, "no network card", 10);
            c.press(1);
            link = radio(9600, gate, c);
            type(gate, "gate\r");
            await(gate, "Frames sent", 10);
            type(server, "websrv b:\\\r");
            await(server, "MOZAIKA 192.168.1.1", 20);
            run(20);
            menu(c);
            look(c, "Number of this", 10);
            type(c, "12\r");
            run(600);
            look(c, "Phone book", 60);
            run(200);  // it looks at the drives
            toDos(c);
            type(c, "cls\rnet test 1\r");
            await(c, "Everything works", 60);
            type(c, "cls\rdir d:\r");
            await(c, "(F)ail", 20);
            run(20);  // DOS forgets what was typed before it asks
            type(c, "f");
            await(c, "File not found", 20);
            run(40);
            type(c, "cls\rmozaika 192.168.1.1\r");
            await(c, "What I sell", 60);
        }
    }

    private void menu(Console c) {
        c.machine.key(0x38);
        c.press(0x31);  // Alt+N
        c.machine.key(0x38 | 0x80);
        look(c, "Start network", 10);
        c.press(0x1C);
    }

    private void toDos(Console c) {
        c.machine.key(0x38);
        c.press(0x2D);
        c.machine.key(0x38 | 0x80);
        look(c, "Go to DOS?", 10);
        type(c, "y");
        await(c, ">", 20);
    }

    private void look(Console c, String text, int seconds) {
        for (int i = 0; i < seconds * 5 && !PocketViknaTest.text(c.machine).contains(text); i++) {
            run(4);
        }
        assertTrue(PocketViknaTest.text(c.machine).contains(text), () -> "no \"" + text + "\":\n" + PocketViknaTest.text(c.machine) + c.screen());
    }

    @Test
    void aCableToAGateIsANetworkCard() throws Exception {
        build(2, 0, new MemoryDisk[5]);
        Console server = cables.getFirst().getFirst(), gate = cables.getFirst().get(1), c = cardless(disk("software", "net.img"));
        type(c, "net 12\r");
        await(c, "There is no network card, and no radio modem", 30);
        link = () -> {
            var out = c.machine.takeSerial(IoPort.COM1).stream().map(SerialEvent::crossed).toList();
            c.machine.receiveSerial(IoPort.COM1, gate.machine.takeSerial(IoPort.COM1).stream().map(SerialEvent::crossed).toList());
            gate.machine.receiveSerial(IoPort.COM1, out);
        };
        type(gate, "gate\r");
        await(gate, "Frames sent", 10);
        type(server, "share\r");
        await(server, "to end the server", 60);
        type(c, "cls\rnet 12\r");
        await(c, "Cable at COM1. A GATE answers", 30);
        await(c, "FTPSRV_PASSWORD", 60);
        type(c, "cls\r");
        fetch(c, "gate.com", 60);
        assertTrue(c.screen().contains(String.format(java.util.Locale.US, "%,d", GATE_SIZE)), c.screen());
    }

    private void useGates(Console a, Console b, int patience) {
        type(a, "gate 1 7\r");
        type(b, "gate 1 7\r");
        Console server = cables.get(0).getFirst(), client = cables.get(1).getFirst();
        type(server, "share\r");
        await(server, "to end the server", 60);
        type(client, "ping -timeout 9 192.168.1.1\r");
        await(client, "Replies received: 4", 60);
        type(client, "cls\r");
        fetch(client, "gate.com", patience);
        assertTrue(client.screen().contains(String.format(java.util.Locale.US, "%,d", GATE_SIZE)), client.screen());
        a.press(1);
        await(a, "Stopped", 5);
    }
}
