package tactcraft.archive;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * The serial port of an archive: a menu for people and XFER for files, one caller at a time. It behaves like a bulletin
 * board at a telephone modem and answers call signs at a radio modem.
 */
public final class ArchivePort {
    /** What the cable leads to. */
    public enum Kind { NOTHING, COMPUTER, TELEPHONE, RADIO }

    /** Its call sign. */
    public static final String CALL = "ARCHIV";
    private static final int SECOND = Transfer.SECOND;
    private static final int PATIENCE = 5 * 60 * SECOND, SETUP_AGAIN = 5 * SECOND, SETTLE = SECOND, HANG_UP = SECOND;
    /** After a transfer the other side needs a moment to return to its terminal. */
    private static final int RETURN = 3 * SECOND, BEFORE_SENDING = 2 * SECOND;
    private static final int LONGEST_LINE = 70, PAGE = 14, RADIO_PAGE = 6;

    private enum Step { MENU, NAME, PASSWORD, TITLE, AUTHOR, NEEDS, NEW_PASSWORD, FILES, DELETE }

    private final Library library;
    private final LongSupplier clock;
    private final BooleanSupplier takesPrograms;

    private Kind kind = Kind.NOTHING;
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final Frames frames = new Frames();
    private final StringBuilder line = new StringBuilder();
    private final StringBuilder answer = new StringBuilder();
    private boolean modemReady;
    /** Ticks since it was asked to get ready, since the last character, and until something goes on. */
    private int asked, silence, rest, hangingUp;
    /** Whether somebody is there. */
    private boolean session;
    /** On the radio: with whom. */
    private String caller;

    private Step step = Step.MENU;
    private Transfer transfer;
    private Runnable afterRest;
    // A program that somebody is sending
    private String name, title, author, needs, password;
    private final Map<String, byte[]> files = new TreeMap<>();

    /** @param clock milliseconds since 1970 */
    public ArchivePort(Library library, LongSupplier clock, BooleanSupplier takesPrograms) {
        this.takesPrograms = takesPrograms;
        this.library = library;
        this.clock = clock;
    }

    public boolean isBusy() { return session; }

    public boolean isSending() { return transfer instanceof Transfer.Sending; }

    /** False for a moment to make a modem hang up. */
    public boolean isReady() { return hangingUp == 0; }

    /** Forgets whoever is there, as without power. */
    public void reset() {
        end();
        out.reset();
        modemReady = false;
        asked = SETUP_AGAIN;
        hangingUp = 0;
    }

    private void end() {
        session = false;
        caller = null;
        transfer = null;
        afterRest = null;
        rest = 0;
        frames.reset();
        line.setLength(0);
        toMenu();
    }

    private void toMenu() {
        step = Step.MENU;
        files.clear();
        name = title = author = needs = password = null;
    }

    /**
     * Call it every tick.
     *
     * @param next what is at the other end now, NOTHING also for a modem without power
     * @param carrier whether a telephone modem is connected
     */
    public void tick(Kind next, boolean carrier) {
        if (next != kind) {
            reset();
            kind = next;
        }
        if (hangingUp > 0) {
            hangingUp--;
            return;
        }
        if (kind == Kind.NOTHING) {
            return;
        }
        if (kind == Kind.TELEPHONE && session && !carrier) {
            end();
            out.reset();
            modemReady = false;  // it has put a message into its answers
            asked = SETUP_AGAIN - SECOND;
        }
        if (!session) {
            if (kind == Kind.TELEPHONE && carrier) {
                begin(null);
            } else if (kind != Kind.COMPUTER && !modemReady && ++asked >= SETUP_AGAIN) {
                setUp();
            }
            return;
        }
        if (rest > 0 && out.size() == 0 && --rest == 0) {
            Runnable next1 = afterRest;
            afterRest = null;
            if (next1 != null) {
                next1.run();
            }
        }
        silence = isTransferring() ? 0 : silence + 1;
        if (transfer != null) {
            transfer.tick(out.size() == 0);
            check();
        }
        if (silence > PATIENCE) {
            silence = 0;
            transfer = null;
            say("\nNobody there?\n");
            goodbye();
        }
    }

    /** Not while it waits for a file that somebody might send. */
    private boolean isTransferring() { return transfer != null && !(transfer instanceof Transfer.Receiving r && !r.hasBegun()); }

