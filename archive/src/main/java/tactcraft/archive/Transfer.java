package tactcraft.archive;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/** The other end of XFER.COM: see there for how files travel. Times are in ticks, 20 in a second. */
abstract class Transfer {
    enum State { RUNNING, DONE, FAILED }

    static final int BLOCK = 128, WINDOW = 8, SECOND = 20;

    /** Where frames go. */
    private final Consumer<byte[]> line;
    int session;
    State state = State.RUNNING;

    Transfer(Consumer<byte[]> line) { this.line = line; }

    State state() { return state; }

    void send(char type, int number, byte... data) { line.accept(Frames.write(new Frames.Message(type, session, number, data))); }

    abstract void receive(Frames.Message message);

    /** @param quiet whether everything it said is on its way */
    abstract void tick(boolean quiet);

    void stop() {
        if (state == State.RUNNING) {
            send('X', 0);
            state = State.FAILED;
        }
    }

    static int blocks(int size) { return (size + BLOCK - 1) / BLOCK; }

    /** A file with its name. */
    record Named(String name, byte[] content) { }

    static final class Sending extends Transfer {
        private static final int HELLO_AGAIN = 6 * SECOND, HELLOS = 20, TRIES = 10, LONGEST_PATIENCE = 60 * SECOND;

        private final List<Named> files;
        private int file, first, have, question, tries;
        private boolean greeting = true;
        private int waited, patience = 20 * SECOND, burst;

        Sending(Consumer<byte[]> line, List<Named> files, int session) {
            super(line);
            this.files = files;
            this.session = session & 0xFFFF;
            hello();
        }

        private byte[] content() { return files.get(file).content; }

        /** Bytes of this file that have arrived. */
        int done() { return Math.min(first * BLOCK, content().length); }

        private void hello() {
            byte[] data = new byte[18];
            int size = content().length;
            for (int i = 0; i < 4; i++) {
                data[i] = (byte) (size >> 8 * i);
            }
            byte[] name = files.get(file).name.getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(name, 0, data, 4, name.length);
            data[17] = (byte) (files.size() - 1 - file);  // how many follow
            send('H', 0, data);
            waited = 0;
        }

        @Override
        void receive(Frames.Message m) {
            if (state != State.RUNNING || m.session() != session) {
                return;
            }
            if (m.type() == 'X') {
                state = State.FAILED;
            } else if (m.type() == 'A' && m.data().length == 2 && m.number() <= blocks(content().length)
                    && (greeting || (m.data()[1] & 0xFF) == question)) {
                if (!greeting) {
                    patience = Math.min(LONGEST_PATIENCE, 2 * burst + 2 * SECOND);
                }
                greeting = false;
                if (m.number() >= first) {
                    first = m.number();
                    have = m.data()[0] & 0xFF;
                }
                burst();
            }
        }

        private void burst() {
            burst = waited = 0;
            int blocks = blocks(content().length);
            if (first >= blocks) {
                send('E', 0);
                send('E', 0);
                next();
                return;
            }
            for (int i = 0; i < WINDOW && first + i < blocks; i++) {
                if ((have >> i & 1) == 0) {
                    int at = (first + i) * BLOCK;
                    send('D', first + i, Arrays.copyOfRange(content(), at, Math.min(at + BLOCK, content().length)));
                }
            }
            tries = TRIES;
            ask();
        }

        private void ask() {
            question = question % 255 + 1;  // zero answers a hello
            send('P', question);
            waited = 0;
        }

        private void next() {
            if (++file == files.size()) {
                file--;
                state = State.DONE;
                return;
            }
            session = session + 1 & 0xFFFF;
            first = have = 0;
            tries = 0;
            greeting = true;
            patience = 20 * SECOND;
            hello();
        }

        @Override
        void tick(boolean quiet) {
            burst++;
            if (state != State.RUNNING || !quiet) {
                return;
            }
            waited++;
            if (greeting && waited >= HELLO_AGAIN) {
                if (++tries >= HELLOS) {
                    stop();
                } else {
                    hello();
                }
            } else if (!greeting && waited >= patience) {
                if (--tries <= 0) {
                    stop();
                } else {
                    ask();
                }
            }
        }
    }

    /** Takes one file. */
    static final class Receiving extends Transfer {
        private static final int SILENCE = 180 * SECOND, FAREWELL = 65 * SECOND;

        private final int largest;
        private String name;
        private byte[] content;
        private int first, have, waited;

        Receiving(Consumer<byte[]> line, int largest) {
            super(line);
            this.largest = largest;
        }

        boolean hasBegun() { return name != null; }

        Named file() { return new Named(name, content); }

        @Override
        void receive(Frames.Message m) {
            if (state != State.RUNNING) {
                return;
            }
            if (name == null) {
                if (m.type() == 'H') {
                    begin(m);
                }
                return;
            }
            if (m.session() != session) {
                return;
            }
            waited = 0;
            switch (m.type()) {
                case 'H' -> answer(0);
                case 'P' -> answer(m.number());
                case 'D' -> store(m);
                case 'E', 'X' -> state = isComplete() ? State.DONE : m.type() == 'X' ? State.FAILED : state;
                default -> { }
            }
        }

        private void begin(Frames.Message m) {
            byte[] data = m.data();
            if (data.length < 17) {
                return;
            }
            session = m.session();
            int size = Frames.word(data, 0) | Frames.word(data, 2) << 16;
            int end = 4;
            while (end < 17 && data[end] != 0) {
                end++;
            }
            String wanted = new String(data, 4, end - 4, StandardCharsets.ISO_8859_1);
            if (size < 0 || size > largest || !Program.isFileName(wanted)) {
                stop();
                return;
            }
            name = wanted;
            content = new byte[size];
            answer(0);
        }

        private boolean isComplete() { return first >= blocks(content.length); }

        private void answer(int question) { send('A', first, (byte) have, (byte) question); }

        private void store(Frames.Message m) {
            int at = m.number() * BLOCK, offset = m.number() - first;
            if (offset < 0 || offset >= WINDOW || at >= content.length || m.data().length != Math.min(BLOCK, content.length - at)) {
                return;
            }
            System.arraycopy(m.data(), 0, content, at, m.data().length);
            have |= 1 << offset;
            while ((have & 1) != 0) {
                have >>= 1;
                first++;
            }
        }

        @Override
        void tick(boolean quiet) {
            if (state == State.RUNNING && name != null && ++waited > (isComplete() ? FAREWELL : SILENCE)) {
                if (isComplete()) {
                    state = State.DONE;
                } else {
                    stop();
                }
            }
        }
    }
}
