package tactcraft.telephone;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The home register of a mobile network: who its subscribers are, and the messages that wait for them. */
public final class HomeRegister {
    public static final int MOST = 500, MOST_WAITING = 20;
    private static final int FIRST = 5001;

    public record Sms(String from, String text) { }

    /** What a subscriber has. Telephones of the first generation know nothing of messages, pagers know nothing else. */
    public enum Kind { PHONE, SIM, PAGER }

    public static final class Subscriber {
        private final UUID id;
        private final Kind kind;
        private String number;
        private boolean barred;
        private final List<Sms> waiting = new ArrayList<>();

        public Subscriber(UUID id, String number, Kind kind, boolean barred, List<Sms> waiting) {
            this.id = id;
            this.number = number;
            this.kind = kind;
            this.barred = barred;
            this.waiting.addAll(waiting);
        }

        public UUID id() { return id; }

        public String number() { return number; }

        public Kind kind() { return kind; }

        public boolean isBarred() { return barred; }

        public List<Sms> waiting() { return waiting; }
    }

    private final Map<UUID, Subscriber> subscribers = new LinkedHashMap<>();
    private String name = "SOTA";

    /** What telephones show. */
    public String name() { return name; }

    public void setName(String name) { this.name = name; }

    public Collection<Subscriber> all() { return subscribers.values(); }

    public void add(Subscriber subscriber) { subscribers.put(subscriber.id, subscriber); }

    public void clear() { subscribers.clear(); }

    public Subscriber get(UUID id) { return subscribers.get(id); }

    public Subscriber find(String number) {
        return subscribers.values().stream().filter(s -> s.number.equals(number)).findFirst().orElse(null);
    }

    /** A new subscriber with the next free number, or null when the register is full. */
    public Subscriber issue(Kind kind) {
        if (subscribers.size() >= MOST) {
            return null;
        }
        int number = FIRST;
        while (find(String.valueOf(number)) != null) {
            number++;
        }
        Subscriber subscriber = new Subscriber(UUID.randomUUID(), String.valueOf(number), kind, false, List.of());
        add(subscriber);
        return subscriber;
    }

    /** Returns null, or why the message cannot be kept. */
    public String store(String from, String to, String text) {
        Subscriber subscriber = find(to);
        if (subscriber == null) {
            return "NUMBER";
        }
        if (subscriber.kind == Kind.PHONE) {
            return "NOTEXT";
        }
        if (subscriber.waiting.size() >= MOST_WAITING) {
            return "FULL";
        }
        subscriber.waiting.add(new Sms(from, text));
        return null;
    }

    /**
     * Does a command of the operator.
     *
     * @param words of the line, in capitals
     * @return the answer, or null for an unknown command
     */
    public String command(String[] words) {
        Subscriber who = words.length > 1 ? find(words[1]) : null;
        switch (words[0]) {
            case "HELP", "?" -> {
                return """
                        LIST [from]        subscribers, twenty at a time
                        NUM number number  gives a subscriber another number
                        BAR number         keeps somebody out. UNBAR lets them in
                        DEL number         forgets a subscriber; the card is dead then
                        NAME text          what telephones show, up to 10 letters
                        New subscribers: click the rack with a SIM card, a telephone
                        of the first generation or a pager.""".replace("\n", "\r\n");
            }
            case "NAME" -> {
                String text = String.join(" ", List.of(words).subList(1, words.length));
                if (text.isEmpty() || text.length() > 10) {
                    return "? 1 to 10 letters";
                }
                name = text;
                return "OK";
            }
            case "LIST" -> {
                StringBuilder out = new StringBuilder("Network " + name + ", " + subscribers.size() + " subscribers");
                subscribers.values().stream().filter(s -> words.length < 2 || s.number.compareTo(words[1]) >= 0)
                        .sorted((a, b) -> a.number.compareTo(b.number)).limit(20)
                        .forEach(s -> out.append("\r\n").append(String.format("%-8s", s.number)).append(String.format("%-7s", s.kind.name().toLowerCase(java.util.Locale.ROOT)))
                                .append(s.barred ? "barred  " : "").append(s.waiting.isEmpty() ? "" : s.waiting.size() + " messages wait"));
                return out.toString();
            }
            case "NUM" -> {
                if (who == null) {
                    return "? No such number";
                }
                if (words.length < 3 || !words[2].matches("[1-9][0-9]{3}")) {
                    return "? The new number needs 4 digits";
                }
                if (find(words[2]) != null) {
                    return "? Taken";
                }
                who.number = words[2];
                return "OK";
            }
            case "BAR", "UNBAR", "DEL" -> {
                if (who == null) {
                    return "? No such number";
                }
                if (words[0].equals("DEL")) {
                    subscribers.remove(who.id);
                } else {
                    who.barred = words[0].equals("BAR");
                }
                return "OK";
            }
            default -> {
                return null;
            }
        }
    }
}