    private void setUp() {
        asked = 0;
        line.setLength(0);
        frames.reset();
        if (kind == Kind.TELEPHONE) {
            raw("ATZ\rATE0V1Q0&D2S0=1\r");
        } else {
            raw("\3KISS ON\rRESTART\r");
            modemReady = true;
        }
    }

    private void begin(String who) {
        end();
        session = true;
        caller = who;
        silence = 0;
        if (kind != Kind.RADIO) {
            rest = kind == Kind.TELEPHONE ? SETTLE : 1;
            afterRest = () -> {
                say("\n=== ENDER ARCHIVE ===\nPrograms by players: " + library.programs().size() + "\n");
                help();
                prompt();
            };
        }
    }

    private void goodbye() {
        say("Goodbye!\n");
        if (kind == Kind.TELEPHONE) {
            rest = 2 * SECOND;
            afterRest = () -> hangingUp = HANG_UP;
            step = Step.MENU;
        } else {
            end();
        }
    }

    // ---- Characters ----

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

    private void raw(String text) { out.writeBytes(text.getBytes(StandardCharsets.ISO_8859_1)); }

    /** Text for people; on the radio, a packet for each line. */
    private void say(String text) {
        if (kind != Kind.RADIO) {
            raw(text.replace("\n", "\r\n"));
            return;
        }
        for (String part : text.split("\n")) {
            if (!part.isBlank()) {
                out.writeBytes(Frames.text(CALL, caller, part.strip()));
            }
        }
    }

    private void prompt() {
        if (kind != Kind.RADIO) {
            raw("\r\n> ");
        }
    }

    public void receive(byte[] characters) {
        for (byte b : characters) {
            receive(b & 0xFF);
        }
    }

    private void receive(int value) {
        boolean framed = frames.isPart(value);
        byte[] frame = frames.take(value);
        if (frame != null) {
            received(frame);
        }
        if (framed || kind == Kind.RADIO) {
            return;
        }
        if (!session) {
            idle(value);
        } else if (transfer instanceof Transfer.Sending sending) {
            if (value == 27) {  // Esc. XFER.COM itself says Ctrl+C when it starts.
                sending.stop();
                check();
            }
        } else if (rest == 0 && !isTransferring()) {
            type(value);
        }
    }

    private void idle(int value) {
        if (kind == Kind.TELEPHONE) {
            answer.append((char) value);
            if (answer.toString().endsWith("OK\r")) {
                modemReady = true;
            }
            if (value == '\r') {
                answer.setLength(0);
            }
        } else if (kind == Kind.COMPUTER && value == '\r') {
            begin(null);
        }
    }

    private void type(int value) {
        silence = 0;
        boolean hidden = step == Step.PASSWORD || step == Step.NEW_PASSWORD || step == Step.DELETE;
        if (value == '\r') {
            String entered = line.toString().strip();
            line.setLength(0);
            // XFER SEND wakes a radio modem before its first frame, in case there is one.
            if (step == Step.FILES && (entered.endsWith("KISS ON") || entered.equals("RESTART"))) {
                return;
            }
            raw("\r\n");
            command(entered);
        } else if ((value == 8 || value == 127) && !line.isEmpty()) {
            line.setLength(line.length() - 1);
            raw("\b \b");
        } else if (value >= ' ' && value < 127 && line.length() < LONGEST_LINE) {
            line.append((char) value);
            if (step != Step.FILES) {
                raw(hidden ? "*" : String.valueOf((char) value));
            }
        }
    }

    private void received(byte[] frame) {
        if (frame.length == 1 && frame[0] == -1) {  // XFER has finished
            if (rest > 0 && transfer == null) {
                rest = Math.min(rest, SECOND / 2);
            }
            return;
        }
        Frames.Message message = Frames.read(frame);
        if (message != null) {
            if (transfer != null) {
                transfer.receive(message);
                check();
            }
        } else if (kind == Kind.RADIO && !isTransferring()) {
            heard(Frames.sender(frame), frame);
        }
    }

    /** Somebody has said something on the radio. */
    private void heard(String who, byte[] frame) {
        if (who == null || who.equals(CALL)) {
            return;
        }
        String text = Frames.line(frame).strip();
        boolean called = text.toUpperCase(Locale.ROOT).matches("ARCHIVE?\\b.*");
        if (session && !who.equals(caller)) {
            if (called) {
                out.writeBytes(Frames.text(CALL, who, "Busy with " + caller + ". Try again soon."));
            }
            return;
        }
        // Only an answer to a question may come without our name.
        if (!called && (!session || step == Step.MENU)) {
            return;
        }
        if (!session) {
            begin(who);
        }
        silence = 0;
        command(called ? text.replaceFirst("\\S+\\s*", "") : text);
    }

