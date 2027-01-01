package tactcraft.archive;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import tactcraft.archive.ArchivePort.Kind;

/**
 * Lines of text over a serial port, with one caller at a time. What is at the other end makes no difference to the listener: it
 * answers a telephone modem as a bulletin board does, and its call sign at a radio modem.
 */
public final class Conversation {
    public interface Listener {
        /** @param caller the call sign of somebody on the radio, otherwise null */
        void arrived(Kind way, String caller);

        void line(String text);

        /** Not after {@link Conversation#close}. */
        void left();

        /** Seconds of silence until a caller has to go. */
        int patience();
    }

    public static final int LONGEST_LINE = 120;
    private static final int SECOND = 20, SETUP_AGAIN = 5 * SECOND, SETTLE = SECOND, HANG_UP = SECOND, BEFORE_HANGING_UP = 2 * SECOND;
    /** A caller who never reads does not fill the memory. */
    private static final int MOST_WAITING = 32_000;

    private final String callSign;
    private final Listener listener;

    private Kind kind = Kind.NOTHING;
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final Frames frames = new Frames();
    private final StringBuilder line = new StringBuilder(), answer = new StringBuilder();
    private boolean session, modemReady, echo = true;
    /** Whether a program at the other end has had its port open. */
    private boolean opened;
    private int asked = SETUP_AGAIN, silence, settling, closing, hangingUp;
    private String caller;

    /** @param callSign for the radio, up to six letters and digits */
    public Conversation(String callSign, Listener listener) {
        if (!callSign.matches("[A-Z0-9]{1,6}")) {
            throw new IllegalArgumentException("a call sign has one to six capital letters and digits: " + callSign);
        }
        this.callSign = callSign;
        this.listener = listener;
    }

    public boolean isBusy() { return session; }

    /** How the caller got here, NOTHING when nobody is there. */
    public Kind way() { return session ? kind : Kind.NOTHING; }

    public String caller() { return caller; }

    /** False for a moment to make a modem hang up. */
    public boolean isReady() { return hangingUp == 0; }

    public void setEcho(boolean echo) { this.echo = echo; }

    /** Forgets whoever is there, as without power. */
    public void reset() {
        out.reset();
        frames.reset();
        answer.setLength(0);
        modemReady = false;
        asked = SETUP_AGAIN;
        closing = hangingUp = 0;
        leave();
    }

    private void leave() {
        boolean was = session;
        end();
        if (was) {
            listener.left();
        }
    }

    private void end() {
        session = false;
        opened = false;
        caller = null;
        settling = 0;
        line.setLength(0);
    }

    /** What is there is still sent. Then a modem hangs up. */
    public void close() {
        if (session) {
            end();
            closing = kind == Kind.TELEPHONE ? BEFORE_HANGING_UP : 0;
        }
    }

    /**
     * Call it every tick.
     *
     * @param next what is at the other end now, NOTHING also for a modem without power
     * @param carrier whether a telephone modem is connected
     * @param open whether a program at the other end has its port open
     */
    public void tick(Kind next, boolean carrier, boolean open) {
        if (next != kind) {
            reset();
            kind = next;
        }
        if (kind == Kind.NOTHING) {
            return;
        }
        if (hangingUp > 0) {
            hangingUp--;
            return;
        }
        if (closing > 0) {
            if (!carrier) {
                hungUp();
            } else if (out.size() == 0 && --closing == 0) {
                hangingUp = HANG_UP;
                prepareAgain();
            }
            return;
        }
        if (!session) {
            if (kind == Kind.TELEPHONE && carrier) {
                settling = SETTLE;
                session = true;
            } else if (kind != Kind.COMPUTER && !modemReady && ++asked >= SETUP_AGAIN) {
                setUp();
            }
            return;
        }
        if (kind == Kind.TELEPHONE && !carrier) {
            hungUp();
            return;
        }
        if (settling > 0) {
            if (--settling == 0) {
                silence = 0;
                listener.arrived(kind, null);
            }
            return;
        }
        if (kind == Kind.COMPUTER) {
            if (opened && !open) {
                leave();
                return;
            }
            opened |= open;
        }
        if (++silence > listener.patience() * SECOND) {
            boolean telephone = kind == Kind.TELEPHONE;
            leave();
            closing = telephone ? BEFORE_HANGING_UP : 0;
        }
    }

