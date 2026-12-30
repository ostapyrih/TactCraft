package tactcraft.telephone;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

/**
 * A telephone modem that understands the commands of Hayes. It dials, answers and passes characters to the modem at
 * the other end of the line. Call {@link #tick} twenty times a second.
 */
public final class Modem {
    private enum State { IDLE, DIAL_TONE, DIALLING, CALLING, ANSWERING, HANDSHAKE, ONLINE, ONLINE_COMMAND }

    /** Commands that other modems do not know. They begin with a plus sign. */
    public interface Extension {
        /** Returns the answer, which may be empty, or null when the command is wrong. */
        String obey(String command);

        /** Whether the last command asked for a text, which ends with Ctrl+Z. */
        boolean wantsText();

        /** @param text null when Esc was pressed. The extension itself says how it went. */
        void text(String text);
    }

    private static final int TICKS = 20;
    /** The telephone rings anew every five seconds. */
    private static final int RING_CYCLE = 5 * TICKS, RING_PULSE = 2 * TICKS;
    private static final int DIAL_TONE_PATIENCE = 6 * TICKS, HANDSHAKE = 4 * TICKS;
    /** The line stays free this long, so that the exchange notices. */
    private static final int REST = 8;
    private static final int LONGEST_COMMAND = 60, LONGEST_TEXT = 160;
    private static final int BUFFER = 4096, ALMOST_FULL = 3072;
    private static final int REGISTERS = 38;
    private static final int RINGS_TO_ANSWER = 0, RINGS = 1, ESCAPE = 2, WAIT_CARRIER = 7, COMMA = 8, GUARD = 12, SPEED = 37;
    private static final int[] FACTORY = factory();
    private static final int OK = 0, NO_CARRIER = 3;

    /** The settings, which survive when the modem is saved: S registers and E, V, Q, M, and D. */
    private int[] registers = FACTORY.clone();
    private Flags flags = Flags.FACTORY;
    private int[] storedRegisters = FACTORY.clone();
    private Flags storedFlags = Flags.FACTORY;

    private record Flags(boolean echo, boolean verbose, boolean quiet, boolean speaker, boolean obeysDtr) {
        static final Flags FACTORY = new Flags(true, true, false, true, false);
    }

    private final String name;
    private final Extension extension;
    private boolean readsText;
    private int limit = 9600;
    private final StringBuilder command = new StringBuilder();
    private String last = "";
    private final ByteArrayOutputStream toComputer = new ByteArrayOutputStream();
    /** Characters that wait for the line. */
    private final byte[] waiting = new byte[BUFFER];
    private int waitingStart, waitingCount;

    private State state = State.IDLE;
    private int ticks;
    private String number = "";
    private int position;
    private boolean pulses;
    private char dialled;
    private Modem partner;
    private int speed;
    private double credit;
    private int rest;
    private int ringTicks = -1;
    private boolean dtr = true;
    private int escapes;
    private int silence;

    public Modem() { this("HAYLOFT 9600", null); }

    /** @param extension may be null */
    public Modem(String name, Extension extension) {
        this.name = name;
        this.extension = extension;
    }

    /** The most that the way to the network carries, bits per second. */
    public void limit(int bits) { limit = bits; }

    /** The number that it has dialled and now waits for, or null. */
    public String called() { return state == State.CALLING ? number.replace(",", "") : null; }

    private static int[] factory() {
        int[] registers = new int[REGISTERS];
        registers[ESCAPE] = '+';
        registers[3] = '\r';
        registers[4] = '\n';
        registers[5] = 8;
        registers[6] = 2;
        registers[WAIT_CARRIER] = 50;
        registers[COMMA] = 2;
        registers[GUARD] = 50;
        registers[SPEED] = 9;
        return registers;
    }

    // ---- What the line and the computer see ----

    public boolean isOffHook() { return state != State.IDLE && rest == 0; }

    /** Two modems are connected and pass characters. */
    public boolean hasCarrier() { return state == State.ONLINE || state == State.ONLINE_COMMAND; }

