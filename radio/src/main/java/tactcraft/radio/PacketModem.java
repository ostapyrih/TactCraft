package tactcraft.radio;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;
import java.util.random.RandomGenerator;

/**
 * A packet radio modem (TNC) with a built-in set for the two-metre band. The computer talks to it in text commands
 * or, in KISS mode, in whole AX.25 frames. It waits for a free channel like the real ones: p-persistent CSMA.
 * Belongs to the thread of its {@link Ether}.
 */
public final class PacketModem {
    /**
     * What it remembers without power.
     *
     * @param baud speed on the air, 1200 or 9600
     */
    public record Settings(double mhz, int baud, String call, boolean monitor) {
        public static final Settings DEFAULT = new Settings(144.8, 1200, "NOCALL", false);
        public static final double LOWEST = 144, HIGHEST = 146;

        public Settings {
            if (!(mhz >= LOWEST && mhz <= HIGHEST) || baud != 1200 && baud != 9600 || !Ax25.isCall(call)) {
                throw new IllegalArgumentException(mhz + " MHz, " + baud + " baud, " + call);
            }
        }

        Mode mode() { return baud == 1200 ? Mode.AFSK_1200 : Mode.FSK_9600; }
    }

    public enum Activity { IDLE, RECEIVING, TRANSMITTING }

    /** How often {@link #run} wants to be called, microseconds. */
    public static final long STEP = 10_000;
    /** Flags at the start, while transmitter and receiver settle. */
    private static final long TX_DELAY = 300_000;
    /** Between two draws for a free channel. */
    private static final long SLOT = 100_000;
    private static final double PERSISTENCE = 0.25;
    /** A carrier weaker than this against the noise goes unnoticed. */
    private static final double DETECT_DB = 3;
    private static final int MEMORY = 16 * 1024;
    private static final int LONGEST_FRAME = 340, SHORTEST_FRAME = 16, LONGEST_LINE = 200;
    /** Two flags and the checksum. */
    private static final int OVERHEAD = 4;
    private static final int FEND = 0xC0, FESC = 0xDB, TFEND = 0xDC, TFESC = 0xDD;
    private static final String PROMPT = "cmd:";
    private static final String[] COMMANDS =
            {"BAUD", "CONVERSE", "DISPLAY", "FREQUENCY", "HELP", "KISS", "MYCALL", "MONITOR", "RESTART"};

    private enum Talk { COMMAND, CONVERSE, KISS }

    private final Ether ether;
    private final Site site;
    private final double watts;
    private final RandomGenerator random;
    private Settings settings;
    private Antenna antenna;
    private Receiver receiver;
    private boolean removed;

    private Talk talk = Talk.COMMAND;
    private boolean kissNext;
    private final StringBuilder line = new StringBuilder();
    private final ByteArrayOutputStream frame = new ByteArrayOutputStream();
    private boolean escaped;
    private final ByteArrayOutputStream toComputer = new ByteArrayOutputStream();

    private final ArrayDeque<byte[]> queue = new ArrayDeque<>();
    private int queued;
    private Transmission sending;
    private long nextDraw;
    private Activity activity = Activity.IDLE;

    /**
     * @param antenna null when none is connected
     * @param kiss whether it was in KISS mode before a pause; a modem that has just got power is not
     */
    public PacketModem(Ether ether, Site site, Antenna antenna, double watts, Settings settings, boolean kiss,
                       RandomGenerator random) {
        this.ether = ether;
        this.site = site;
        this.watts = watts;
        this.random = random;
        this.antenna = antenna;
        this.settings = settings;
        tune();
        if (kiss) {
            talk = Talk.KISS;
            return;
        }
        say("\r\nTactCraft TNC, AX.25 packet radio\r\nHELP lists the commands\r\n" + PROMPT);
    }

    public Settings settings() { return settings; }

    public boolean isKiss() { return talk == Talk.KISS; }

    public Activity activity() { return activity; }

    /** Characters for the computer since the last call. */
    public byte[] takeOutput() {
        byte[] result = toComputer.toByteArray();
        toComputer.reset();
        return result;
    }

