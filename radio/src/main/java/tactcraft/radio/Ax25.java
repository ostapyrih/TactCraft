package tactcraft.radio;

import java.io.ByteArrayOutputStream;

/** The few parts of AX.25 that a modem needs by itself: unnumbered frames with text. */
final class Ax25 {
    private static final int ADDRESS = 7, UNNUMBERED = 0x03, NO_LAYER_3 = 0xF0, SHOWN = 256;

    private Ax25() { }

    /** Up to six letters and digits, and perhaps a number from 0 to 15 after a dash. */
    static boolean isCall(String call) { return call.matches("[A-Z0-9]{1,6}(-([0-9]|1[0-5]))?"); }

    static byte[] text(String from, String to, String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        address(out, to, 0xE0);
        address(out, from, 0x61);
        out.write(UNNUMBERED);
        out.write(NO_LAYER_3);
        for (char c : text.toCharArray()) {
            out.write(c);
        }
        return out.toByteArray();
    }

    private static void address(ByteArrayOutputStream out, String call, int flags) {
        int dash = call.indexOf('-');
        String name = dash < 0 ? call : call.substring(0, dash);
        for (int i = 0; i < ADDRESS - 1; i++) {
            out.write((i < name.length() ? name.charAt(i) : ' ') << 1);
        }
        out.write(flags | (dash < 0 ? 0 : Integer.parseInt(call.substring(dash + 1)) << 1));
    }

    private static String call(byte[] frame, int at) {
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < ADDRESS - 1; i++) {
            name.append(printable((frame[at + i] & 0xFF) >> 1));
        }
        int number = frame[at + ADDRESS - 1] >> 1 & 15;
        return name.toString().strip() + (number == 0 ? "" : "-" + number);
    }

    private static char printable(int value) { return value >= ' ' && value < 127 || value > 159 ? (char) value : '.'; }

    /** As a monitor shows it: who, to whom, what. */
    static String describe(byte[] frame) {
        if (frame.length < 2 * ADDRESS) {
            return "?";
        }
        StringBuilder text = new StringBuilder(call(frame, ADDRESS) + ">" + call(frame, 0) + ":");
        for (int i = 2 * ADDRESS + 2; i < Math.min(frame.length, SHOWN); i++) {
            text.append(printable(frame[i] & 0xFF));
        }
        return text.toString();
    }
}