    /** The line rings right now. */
    public boolean isRinging() { return ringTicks >= 0 && ringTicks % RING_CYCLE < RING_PULSE; }

    /** Whether it takes more characters. */
    public boolean isReady() { return waitingCount < ALMOST_FULL; }

    public boolean answersCalls() { return registers[RINGS_TO_ANSWER] > 0; }

    /** Of the connection, in bits per second. */
    public int speed() { return hasCarrier() ? speed : 0; }

    /** A key that it has just dialled, once, or 0. */
    public char takeDialled() {
        char key = dialled;
        dialled = 0;
        return key;
    }

    public boolean dialsWithPulses() { return pulses; }

    /** Whether the line hears it whistle. */
    public boolean isWhistling() { return state == State.ANSWERING || state == State.HANDSHAKE || hasCarrier(); }

    public byte[] takeOutput() {
        byte[] bytes = toComputer.toByteArray();
        toComputer.reset();
        return bytes;
    }

    /** What its speaker plays, which is silent once it is connected. */
    public Tone speaker(Tone line) {
        if (!flags.speaker || hasCarrier() || state == State.IDLE) {
            return Tone.OFF;
        }
        return isWhistling() ? Tone.CARRIER : line;
    }

    // ---- Work ----

    /** Power came back: everything is as it was stored with AT&amp;W. */
    public void start() {
        go(State.IDLE);
        partner = null;
        dialled = 0;
        ringTicks = -1;
        readsText = false;
        command.setLength(0);
        toComputer.reset();
        waitingCount = 0;
        restore();
    }

    private void restore() {
        registers = storedRegisters.clone();
        flags = storedFlags;
        registers[RINGS] = 0;
    }

    /** @param on whether the program at the computer is ready */
    public void dataTerminalReady(boolean on) {
        if (dtr && !on && flags.obeysDtr && state != State.IDLE) {
            hangUp(NO_CARRIER);
        }
        dtr = on;
    }

    /**
     * @param ringing whether the exchange rings this line
     * @param tone what the exchange plays to it
     * @param peer the modem at the other end when the exchange has connected both lines, or null
     */
    public void tick(boolean ringing, Tone tone, Modem peer) {
        ticks++;
        silence++;
        if (rest > 0) {
            rest--;
            ticks = 0;
            return;
        }
        ring(ringing);
        switch (state) {
            case IDLE -> { }
            case DIAL_TONE -> {
                if (tone == Tone.DIAL) {
                    go(State.DIALLING);
                } else if (ticks > DIAL_TONE_PATIENCE) {
                    hangUp(6);
                }
            }
            case DIALLING -> dial();
            case CALLING, ANSWERING -> {
                if (peer != null && peer.sendsCarrier()) {
                    partner = peer;
                    go(State.HANDSHAKE);
                } else if (state == State.CALLING && tone == Tone.BUSY) {
                    hangUp(7);
                } else if (state == State.CALLING && tone == Tone.ERROR || ticks > registers[WAIT_CARRIER] * TICKS) {
                    hangUp(NO_CARRIER);
                }
            }
            case HANDSHAKE -> {
                if (peer != partner || !peer.sendsCarrier()) {
                    hangUp(NO_CARRIER);
                } else if (ticks >= HANDSHAKE) {
                    connect();
                }
            }
            case ONLINE, ONLINE_COMMAND -> {
                if (peer != partner || !peer.sendsCarrier()) {
                    hangUp(NO_CARRIER);
                } else {
                    transmit();
                }
            }
        }
        if (state == State.ONLINE && escapes == 3 && silence >= guard()) {
            escapes = 0;
            state = State.ONLINE_COMMAND;
            result(0);
        }
    }

    private boolean sendsCarrier() { return state.compareTo(State.CALLING) >= 0; }

    private int guard() { return Math.max(1, registers[GUARD] * TICKS / 50); }

    private void go(State next) {
        if (next == State.IDLE && state != State.IDLE) {
            rest = REST;
        }
        state = next;
        ticks = 0;
    }