    // ---- Commands ----

    private void help() {
        say("LIST, NEW, FIND word     what there is\n"
                + "INFO name                about a program\n"
                + "GET name [file]          take it\n"
                + "PUT                      give one\n"
                + "DELETE name              only your own\n"
                + "BYE\n");
        if (kind == Kind.RADIO) {
            say("Begin each command with ARCHIVE");
        }
    }

    private void command(String entered) {
        if (step != Step.MENU) {
            if (entered.isEmpty() && step != Step.FILES) {
                say("Never mind.\n");
                toMenu();
                prompt();
            } else {
                answer(entered);
            }
            return;
        }
        String[] words = entered.toUpperCase(Locale.ROOT).split("\\s+");
        String argument = words.length > 1 ? words[1] : "";
        switch (words[0]) {
            case "" -> {
                if (kind == Kind.RADIO) {
                    help();
                }
            }
            case "HELP", "?" -> help();
            case "LIST" -> list(List.copyOf(library.programs()), argument, "LIST");
            case "NEW" -> list(library.newest(), argument, "NEW");
            case "FIND" -> list(argument.isEmpty() ? List.of() : library.find(argument), "", "");
            case "INFO" -> info(argument);
            case "GET" -> get(argument, words.length > 2 ? words[2] : null);
            case "PUT" -> {
                if (!takesPrograms.getAsBoolean()) {
                    say("This archive takes no programs.\n");
                    prompt();
                    return;
                }
                say("An empty line stops.\nName of the program, up to 8 letters: ");
                step = Step.NAME;
                return;
            }
            case "DELETE" -> {
                if (library.get(argument) != null) {
                    name = argument;
                    step = Step.DELETE;
                    say("Password: ");
                    return;
                }
                unknown();
            }
            case "BYE", "QUIT", "EXIT" -> {
                goodbye();
                return;
            }
            default -> say("I do not know this word. HELP shows all.\n");
        }
        if (transfer == null && afterRest == null) {
            prompt();
        }
    }

    private void unknown() { say("There is no such program.\n"); }

    private void list(List<Program> programs, String page, String command) {
        if (programs.isEmpty()) {
            say("Nothing.\n");
            return;
        }
        int size = kind == Kind.RADIO ? RADIO_PAGE : PAGE, pages = (programs.size() + size - 1) / size;
        int number = page.matches("\\d{1,4}") ? Math.clamp(Integer.parseInt(page), 1, pages) : 1;
        StringBuilder text = new StringBuilder();
        for (Program p : programs.subList((number - 1) * size, Math.min(number * size, programs.size()))) {
            text.append(String.format("%-9s", p.name())).append(p.title()).append('\n');
        }
        if (number < pages) {
            text.append(command.isEmpty() ? "And more: use a longer word.\n" : "Page " + number + " of " + pages + ", next: " + command + " " + (number + 1) + "\n");
        }
        say(text.toString());
    }

    private void info(String which) {
        Program p = library.get(which);
        if (p == null) {
            unknown();
            return;
        }
        StringBuilder text = new StringBuilder(p.name() + ": " + p.title() + "\nBy " + p.author() + ", version " + p.version() + ", "
                + Instant.ofEpochMilli(p.changed()).atZone(ZoneOffset.UTC).toLocalDate() + "\nNeeds " + p.needs() + "\n");
        p.files().forEach((file, size) -> text.append(String.format("  %-13s%d%n", file, size).replace("\r", "")));
        say(text.toString());
    }

    private void get(String which, String file) {
        Program p = library.get(which);
        if (p == null) {
            unknown();
            return;
        }
        if (file != null && !p.files().containsKey(file)) {
            say("It has no such file.\n");
            return;
        }
        List<Transfer.Named> wanted = new ArrayList<>();
        try {
            for (String each : file == null ? p.files().keySet() : List.of(file)) {
                wanted.add(new Transfer.Named(each, library.read(p, each)));
            }
        } catch (IOException e) {
            say("The archive cannot read it.\n");
            return;
        }
        int size = wanted.stream().mapToInt(f -> f.content().length).sum();
        say(wanted.size() + (wanted.size() == 1 ? " file, " : " files, ") + size + " bytes.\nStart XFER GET now. In COMM press Alt+R. Esc stops.\n");
        rest = BEFORE_SENDING;
        afterRest = () -> transfer = new Transfer.Sending(out::writeBytes, wanted, ThreadLocalRandom.current().nextInt(0x10000));
    }

