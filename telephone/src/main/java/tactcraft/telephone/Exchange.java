package tactcraft.telephone;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

/**
 * The hardware of a telephone exchange: line circuits, tones, a ringing generator and links that join two lines.
 * It decides nothing. It reports what happens on its lines over a serial port and does what the computer there says.
 * The protocol is text, one message in a line; see EXCHANGE.TXT on the floppy of the PBX program.
 */
public final class Exchange {
    public static final int LINES = 24;
    /** Conversations at the same time. */
    public static final int LINKS = 8;
    /** Conversations that the trunk to another exchange carries. They need a link in both. */
    public static final int CHANNELS = 8;
    private static final int LONGEST_COMMAND = 60;
    /** What waits for a computer that does not listen. The rest is lost. */
    private static final int MOST_OUTPUT = 4096;

    private final boolean[] offHook = new boolean[LINES];
    private final boolean[] ringing = new boolean[LINES];
    private final Tone[] tones = new Tone[LINES];
    /** What is on the other end of a link, or -1. Channels of the trunk come after the lines. */
    private final int[] peers = new int[LINES + CHANNELS];
    private boolean trunk;
    private final StringBuilder command = new StringBuilder();
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();

    public Exchange() { release(); }

    /** Power came on: nobody is connected. */
    public void start() {
        Arrays.fill(offHook, false);
        command.setLength(0);
        output.reset();
        reset();
    }

    private void release() {
        Arrays.fill(ringing, false);
        Arrays.fill(tones, Tone.OFF);
        Arrays.fill(peers, -1);
    }

    private void reset() {
        release();
        say("READY " + LINES + " " + LINKS);
        if (trunk) {
            say("TRUNK ON");
        }
        for (int line = 0; line < LINES; line++) {
            if (offHook[line]) {
                say("OFFHOOK " + (line + 1));
            }
        }
    }

    // ---- Lines. They are counted from 0 here and from 1 in the protocol. ----

    /** Tells whether the handset on a line is lifted. Call it as often as you like. */
    public void hook(int line, boolean off) {
        if (offHook[line] == off) {
            return;
        }
        offHook[line] = off;
        ringing[line] = false;
        tones[line] = Tone.OFF;
        if (!off) {
            disconnect(line);
        }
        say((off ? "OFFHOOK " : "ONHOOK ") + (line + 1));
    }

    /** @param key 0 to 9, * or # */
    public void digit(int line, char key) {
        if (offHook[line]) {
            say("DIGIT " + (line + 1) + " " + key);
        }
    }

    public boolean isRinging(int line) { return ringing[line]; }

    /** What the handset plays; nothing during a conversation. */
    public Tone tone(int line) { return tones[line]; }

    /** The line that this one talks to, or -1. For a call over the trunk it is {@link #LINES} plus the channel. */
    public int peer(int line) { return peers[line]; }

    /** The line that a channel of the trunk is linked to, or -1. */
    public int lineOfChannel(int channel) { return peers[LINES + channel]; }

    /** Tells whether another exchange is at the end of the trunk. Call it as often as you like. */
    public void trunk(boolean connected) {
        if (trunk == connected) {
            return;
        }
        trunk = connected;
        for (int i = LINES; i < peers.length; i++) {
            disconnect(i);
        }
        say(connected ? "TRUNK ON" : "TRUNK OFF");
    }

    public int busyLines() { return count(offHook); }

    public int ringingLines() { return count(ringing); }

    private static int count(boolean[] flags) {
        int count = 0;
        for (boolean flag : flags) {
            count += flag ? 1 : 0;
        }
        return count;
    }

    private int links() { return (int) Arrays.stream(peers).filter(peer -> peer >= 0).count() / 2; }

    private void disconnect(int line) {
        if (peers[line] >= 0) {
            peers[peers[line]] = -1;
            peers[line] = -1;
        }
    }

    // ---- The computer ----

    public byte[] takeOutput() {
        byte[] bytes = output.toByteArray();
        output.reset();
        return bytes;
    }

