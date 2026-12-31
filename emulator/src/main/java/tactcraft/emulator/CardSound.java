package tactcraft.emulator;

import java.util.List;

/**
 * What a sound card did during one tick. Music travels as writes to its synthesizer, which the listener has to
 * imitate with {@link FmSynth}; recordings travel as samples.
 *
 * @param writes to the synthesizer, in order: milliseconds within the tick in the upper half, register, value
 * @param pieces recorded sound, in order
 */
public record CardSound(int[] writes, List<Piece> pieces) {
    public static final CardSound NONE = new CardSound(new int[0], List.of());

    /** @param delayMillis within the tick @param samples unsigned, 80h is silence */
    public record Piece(int delayMillis, int rate, byte[] samples) { }

    public boolean isEmpty() { return writes.length == 0 && pieces.isEmpty(); }

    public static int write(int millis, int register, int value) { return millis << 16 | register << 8 | value; }
}