    private void ring(boolean ringing) {
        if (!ringing || state != State.IDLE) {
            ringTicks = -1;
            return;
        }
        ringTicks++;
        if (ringTicks == 0) {
            registers[RINGS] = 0;
        }
        if (ringTicks % RING_CYCLE == 0) {
            registers[RINGS] = Math.min(255, registers[RINGS] + 1);
            result(2);
        }
        // Answers when the ring ends
        if (ringTicks % RING_CYCLE == RING_PULSE && answersCalls() && registers[RINGS] >= registers[RINGS_TO_ANSWER]) {
            go(State.ANSWERING);
        }
    }

    private void dial() {
        if (position >= number.length()) {
            go(State.CALLING);
            return;
        }
        char key = number.charAt(position);
        int length = key == ',' ? registers[COMMA] * TICKS : !pulses ? 3 : 2 * (key == '0' ? 10 : key - '0') + 12;
        if (ticks < length) {
            return;
        }
        ticks = 0;
        position++;
        if (key != ',') {
            dialled = key;
        }
    }

    private void connect() {
        speed = Math.min(best(), partner.best());
        credit = 0;
        waitingCount = 0;
        escapes = 0;
        go(State.ONLINE);
        result(switch (speed) {
            case 300 -> 1;
            case 1200 -> 5;
            case 2400 -> 10;
            default -> 12;
        });
    }

    private int best() {
        return Math.min(limit, switch (registers[SPEED]) {
            case 1, 2, 3 -> 300;
            case 4, 5 -> 1200;
            case 6 -> 2400;
            default -> 9600;
        });
    }

    private void transmit() {
        if (partner.state != State.ONLINE && partner.state != State.ONLINE_COMMAND) {
            return;  // it needs this tick to notice
        }
        credit = Math.min(credit + speed / 10.0 / TICKS, speed / 10.0);
        while (credit >= 1 && waitingCount > 0) {
            credit--;
            byte b = waiting[waitingStart];
            waitingStart = (waitingStart + 1) % BUFFER;
            waitingCount--;
            if (partner.state == State.ONLINE) {
                partner.toComputer.write(b);
            }
        }
        if (waitingCount == 0) {
            credit = Math.min(credit, 1);
        }
    }

    /** The network ends the call. */
    public void drop() { hangUp(NO_CARRIER); }

    private void hangUp(int code) {
        go(State.IDLE);
        partner = null;
        waitingCount = 0;
        result(code);
    }

    // ---- The computer ----

    public void receive(byte[] characters) {
        for (byte b : characters) {
            if (state == State.ONLINE) {
                countEscapes(b);
                if (waitingCount < BUFFER) {
                    waiting[(waitingStart + waitingCount++) % BUFFER] = b;
                }
            } else if (state != State.IDLE && state != State.ONLINE_COMMAND) {
                if (b != '\n') {  // TERM sends one after the command
                    hangUp(NO_CARRIER);  // any key stops a call that is being made
                }
            } else {
                type((char) (b & 0x7F));
            }
            silence = 0;
        }
    }

    /** Three plus signs with a pause before and after them bring the commands back. */
    private void countEscapes(byte b) {
        if (registers[ESCAPE] > 127 || b != registers[ESCAPE]) {
            escapes = 0;
        } else if (silence >= guard()) {
            escapes = 1;
        } else {
            escapes = escapes == 0 || escapes > 3 ? 0 : escapes + 1;  // a fourth one spoils it
        }
    }

    private void readText(char c) {
        if (c == 26 || c == 27) {
            String text = c == 26 ? command.toString() : null;
            command.setLength(0);
            readsText = false;
            toComputer.write('\r');
            toComputer.write('\n');
            extension.text(text);
        } else if (c == 8 || c == 127) {
            command.setLength(Math.max(0, command.length() - 1));
        } else if ((c >= ' ' || c == '\r') && command.length() < LONGEST_TEXT) {
            command.append(c == '\r' ? ' ' : c);
        }
    }

