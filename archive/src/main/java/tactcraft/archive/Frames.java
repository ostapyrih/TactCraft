package tactcraft.archive;

import java.io.ByteArrayOutputStream;

/** KISS frames, in which XFER.COM and radio modems talk. */
final class Frames {
    static final int FEND = 0xC0;
    private static final int FESC = 0xDB, TFEND = 0xDC, TFESC = 0xDD, LONGEST = 1100;
    /** AX.25: from NOCALL to TCFILE, as XFER.COM says it. */
    private static final int HEADER = 16;

    /**
     * What XFER.COM says to its other end.
     *
     * @param type a letter, see xfer.asm
     */
    record Message(char type, int session, int number, byte[] data) { }

    private final ByteArrayOutputStream frame = new ByteArrayOutputStream();
    /** Whether a frame may begin with the next character, and whether one has begun. */
    private boolean between, inside, escaped;

    void reset() {
        frame.reset();
        between = inside = escaped = false;
    }

    /** Whether the character belongs to a frame and not to a text. Ask before {@link #take}. */
    boolean isPart(int value) { return value == FEND || inside || between && isCommand(value); }

    /** Data, or the end of KISS. Anything else after a FEND is a text. */
    private static boolean isCommand(int value) { return value == 0 || value == 0xFF; }

    /** Takes a character. Returns a frame with its command when that was the last one, otherwise null. */
    byte[] take(int value) {
        if (value == FEND) {
            byte[] content = inside ? frame.toByteArray() : null;
            reset();
            between = true;
            return content;
        }
        if (between) {
            between = false;
            inside = isCommand(value);
        }
        if (!inside) {
            return null;
        }
        if (value == FESC && !escaped) {
            escaped = true;
            return null;
        }
        if (escaped) {
            escaped = false;
            value = value == TFEND ? FEND : value == TFESC ? FESC : value;
        }
        if (frame.size() < LONGEST) {
            frame.write(value);
        }
        return null;
    }

    static byte[] wrap(byte[] content) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(FEND);
        out.write(0);
        for (byte b : content) {
            int value = b & 0xFF;
            if (value == FEND || value == FESC) {
                out.write(FESC);
                value = value == FEND ? TFEND : TFESC;
            }
            out.write(value);
        }
        out.write(FEND);
        return out.toByteArray();
    }

    /** From the frame that {@link #take} returned; null when it is not a good one of XFER. */
    static Message read(byte[] frame) {
        int end = frame.length - 2, start = 1 + HEADER;
        if (end < start + 5 || frame[0] != 0 || checksum(frame, start, end) != ((frame[end] & 0xFF) | (frame[end + 1] & 0xFF) << 8)) {
            return null;
        }
        return new Message((char) frame[start], word(frame, start + 1), word(frame, start + 3), java.util.Arrays.copyOfRange(frame, start + 5, end));
    }

    static byte[] write(Message message) {
        byte[] content = new byte[HEADER + 5 + message.data.length + 2];
        address(content, 0, "TCFILE", 0xE0);
        address(content, 7, "NOCALL", 0x61);
        content[14] = 0x03;
        content[15] = (byte) 0xF0;
        content[HEADER] = (byte) message.type;
        put(content, HEADER + 1, message.session);
        put(content, HEADER + 3, message.number);
        System.arraycopy(message.data, 0, content, HEADER + 5, message.data.length);
        put(content, content.length - 2, checksum(content, HEADER, content.length - 2));
        return wrap(content);
    }

    /** A line that people see in CONVERSE. */
    static byte[] text(String from, String to, String line) {
        byte[] content = new byte[HEADER + line.length()];
        address(content, 0, to, 0xE0);
        address(content, 7, from, 0x61);
        content[14] = 0x03;
        content[15] = (byte) 0xF0;
        for (int i = 0; i < line.length(); i++) {
            content[HEADER + i] = (byte) line.charAt(i);
        }
        return wrap(content);
    }

    /** Who sent such a line, or null when it is none. */
    static String sender(byte[] frame) {
        if (frame.length <= 1 + HEADER || frame[0] != 0) {
            return null;
        }
        StringBuilder call = new StringBuilder();
        for (int i = 8; i < 14; i++) {
            call.append((char) ((frame[i] & 0xFF) >> 1));
        }
        String name = call.toString().strip();
        return name.matches("[A-Z0-9]{1,6}") ? name : null;
    }

    static String line(byte[] frame) {
        return new String(frame, 1 + HEADER, frame.length - 1 - HEADER, java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    private static void address(byte[] to, int at, String call, int flags) {
        for (int i = 0; i < 6; i++) {
            to[at + i] = (byte) ((i < call.length() ? call.charAt(i) : ' ') << 1);
        }
        to[at + 6] = (byte) flags;
    }

    static int word(byte[] from, int at) { return (from[at] & 0xFF) | (from[at + 1] & 0xFF) << 8; }

    private static void put(byte[] to, int at, int value) {
        to[at] = (byte) value;
        to[at + 1] = (byte) (value >> 8);
    }

    /** CRC-16/CCITT */
    private static int checksum(byte[] of, int from, int to) {
        int crc = 0xFFFF;
        for (int i = from; i < to; i++) {
            crc ^= (of[i] & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc & 0x8000) != 0 ? crc << 1 ^ 0x1021 : crc << 1;
            }
        }
        return crc & 0xFFFF;
    }
}
