package tactcraft.mod.radio;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.Function;

/** The command line that radio devices offer on their serial port. It repeats what is typed and answers whole lines. */
public final class DeviceConsole {
    private static final int LONGEST = 60;

    private final Function<String[], String> commands;
    private final StringBuilder line = new StringBuilder();

    /** @param commands gets the words of a line in capitals and returns the answer, or null when it does not know the command */
    public DeviceConsole(Function<String[], String> commands) { this.commands = commands; }

    public byte[] receive(byte[] characters) {
        StringBuilder out = new StringBuilder();
        for (byte b : characters) {
            char c = (char) (b & 0xFF);
            if (c == '\r') {
                String text = line.toString().trim();
                line.setLength(0);
                out.append("\r\n");
                if (!text.isEmpty()) {
                    String answer = commands.apply(text.toUpperCase(Locale.ROOT).split("[ =]+"));
                    out.append(answer == null ? "? Try HELP" : answer).append("\r\n");
                }
                out.append("> ");
            } else if (c == '\b' && !line.isEmpty()) {
                line.setLength(line.length() - 1);
                out.append("\b \b");
            } else if (c >= ' ' && c < 127 && line.length() < LONGEST) {
                line.append(c);
                out.append(c);
            }
        }
        return out.toString().getBytes(StandardCharsets.US_ASCII);
    }

    /** The number at a place in the line, or NaN. */
    public static double number(String[] words, int index) {
        try {
            return index < words.length ? Double.parseDouble(words[index]) : Double.NaN;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }
}