    /** Reports something of its own accord, such as a power failure. */
    public void say(String line) {
        if (output.size() + line.length() + 2 <= MOST_OUTPUT) {
            output.writeBytes((line + "\r\n").getBytes(StandardCharsets.US_ASCII));
        }
    }

    public void receive(byte[] characters) {
        for (byte b : characters) {
            if (b == '\r' || b == '\n') {
                if (!command.isEmpty()) {
                    String problem = obey(command.toString().trim().toUpperCase(Locale.ROOT).split(" +"));
                    command.setLength(0);
                    say(problem == null ? "OK" : "ERR " + problem);
                }
            } else if (b == 8) {
                command.setLength(Math.max(0, command.length() - 1));
            } else if (b >= ' ' && command.length() < LONGEST_COMMAND) {
                command.append((char) b);
            }
        }
    }

    /** Returns null, or what is wrong. */
    private String obey(String[] words) {
        int arguments = words.length - 1;
        switch (words[0]) {
            case "RESET" -> {
                reset();
                return null;
            }
            case "STATUS" -> {
                for (int line = 0; line < LINES; line++) {
                    if (offHook[line] || ringing[line]) {
                        say("LINE " + (line + 1) + " " + (ringing[line] ? "RINGING" : peers[line] < 0 ? "OFFHOOK"
                                : "CONNECTED " + name(peers[line])));
                    }
                }
                return null;
            }
            case "HELP" -> {
                say("RESET, STATUS, TONE line DIAL|RINGING|BUSY|ERROR|OFF, RING line, STOP line, CONNECT line line, CONNECT line Tchannel, RELEASE line");
                return null;
            }
            case "RING", "STOP", "RELEASE" -> {
                int line = arguments == 1 ? line(words[1]) : -1;
                if (line < 0 || line >= LINES) {
                    return "LINE";
                }
                if (words[0].equals("RELEASE")) {
                    disconnect(line);
                } else if (words[0].equals("STOP")) {
                    ringing[line] = false;
                } else if (offHook[line]) {
                    return "OFFHOOK";
                } else {
                    ringing[line] = true;
                }
                return null;
            }
            case "TONE" -> {
                int line = arguments == 2 ? line(words[1]) : -1;
                Tone tone = arguments == 2 ? Tone.byName(words[2]) : null;
                if (line < 0 || line >= LINES || tone == null) {
                    return line >= 0 && line < LINES ? "TONE" : "LINE";
                }
                if (!offHook[line]) {
                    return "ONHOOK";
                }
                tones[line] = tone;
                return null;
            }
            case "CONNECT" -> {
                int a = arguments == 2 ? line(words[1]) : -1, b = arguments == 2 ? line(words[2]) : -1;
                if (a < 0 || a >= LINES || b < 0 || a == b) {
                    return "LINE";
                }
                if (b >= LINES && !trunk) {
                    return "TRUNK";
                }
                if (!offHook[a] || b < LINES && !offHook[b]) {
                    return "ONHOOK";
                }
                if (peers[a] >= 0 || peers[b] >= 0) {
                    return "CONNECTED";
                }
                if (links() >= LINKS) {
                    return "LINKS";
                }
                peers[a] = b;
                peers[b] = a;
                tones[a] = Tone.OFF;
                if (b < LINES) {
                    tones[b] = Tone.OFF;
                }
                return null;
            }
            default -> {
                return "COMMAND";
            }
        }
    }

    private static String name(int end) { return end < LINES ? String.valueOf(end + 1) : "T" + (end - LINES + 1); }

    /** A line, or a channel of the trunk such as T1. Returns -1 for anything else. */
    private static int line(String word) {
        if (word.matches("T[1-9]")) {
            int channel = word.charAt(1) - '1';
            return channel < CHANNELS ? LINES + channel : -1;
        }
        if (!word.matches("[0-9]{1,2}")) {
            return -1;
        }
        int line = Integer.parseInt(word) - 1;
        return line < LINES ? line : -1;
    }
}