    private void type(char c) {
        if (readsText) {
            if (flags.echo && c != 26 && c != 27) {
                toComputer.write(c);
            }
            readText(c);
            return;
        }
        if (flags.echo && c != '\n') {
            toComputer.write(c);
        }
        if (c == '\r') {
            String line = command.toString();
            command.setLength(0);
            obey(line);
        } else if (c == 8 || c == 127) {
            command.setLength(Math.max(0, command.length() - 1));
        } else if (c > ' ' && command.length() < LONGEST_COMMAND) {
            command.append(Character.toUpperCase(c));
            if (command.toString().equals("A/")) {
                command.setLength(0);
                obey("AT" + last);
            }
        }
    }

    private void obey(String line) {
        int start = line.indexOf("AT");  // noise may come before it
        if (start < 0) {
            return;
        }
        last = line.substring(start + 2);
        if (last.startsWith("+") && extension != null) {
            String answer = extension.obey(last);
            if (answer != null && !answer.isEmpty()) {
                say(answer);
            }
            readsText = answer != null && extension.wantsText();
            if (readsText) {
                toComputer.writeBytes("\r\n> ".getBytes(StandardCharsets.US_ASCII));
            } else {
                result(answer == null ? 4 : OK);
            }
            return;
        }
        Command parser = new Command(last);
        int code = parser.run();
        if (code >= 0) {
            result(code);
        }
    }

    /** One line of commands. */
    private final class Command {
        private final String text;
        private int at;

        Command(String text) { this.text = text; }

        private boolean more() { return at < text.length(); }

        private int number() {
            int value = 0;
            while (more() && Character.isDigit(text.charAt(at))) {
                value = Math.min(9999, value * 10 + text.charAt(at++) - '0');
            }
            return value;
        }

        /** Returns the result code, or -1 when the result comes later. */
        int run() {
            while (more()) {
                char c = text.charAt(at++);
                switch (c) {
                    case 'D' -> { return startDialling(); }
                    case 'A' -> {
                        if (state != State.IDLE) {
                            return 4;
                        }
                        go(State.ANSWERING);
                        return -1;
                    }
                    case 'O' -> {
                        number();
                        if (state != State.ONLINE_COMMAND) {
                            return NO_CARRIER;
                        }
                        state = State.ONLINE;
                        escapes = 0;
                        return speed == 300 ? 1 : speed == 1200 ? 5 : speed == 2400 ? 10 : 12;
                    }
                    case 'H' -> {
                        int value = number();
                        if (value > 0) {
                            return 4;
                        }
                        go(State.IDLE);
                        partner = null;
                        waitingCount = 0;
                    }
                    case 'Z' -> {
                        number();
                        go(State.IDLE);
                        partner = null;
                        waitingCount = 0;
                        restore();
                        return 0;
                    }
                    case 'E' -> flags = new Flags(number() > 0, flags.verbose, flags.quiet, flags.speaker, flags.obeysDtr);
                    case 'V' -> flags = new Flags(flags.echo, number() > 0, flags.quiet, flags.speaker, flags.obeysDtr);
                    case 'Q' -> flags = new Flags(flags.echo, flags.verbose, number() > 0, flags.speaker, flags.obeysDtr);
                    case 'M' -> flags = new Flags(flags.echo, flags.verbose, flags.quiet, number() > 0, flags.obeysDtr);
                    case 'L', 'X', 'N', 'B', 'Y' -> number();
                    case 'T' -> pulses = false;
                    case 'P' -> pulses = true;
                    case 'I' -> {
                        number();
                        say(name);
                    }
                    case 'S' -> {
                        if (!register()) {
                            return 4;
                        }
                    }
                    case '&' -> {
                        if (!extended()) {
                            return 4;
                        }
                    }
                    default -> { return 4; }
                }
            }
            return 0;
        }

        private boolean register() {
            int index = number();
            if (index >= REGISTERS || !more()) {
                return false;
            }
            char c = text.charAt(at++);
            if (c == '?') {
                say(String.format(Locale.ROOT, "%03d", registers[index]));
                return true;
            }
            int value = number();
            if (c != '=' || value > 255) {
                return false;
            }
            registers[index] = value;
            return true;
        }