    /** Takes it off the air for good. */
    public void remove() {
        removed = true;
        hangUp();
        tune();
    }

    private void hangUp() {
        if (sending != null) {
            ether.stop(sending, ether.now());
            sending = null;
        }
    }

    private void tune() {
        if (receiver != null) {
            ether.removePacketReceiver(receiver);
            receiver = null;
        }
        if (antenna != null && !removed) {
            receiver = ether.addPacketReceiver(site, antenna, settings.mode(), settings.mhz(), 7,
                    packet -> heard((byte[]) packet.content()));
        }
    }

    // ---- On the air ----

    /** Call once for every {@link #STEP}, after the ether has advanced to now. */
    public void run() {
        long now = ether.now();
        if (sending != null && now >= sending.end() - STEP) {
            // Keeps the transmitter on while there is more, so nobody else can take the channel in between.
            if (!queue.isEmpty()) {
                transmit(Math.max(now, sending.end()), 0);  // something may have come just after the end
            } else if (now >= sending.end()) {
                sending = null;
            }
        }
        if (sending != null) {
            activity = Activity.TRANSMITTING;
            return;
        }
        if (receiver == null) {
            activity = Activity.IDLE;
            return;
        }
        boolean draws = !queue.isEmpty() && now >= nextDraw;
        // Nobody looks at the lamp more than a few times per second.
        if (draws || now / STEP % 10 == site.id % 10) {
            boolean busy = ether.listen(receiver).sinrDb() >= DETECT_DB;
            activity = busy ? Activity.RECEIVING : Activity.IDLE;
            if (draws) {
                nextDraw = now + SLOT;
                if (!busy && random.nextDouble() < PERSISTENCE) {
                    transmit(now, TX_DELAY);
                    activity = Activity.TRANSMITTING;
                }
            }
        }
    }

    private void transmit(long start, long delay) {
        byte[] content = queue.remove();
        queued -= content.length;
        Mode mode = settings.mode();
        int flags = (int) (delay * settings.baud() / 8_000_000);
        sending = ether.send(site, antenna, mode, settings.mhz(), Decibels.fromWatts(watts), start,
                content.length + OVERHEAD + flags, content);
    }

    private void enqueue(byte[] content) {
        if (antenna == null) {
            if (talk != Talk.KISS) {
                say("*** no antenna\r\n");
            }
        } else if (queued + content.length <= MEMORY) {
            queue.add(content);
            queued += content.length;
        }
    }

    private void heard(byte[] content) {
        if (talk == Talk.KISS) {
            toComputer.write(FEND);
            toComputer.write(0);
            for (byte b : content) {
                int value = b & 0xFF;
                if (value == FEND || value == FESC) {
                    toComputer.write(FESC);
                    value = value == FEND ? TFEND : TFESC;
                }
                toComputer.write(value);
            }
            toComputer.write(FEND);
        } else if (talk == Talk.CONVERSE || settings.monitor()) {
            say(Ax25.describe(content) + "\r\n");
        }
    }

    // ---- To the computer ----

    /** Characters that the computer has sent. */
    public void receive(byte[] characters) {
        for (byte b : characters) {
            int value = b & 0xFF;
            if (talk == Talk.KISS) {
                kiss(value);
            } else {
                text(value);
            }
        }
    }

    private void say(String text) {
        for (char c : text.toCharArray()) {
            toComputer.write(c);
        }
    }

    private void text(int value) {
        if (value == 3) {
            line.setLength(0);
            talk = Talk.COMMAND;
            say("\r\n" + PROMPT);
        } else if (value == 8 || value == 127) {
            line.setLength(Math.max(0, line.length() - 1));
        } else if (value == '\r') {
            String entered = line.toString();
            line.setLength(0);
            if (talk == Talk.CONVERSE) {
                if (!entered.isEmpty()) {
                    enqueue(Ax25.text(settings.call(), "CQ", entered));
                }
            } else {
                command(entered.trim().toUpperCase(Locale.ROOT));
                if (talk == Talk.COMMAND) {
                    say(PROMPT);
                }
            }
        } else if (value >= ' ' && line.length() < LONGEST_LINE) {
            line.append((char) value);
        }
    }