    private void answer(String entered) {
        switch (step) {
            case NAME -> {
                name = entered.toUpperCase(Locale.ROOT);
                Program old = library.get(name);
                if (!Program.isName(name)) {
                    say("Only letters, digits, - and _. Name: ");
                } else if (old != null) {
                    step = Step.PASSWORD;
                    say("It is here already. To replace it, your password: ");
                } else {
                    step = Step.TITLE;
                    say("One line about it: ");
                }
            }
            case PASSWORD -> {
                if (!library.isOwner(name, entered)) {
                    wrong();
                    return;
                }
                Program old = library.get(name);
                title = old.title();
                author = old.author();
                needs = old.needs();
                askFiles();
            }
            case TITLE -> {
                if (!isGood(entered, Program.TITLE_LENGTH)) {
                    return;
                }
                title = entered;
                step = Step.AUTHOR;
                say("Your name: ");
            }
            case AUTHOR -> {
                if (!isGood(entered, Program.AUTHOR_LENGTH)) {
                    return;
                }
                author = entered;
                step = Step.NEEDS;
                say("What does it need, as in XT, CGA: ");
            }
            case NEEDS -> {
                if (!isGood(entered, Program.NEEDS_LENGTH)) {
                    return;
                }
                needs = entered;
                step = Step.NEW_PASSWORD;
                say("A password, to change it later. Never use a real one here: " + (kind == Kind.RADIO ? "Everybody hears it!" : ""));
            }
            case NEW_PASSWORD -> {
                password = entered;
                askFiles();
            }
            case FILES -> {
                if (entered.isEmpty()) {
                    publish();
                }
            }
            case DELETE -> {
                if (!library.isOwner(name, entered)) {
                    wrong();
                    return;
                }
                try {
                    library.remove(name);
                    say("Deleted.\n");
                } catch (IOException e) {
                    say("The archive cannot delete it.\n");
                }
                toMenu();
                prompt();
            }
            default -> { }
        }
    }

    private boolean isGood(String text, int longest) {
        if (Program.isText(text, longest)) {
            return true;
        }
        say("Up to " + longest + " letters: ");
        return false;
    }

    private void wrong() {
        say("That is not right.\n");
        toMenu();
        rest = 2 * SECOND;  // guessing takes time
        afterRest = this::prompt;
    }

    private void askFiles() {
        step = Step.FILES;
        say("Send a file now with XFER SEND. In COMM press Alt+S.\n");
        listen();
    }

    private void listen() {
        long left = Library.LARGEST_PROGRAM - files.values().stream().mapToLong(f -> f.length).sum();
        transfer = new Transfer.Receiving(out::writeBytes, (int) left);
    }

    /** Goes on when a transfer has ended. */
    private void check() {
        if (transfer == null || transfer.state() == Transfer.State.RUNNING) {
            return;
        }
        boolean done = transfer.state() == Transfer.State.DONE;
        Transfer ended = transfer;
        transfer = null;
        rest = kind == Kind.RADIO ? 1 : RETURN;
        if (ended instanceof Transfer.Receiving receiving) {
            if (done) {
                files.put(receiving.file().name(), receiving.file().content());
            }
            afterRest = () -> {
                say("\n" + (done ? "Got " + receiving.file().name() + ", " + receiving.file().content().length + " bytes."
                        : "The file did not come, or its name or size is not allowed.")
                        + "\nSend another one, or " + (kind == Kind.RADIO ? "say ARCHIVE" : "press Enter") + " when that was all.\n");
                if (files.size() < Library.MOST_FILES) {
                    listen();
                }
            };
        } else {
            afterRest = () -> {
                say(done ? "\nSent.\n" : "\nIt was not sent.\n");
                prompt();
            };
        }
    }

    private void publish() {
        transfer = null;
        if (files.isEmpty()) {
            say("Never mind.\n");
        } else {
            try {
                Program p = library.publish(name, title, author, needs, clock.getAsLong(), Map.copyOf(files), password);
                say("Thank you! " + p.name() + " version " + p.version() + " is in the archive.\n");
            } catch (Library.Refusal e) {
                say(e.getMessage() + "\n");
            } catch (IOException e) {
                say("The archive cannot store it.\n");
            }
        }
        toMenu();
        prompt();
    }
}
