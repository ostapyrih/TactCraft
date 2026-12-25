package tactcraft.telephone;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The hardware of a mobile switching centre. Like {@link Exchange} it decides nothing: it reports calls and messages over a
 * serial port and does what the computer there says. The protocol is described in MSC.TXT on the floppy of the operator.
 */
public final class MobileSwitch implements Exchange.Far {
    public static final int CALLS = 16;
    /** Messages that wait for the program. */
    private static final int MESSAGES = 32;
    private static final int LONGEST_COMMAND = 60, MOST_OUTPUT = 4096;
    /** Ticks until a call that the program ignores fails. */
    static final int PATIENCE = 200;

    /** What a subscriber's telephone is told about its call. */
    public enum News { RINGING, TALKING, BUSY, ERROR, ABSENT, PAGED, END }

    /** The rest of the network. Numbers are those of subscribers. */
    public interface Network {
        /** ON, OFF, BARRED, PAGER or NONE; or null when the home register does not answer. */
        String find(String number);

        /** Lets a telephone ring. Returns null, or why it cannot: ABSENT, BUSY, CELL (no free channel),
         * or PAGER when it is one, which now shows the number. */
        String ring(String number, String from);

        void tell(String number, News news);

        /** Keeps a message until its receiver can be reached. Returns null, or why not. */
        String store(String from, String to, String text);

        /** The exchange at the trunk, or null. */
        Exchange exchange();

        /** Names what is connected, a line each. */
        List<String> status();
    }

    private enum State { ASKED, RINGING, TALKING }

    /** One end of a call: a subscriber, or a channel of the trunk. */
    private record End(String number, int channel) {
        boolean isLandline() { return channel >= 0; }
    }

    private static final class Call {
        final End from;
        End to;
        State state = State.ASKED;
        int age;

        Call(End from) { this.from = from; }
    }

    private record Message(String from, String to, String text) { }

    private final Network network;
    private final Map<Integer, Call> calls = new TreeMap<>();
    private final Map<Integer, Message> messages = new TreeMap<>();
    private final StringBuilder command = new StringBuilder();
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private int next = 1;

    public MobileSwitch(Network network) { this.network = network; }

    /** Power came on, or went: nobody is connected. */
    public void start() {
        command.setLength(0);
        output.reset();
        reset();
    }

    private void reset() {
        List.copyOf(calls.keySet()).forEach(id -> end(id, News.END, false));
        messages.clear();
        say("READY " + CALLS);
        network.status().forEach(this::say);
    }

    private int number() {
        int id = next;
        next = next % 99 + 1;
        return calls.containsKey(id) || messages.containsKey(id) ? number() : id;
    }

    // ---- Subscribers ----

    /** A subscriber wants to call. Returns false when all circuits are in use. */
    public boolean dial(String from, String digits) { return ask(new End(from, -1), digits); }

    private boolean ask(End from, String digits) {
        if (calls.size() >= CALLS || find(from.number) != null && !from.isLandline()) {
            return false;
        }
        int id = number();
        calls.put(id, new Call(from));
        say("CALL " + id + " " + (from.isLandline() ? "T" : "") + from.number + " " + digits);
        return true;
    }

    /** The one who is rung answers. */
    public void answer(String number) {
        Integer id = find(number);
        if (id != null && calls.get(id).state == State.RINGING && number.equals(calls.get(id).to.number)) {
            answered(id);
        }
    }

    private void answered(int id) {
        Call call = calls.get(id);
        call.state = State.TALKING;
        tell(call.from, News.TALKING);
        tell(call.to, News.TALKING);
        say("ANSWER " + id);
    }

    /** A subscriber hangs up, or is lost by the radio. */
    public void hangUp(String number) {
        Integer id = find(number);
        if (id != null) {
            Call call = calls.get(id);
            // Whoever refuses a call sounds busy.
            end(id, call.state == State.RINGING && number.equals(call.to.number) ? News.BUSY : News.END, true);
        }
    }

    /** Whom a subscriber talks to: a number, or the channel as T1; null while there is no conversation. */
    public String peer(String number) {
        Integer id = find(number);
        if (id == null || calls.get(id).state != State.TALKING) {
            return null;
        }
        Call call = calls.get(id);
        End other = number.equals(call.from.number) && !call.from.isLandline() ? call.to : call.from;
        return other.isLandline() ? "T" + (other.channel + 1) : other.number;
    }

    /** The subscriber at the other end of a channel of the trunk, or null. */
    public String subscriber(int channel) {
        for (Call call : calls.values()) {
            if (call.state == State.TALKING && call.from.channel == channel) {
                return call.to.number;
            }
            if (call.state == State.TALKING && call.to.channel == channel) {
                return call.from.number;
            }
        }
        return null;
    }

    /** Returns false when too many messages wait already. */
    public boolean message(String from, String to, String text) {
        if (messages.size() >= MESSAGES) {
            return false;
        }
        int id = number();
        messages.put(id, new Message(from, to, text));
        say("SMS " + id + " " + from + " " + to);
        return true;
    }

    public int calls() { return calls.size(); }

