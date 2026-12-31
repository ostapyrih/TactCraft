package tactcraft.console;

import java.nio.ByteBuffer;

/** Goes through all that a console remembers, to write it down or to put it back. Each part has only one method for both. */
abstract class State {
    abstract int of(int value);

    abstract long of(long value);

    abstract void of(byte[] values);

    final boolean of(boolean value) { return of(value ? 1 : 0) != 0; }

    final void of(int[] values) {
        for (int i = 0; i < values.length; i++) {
            values[i] = of(values[i]);
        }
    }

    static final class Writer extends State {
        private ByteBuffer to = ByteBuffer.allocate(24 * 1024);

        private ByteBuffer room(int size) {
            if (to.remaining() < size) {
                to = ByteBuffer.allocate(to.capacity() * 2 + size).put(to.flip());
            }
            return to;
        }

        @Override
        int of(int value) {
            room(4).putInt(value);
            return value;
        }

        @Override
        long of(long value) {
            room(8).putLong(value);
            return value;
        }

        @Override
        void of(byte[] values) { room(values.length).put(values); }

        byte[] bytes() { return java.util.Arrays.copyOf(to.array(), to.position()); }
    }

    static final class Reader extends State {
        private final ByteBuffer from;

        Reader(byte[] from) { this.from = ByteBuffer.wrap(from); }

        @Override
        int of(int value) { return from.getInt(); }

        @Override
        long of(long value) { return from.getLong(); }

        @Override
        void of(byte[] values) { from.get(values); }

        boolean isAtEnd() { return !from.hasRemaining(); }
    }
}
