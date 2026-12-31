package tactcraft.mod.client;

import java.util.ArrayDeque;
import tactcraft.emulator.Adpcm;
import tactcraft.emulator.FmSynth;
import tactcraft.mod.network.CardSoundPayload;

/**
 * Makes the sound of one sound card: a synthesizer that is told the same as the real one, and recordings.
 * Knows nothing of the game's sound engine. Filled by the client thread, emptied by the sound thread.
 */
public final class CardMixer {
    public static final int RATE = FmSynth.RATE;
    private static final int TICK = RATE / 20;
    /** Everything is played this much later than it arrives, which hides an uneven network. */
    private static final int LEAD = TICK * 2;
    private static final int MAX_LEAD = TICK * 8;
    private static final int MAX_PENDING = 20_000;
    /** Recordings that wait longer than this have fallen behind. */
    private static final double MAX_WAITING_SECONDS = 0.6;
    /** A tune seldom uses all nine voices, but a recording is mostly as loud as it can be. */
    private static final float MUSIC = 2, RECORDINGS = 0.7F;
    private static final float GAIN = 1.4F, SMOOTH = 0.002F, FADE = 0.995F;
    /** So long without any sound it can be put away. */
    private static final int SILENT_SAMPLES = RATE * 3;

    private record Write(long time, int register, int value) { }

    private record Recording(long time, int rate, short[] samples) {
        double seconds() { return (double) samples.length / rate; }
    }

    private final ArrayDeque<Write> writes = new ArrayDeque<>();
    private final ArrayDeque<Recording> recordings = new ArrayDeque<>();
    private FmSynth synth = new FmSynth();
    private long now, origin, quietSince;
    private boolean synced;
    private double position;
    private float loudness, level, recorded;

    public synchronized void receive(CardSoundPayload payload) {
        long time = origin + (long) payload.tick() * TICK;
        if (!synced || time < now || time > now + MAX_LEAD) {
            origin = now + LEAD - (long) payload.tick() * TICK;
            time = now + LEAD;
            synced = true;
        }
        if (payload.registers().length > 0) {
            writes.clear();
            recordings.clear();
            position = 0;
            synth = new FmSynth();
            for (int i = 0; i < payload.registers().length; i++) {
                synth.write(i, payload.registers()[i] & 0xFF);
            }
        }
        for (int write : payload.writes()) {
            writes.add(new Write(time + (long) (write >>> 16) * RATE / 1000, write >> 8 & 0xFF, write & 0xFF));
        }
        for (CardSoundPayload.Recording recording : payload.recordings()) {
            if (recording.rate() > 0) {
                recordings.add(new Recording(time + (long) recording.delayMillis() * RATE / 1000, recording.rate(),
                        Adpcm.unpack(recording.packed(), recording.samples())));
            }
        }
        if (writes.size() > MAX_PENDING) {  // nobody is listening, so nothing takes them away
            writes.forEach(write -> synth.write(write.register, write.value));
            writes.clear();
            recordings.clear();
            synced = false;
        }
        while (recordings.stream().mapToDouble(Recording::seconds).sum() > MAX_WAITING_SECONDS) {
            recordings.poll();
            position = 0;
        }
        quietSince = now;
    }

    /** @param value from 0 to 1 */
    public synchronized void setLoudness(float value) { loudness = value; }

    /** Whether nothing has sounded for a while. */
    public synchronized boolean isSilent() { return writes.isEmpty() && recordings.isEmpty() && now - quietSince > SILENT_SAMPLES; }

    public synchronized void render(float[] out) {
        for (int i = 0; i < out.length; i++, now++) {
            while (!writes.isEmpty() && writes.peek().time <= now) {
                Write write = writes.poll();
                synth.write(write.register, write.value);
            }
            float sum = synth.next() * MUSIC + recording() * RECORDINGS;
            if (Math.abs(sum) > 1e-4F) {
                quietSince = now;
            }
            level += (loudness - level) * SMOOTH;
            out[i] = (float) Math.tanh(sum * level * GAIN);
        }
    }

    private float recording() {
        Recording first = recordings.peek();
        if (first == null || position == 0 && first.time > now) {
            return recorded *= FADE;
        }
        int at = (int) position;
        short[] samples = first.samples;
        float part = (float) (position - at), next = at + 1 < samples.length ? samples[at + 1] : samples[at];
        recorded = (samples[at] * (1 - part) + next * part) / 32768;
        position += (double) first.rate / RATE;
        if (position >= samples.length) {
            // The next piece goes on where this one ends, even when it should begin a moment later or earlier.
            position -= samples.length;
            recordings.poll();
            Recording following = recordings.peek();
            position = following == null || following.time > now + TICK / 2 ? 0 : Math.max(position, 1e-9);
        }
        return recorded;
    }
}