    private void hungUp() {
        boolean known = settling == 0;
        closing = 0;
        out.reset();
        prepareAgain();
        if (known) {
            leave();
        } else {
            end();
        }
    }

    /** The modem has put a message into its answers. */
    private void prepareAgain() {
        modemReady = false;
        answer.setLength(0);
        asked = SETUP_AGAIN - SECOND;
    }

    private void setUp() {
        asked = 0;
        line.setLength(0);
        frames.reset();
        raw(kind == Kind.TELEPHONE ? "ATZ\rATE0V1Q0&D2S0=1\r" : "\3KISS ON\rRESTART\r");
        modemReady = kind == Kind.RADIO;
    }

    private void raw(String text) { out.writeBytes(text.getBytes(StandardCharsets.ISO_8859_1)); }

    /** Nobody hears it when nobody is there. What the character set of the time does not have becomes a question mark. */
    public void print(String text) {
        if (!session || settling > 0 || out.size() > MOST_WAITING) {
            return;
        }
        String plain = text.replace("\r", "").replaceAll("[^\n -~]", "?");
        if (kind != Kind.RADIO) {
            raw(plain.replace("\n", "\r\n"));
            return;
        }
        for (String part : plain.split("\n")) {
            for (int i = 0; i < part.length(); i += LONGEST_LINE) {
                out.writeBytes(Frames.text(callSign, caller, part.substring(i, Math.min(part.length(), i + LONGEST_LINE))));
            }
        }
    }

    /** Up to so many characters for the other end. */
    public byte[] takeOutput(int most) {
        if (out.size() == 0) {
            return new byte[0];
        }
        byte[] all = out.toByteArray();
        out.reset();
        int count = Math.min(most, all.length);
        out.write(all, count, all.length - count);
        return Arrays.copyOf(all, count);
    }

    /** @param carrier as for {@link #tick}: a modem that has lost it says so, and that is no line of the caller */
    public void receive(byte[] characters, boolean carrier) {
        if (kind == Kind.TELEPHONE && session && !carrier) {
            hungUp();
        }
        for (byte b : characters) {
            int value = b & 0xFF;
            if (kind == Kind.RADIO) {
                byte[] frame = frames.take(value);
                if (frame != null) {
                    heard(Frames.sender(frame), frame);
                }
            } else if (kind == Kind.TELEPHONE && !session) {
                answer.append((char) value);
                if (answer.toString().endsWith("OK\r")) {
                    modemReady = true;
                }
                if (value == '\r') {
                    answer.setLength(0);
                }
            } else if (kind != Kind.NOTHING && settling == 0 && closing == 0 && hangingUp == 0) {
                type(value);
            }
        }
    }

    private void type(int value) {
        silence = 0;
        if (value == '\r') {
            String entered = line.toString();
            line.setLength(0);
            echo("\r\n");
            if (!session) {  // at a cable, with the first line
                session = true;
                listener.arrived(kind, null);
            }
            if (session) {
                listener.line(entered);
            }
        } else if ((value == 8 || value == 127) && !line.isEmpty()) {
            line.setLength(line.length() - 1);
            echo("\b \b");
        } else if (value >= ' ' && value < 127 && line.length() < LONGEST_LINE) {
            line.append((char) value);
            echo(String.valueOf((char) value));
        }
    }

    private void echo(String text) {
        if (echo) {
            raw(text);
        }
    }

    /** Others talk on the same frequency, so only what begins with the call sign is meant for it. */
    private void heard(String who, byte[] frame) {
        if (who == null || who.equals(callSign)) {
            return;
        }
        String text = Frames.line(frame).strip();
        int end = callSign.length();
        if (!text.toUpperCase(Locale.ROOT).startsWith(callSign) || text.length() > end && Character.isLetterOrDigit(text.charAt(end))) {
            return;
        }
        if (session && !who.equals(caller)) {
            if (out.size() < MOST_WAITING) {
                out.writeBytes(Frames.text(callSign, who, "Busy with " + caller + ". Try again soon."));
            }
            return;
        }
        silence = 0;
        if (!session) {
            session = true;
            caller = who;
            listener.arrived(kind, who);
        }
        if (session) {
            String said = text.substring(end).replaceFirst("^[,:]?\\s*", "").replaceAll("[^ -~]", "?");
            listener.line(said.substring(0, Math.min(said.length(), LONGEST_LINE)));
        }
    }
}