        private boolean extended() {
            if (!more()) {
                return false;
            }
            char c = text.charAt(at++);
            int value = number();
            switch (c) {
                case 'D' -> flags = new Flags(flags.echo, flags.verbose, flags.quiet, flags.speaker, value >= 2);
                case 'F' -> {
                    registers = FACTORY.clone();
                    flags = Flags.FACTORY;
                }
                case 'W' -> {
                    storedRegisters = registers.clone();
                    storedRegisters[RINGS] = 0;
                    storedFlags = flags;
                }
                case 'V' -> {
                    say("E" + bit(flags.echo) + " M" + bit(flags.speaker) + " Q" + bit(flags.quiet) + " V" + bit(flags.verbose)
                            + " &D" + (flags.obeysDtr ? 2 : 0));
                    StringBuilder list = new StringBuilder();
                    for (int i : new int[] {RINGS_TO_ANSWER, RINGS, ESCAPE, WAIT_CARRIER, COMMA, GUARD, SPEED}) {
                        list.append(String.format(Locale.ROOT, "S%02d:%03d ", i, registers[i]));
                    }
                    say(list.toString().trim());
                }
                case 'C', 'K', 'Q', 'S' -> { }
                default -> { return false; }
            }
            return true;
        }

        private int startDialling() {
            if (state != State.IDLE) {
                return 4;
            }
            StringBuilder digits = new StringBuilder();
            for (; more(); at++) {
                char c = text.charAt(at);
                if (c == 'T' || c == 'P') {
                    pulses = c == 'P';
                } else if (Character.isDigit(c) || c == ',' || c == '*' || c == '#') {
                    digits.append(c);
                } else if (c != '-' && c != '(' && c != ')' && c != 'W') {
                    return 4;
                }
            }
            if (pulses && digits.chars().anyMatch(c -> c == '*' || c == '#')) {
                return 4;
            }
            number = digits.toString();
            position = 0;
            go(State.DIAL_TONE);
            return -1;
        }
    }

    private static int bit(boolean on) { return on ? 1 : 0; }

    /** Tells the computer something. */
    public void say(String text) {
        toComputer.writeBytes(("\r\n" + text + "\r\n").getBytes(StandardCharsets.US_ASCII));
    }

    private void result(int code) {
        if (flags.quiet) {
            return;
        }
        if (!flags.verbose) {
            toComputer.writeBytes((code + "\r").getBytes(StandardCharsets.US_ASCII));
            return;
        }
        say(switch (code) {
            case OK -> "OK";
            case 1 -> "CONNECT";
            case 2 -> "RING";
            case NO_CARRIER -> "NO CARRIER";
            case 5 -> "CONNECT 1200";
            case 6 -> "NO DIALTONE";
            case 7 -> "BUSY";
            case 10 -> "CONNECT 2400";
            case 12 -> "CONNECT 9600";
            default -> "ERROR";
        });
    }

    // ---- Memory ----

    private static int[] pack(int[] registers, Flags flags) {
        int[] all = Arrays.copyOf(registers, REGISTERS + 1);
        all[REGISTERS] = bit(flags.echo) | bit(flags.verbose) << 1 | bit(flags.quiet) << 2 | bit(flags.speaker) << 3 | bit(flags.obeysDtr) << 4;
        return all;
    }

    private static Flags flags(int bits) {
        return new Flags((bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0, (bits & 16) != 0);
    }

    /** Settings as numbers: those of now, then the stored ones. */
    public int[] save() {
        int[] now = pack(registers, flags), stored = pack(storedRegisters, storedFlags);
        int[] all = Arrays.copyOf(now, now.length + stored.length);
        System.arraycopy(stored, 0, all, now.length, stored.length);
        return all;
    }

    /** Takes what {@link #save} gave; anything else is ignored. */
    public void load(int[] saved) {
        int half = REGISTERS + 1;
        if (saved.length == 2 * half && Arrays.stream(saved).allMatch(value -> value >= 0 && value < 256)) {
            registers = Arrays.copyOf(saved, REGISTERS);
            flags = flags(saved[REGISTERS]);
            storedRegisters = Arrays.copyOfRange(saved, half, half + REGISTERS);
            storedFlags = flags(saved[half + REGISTERS]);
        }
    }
}