    private void command(String entered) {
        if (entered.isEmpty()) {
            return;
        }
        String[] words = entered.split("\\s+", 2);
        String argument = words.length < 2 ? "" : words[1];
        String command = Arrays.stream(COMMANDS).filter(c -> c.startsWith(words[0])).findFirst().orElse(
                words[0].equals("?") ? "HELP" : "");
        Settings s = settings;
        try {
            switch (command) {
                case "MYCALL" -> set(argument, "MYCALL " + s.call(), () -> new Settings(s.mhz(), s.baud(), argument, s.monitor()));
                case "FREQUENCY" -> set(argument, "FREQUENCY " + mhz(s), () -> new Settings(
                        Math.round(Double.parseDouble(argument.replace(',', '.')) * 1000) / 1000.0, s.baud(), s.call(), s.monitor()));
                case "BAUD" -> set(argument, "BAUD " + s.baud(), () -> new Settings(s.mhz(), Integer.parseInt(argument), s.call(), s.monitor()));
                case "MONITOR" -> set(argument, "MONITOR " + (s.monitor() ? "ON" : "OFF"),
                        () -> new Settings(s.mhz(), s.baud(), s.call(), isOn(argument)));
                case "KISS" -> {
                    kissNext = isOn(argument);
                    say("KISS " + (kissNext ? "ON after RESTART" : "OFF") + "\r\n");
                }
                case "RESTART" -> {
                    if (kissNext) {
                        kissNext = false;
                        talk = Talk.KISS;
                        frame.reset();
                        escaped = false;
                    }
                }
                case "CONVERSE" -> {
                    talk = Talk.CONVERSE;
                    say("Every line you type goes on the air. Ctrl+C returns.\r\n");
                }
                case "DISPLAY" -> say("MYCALL " + s.call() + "\r\nFREQUENCY " + mhz(s) + "\r\nBAUD " + s.baud() + "\r\nMONITOR "
                        + (s.monitor() ? "ON" : "OFF") + "\r\nAntenna: " + (antenna == null ? "none" : "connected") + "\r\n");
                case "HELP" -> say("""
                        MYCALL name     your call sign, up to 6 letters and digits
                        FREQUENCY mhz   144.000 to 146.000
                        BAUD 1200|9600  speed on the air, 9600 needs a better signal
                        CONVERSE        talk to everybody on the frequency
                        MONITOR ON|OFF  show what others send
                        DISPLAY         show the settings
                        KISS ON, RESTART   for programs
                        """.replace("\n", "\r\n"));
                default -> say("?EH\r\n");
            }
        } catch (IllegalArgumentException e) {  // also a number that is none
            say("?BAD\r\n");
        }
    }

    private static String mhz(Settings s) { return String.format(Locale.ROOT, "%.3f", s.mhz()); }

    private static boolean isOn(String argument) {
        return switch (argument) {
            case "ON" -> true;
            case "OFF" -> false;
            default -> throw new IllegalArgumentException(argument);
        };
    }

    private void set(String argument, String current, java.util.function.Supplier<Settings> change) {
        if (argument.isEmpty()) {
            say(current + "\r\n");
            return;
        }
        Settings next = change.get();
        if (next.mhz() != settings.mhz() || next.baud() != settings.baud()) {
            hangUp();
            settings = next;
            tune();
        }
        settings = next;
        say("OK\r\n");
    }

    private void kiss(int value) {
        if (value == FEND) {
            byte[] content = frame.toByteArray();
            frame.reset();
            escaped = false;
            if (content.length == 1 && content[0] == -1) {
                talk = Talk.COMMAND;
                line.setLength(0);
                say("\r\n" + PROMPT);
            } else if (content.length > SHORTEST_FRAME && content.length <= LONGEST_FRAME && content[0] == 0) {
                enqueue(Arrays.copyOfRange(content, 1, content.length));
            }
        } else if (escaped) {
            escaped = false;
            frame.write(value == TFEND ? FEND : value == TFESC ? FESC : value);
        } else if (value == FESC) {
            escaped = true;
        } else if (frame.size() <= LONGEST_FRAME) {
            frame.write(value);
        }
    }
}