    private Integer find(String number) {
        for (var entry : calls.entrySet()) {
            Call call = entry.getValue();
            if (!call.from.isLandline() && call.from.number.equals(number)
                    || call.to != null && !call.to.isLandline() && call.to.number.equals(number)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private void tell(End end, News news) {
        Exchange exchange = network.exchange();
        if (!end.isLandline()) {
            network.tell(end.number, news);
        } else if (exchange != null) {
            exchange.farSays(end.channel, news);
        }
    }

    /** @param forCaller what the one who called hears if nobody has talked yet */
    private void end(int id, News forCaller, boolean report) {
        Call call = calls.remove(id);
        boolean talked = call.state == State.TALKING;
        tell(call.from, talked ? News.END : forCaller);
        if (call.to != null) {
            tell(call.to, News.END);
        }
        if (report) {
            say("END " + id);
        }
    }

    /** Call it every tick. */
    public void tick() {
        for (int id : List.copyOf(calls.keySet())) {
            Call call = calls.get(id);
            if (call != null && call.state == State.ASKED && ++call.age > PATIENCE) {
                end(id, News.ERROR, true);  // no program
            }
        }
    }

    // ---- The trunk to the exchange ----

    @Override
    public boolean dial(int channel, String caller, String digits) { return ask(new End(caller, channel), digits); }

    @Override
    public void connected(int channel) {
        calls.entrySet().stream().filter(e -> e.getValue().state == State.RINGING && e.getValue().to.channel == channel)
                .map(Map.Entry::getKey).findFirst().ifPresent(this::answered);
    }

    @Override
    public void released(int channel, News why) {
        for (int id : new ArrayList<>(calls.keySet())) {
            Call call = calls.get(id);
            if (call != null && (call.from.channel == channel || call.to != null && call.to.channel == channel)) {
                end(id, why, true);
            }
        }
    }

    /** The exchange is gone, and all calls over it. */
    public void trunkLost() {
        for (int channel = 0; channel < Exchange.CHANNELS; channel++) {
            released(channel, News.END);
        }
    }

    // ---- The computer ----

    public byte[] takeOutput() {
        byte[] bytes = output.toByteArray();
        output.reset();
        return bytes;
    }

    /** Reports something of its own accord, such as a tower without power. */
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

    private static int id(String[] words) {
        return words.length > 1 && words[1].matches("[0-9]{1,2}") ? Integer.parseInt(words[1]) : 0;
    }

    /** Returns null, or what is wrong. */
    private String obey(String[] words) {
        int id = id(words);
        switch (words[0]) {
            case "RESET" -> {
                reset();
                return null;
            }
            case "HELP" -> {
                say("RESET, STATUS, FIND number, RING call number, OUT call number, TONE call BUSY|ERROR|ABSENT|PAGED, SEND sms, DROP sms");
                return null;
            }
            case "STATUS" -> {
                network.status().forEach(this::say);
                calls.forEach((key, call) -> say("CALL " + key + " " + call.from.number + " "
                        + (call.to == null ? "-" : call.to.number) + " " + call.state));
                return null;
            }
            case "FIND" -> {
                String state = words.length == 2 ? network.find(words[1]) : "NONE";
                if (state == null) {
                    return "HLR";
                }
                say("HOME " + (words.length == 2 ? words[1] : "-") + " " + state);
                return null;
            }
            case "SEND", "DROP" -> {
                Message message = messages.get(id);
                if (message == null) {
                    return "SMS";
                }
                String problem = words[0].equals("DROP") ? null : network.store(message.from, message.to, message.text);
                messages.remove(id);
                return problem;
            }
            case "RING", "OUT", "TONE" -> {
                Call call = calls.get(id);
                if (call == null || call.state != State.ASKED) {
                    return "CALL";
                }
                if (words.length != 3) {
                    return "NUMBER";
                }
                return switch (words[0]) {
                    case "RING" -> ring(call, words[2]);
                    case "OUT" -> out(call, words[2]);
                    default -> {
                        News news = switch (words[2]) {
                            case "BUSY" -> News.BUSY;
                            case "ERROR" -> News.ERROR;
                            case "ABSENT" -> News.ABSENT;
                            case "PAGED" -> News.PAGED;
                            default -> null;
                        };
                        if (news == null) {
                            yield "TONE";
                        }
                        end(id, news, false);
                        yield null;
                    }
                };
            }
            default -> {
                return "COMMAND";
            }
        }
    }

    private String ring(Call call, String number) {
        String state = network.find(number);
        if (state == null) {
            return "HLR";
        }
        if (state.equals("NONE")) {
            return "NUMBER";
        }
        if (find(number) != null) {
            return "BUSY";
        }
        String problem = state.equals("ON") || state.equals("PAGER") ? network.ring(number, call.from.number) : "ABSENT";
        if (problem == null) {
            call.to = new End(number, -1);
            call.state = State.RINGING;
            tell(call.from, News.RINGING);
        }
        return problem;
    }

    private String out(Call call, String number) {
        Exchange exchange = network.exchange();
        if (exchange == null || call.from.isLandline()) {
            return "TRUNK";
        }
        int channel = exchange.incoming(number, call.from.number);
        if (channel < 0) {
            return "BUSY";
        }
        call.to = new End(number, channel);
        call.state = State.RINGING;
        tell(call.from, News.RINGING);
        return null;
    }
}
