package tactcraft.mod.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.function.Function;
import tactcraft.emulator.HeadMove;
import tactcraft.mod.network.SoundPayload;

/**
 * Makes the sound of one computer out of short recordings, following what the machine really does.
 * Knows nothing of the game's sound engine. Filled by the client thread, emptied by the sound thread.
 */
public final class ComputerMixer {
    public static final int RATE = 44100;
    private static final int TICK = RATE / 20;
    /** Events are played this much later than they arrive, which hides an uneven network. */
    private static final int LEAD = TICK;
    private static final int MAX_LEAD = TICK * 6;
    private static final int MAX_PENDING = 256;
    private static final int MAX_VOICES = 64;
    private static final int CROSSFADE = RATE * 3 / 100;
    private static final float FAN = 0.15F, FLOPPY_MOTOR = 0.27F, FLOPPY_STEP = 0.4F, DISK_MOTOR = 0.15F,
            DISK_STEP = 0.3F, DISK_SEEK = 0.25F, SPEAKER = 0.2F;
    // The pace of the emulated drives: see DiskController.
    private static final double FLOPPY_STEP_SECONDS = 0.006, DISK_SEEK_SECONDS = 0.003, DISK_TRACK_SECONDS = 0.0002;
    private static final double AUDIBLE_SEEK_SECONDS = 0.01;

    private record Event(long time, long order, Runnable action) { }

    private final PriorityQueue<Event> pending =
            new PriorityQueue<>(Comparator.comparingLong(Event::time).thenComparingLong(Event::order));
    private final List<Voice> voices = new ArrayList<>();
    private final Random random = new Random();
    private final Spinner[] floppies = new Spinner[2];
    private final Spinner hardDisk;
    private final Fan fan;
    private final Speaker speaker = new Speaker();
    private final float[][] floppySteps, diskSteps;
    private final float[] diskSeek;
    private int lastStep;
    private long now, orders, origin;
    private boolean synced;
    private float hum = 1;
    private boolean on;

    /** @param clips finds a recording by its name, as samples from -1 to 1 */
    public ComputerMixer(Function<String, float[]> clips) {
        for (int i = 0; i < floppies.length; i++) {
            floppies[i] = new Spinner(clips.apply("floppy_motor_start"), loop(clips.apply("floppy_motor_loop")),
                    clips.apply("floppy_motor_stop"));
        }
        hardDisk = new Spinner(clips.apply("hdd_spin_up"), loop(clips.apply("hdd_spin_loop")), clips.apply("hdd_spin_down"));
        fan = new Fan(loop(clips.apply("pc_fan_loop")));
        floppySteps = variants(clips, "floppy_step_");
        diskSteps = variants(clips, "hdd_step_");
        diskSeek = loop(clips.apply("hdd_seek_loop"));
    }

    private static float[][] variants(Function<String, float[]> clips, String name) {
        return new float[][] {clips.apply(name + 1), clips.apply(name + 2), clips.apply(name + 3)};
    }

    /** Hides the seam: the end of the recording is blended into its beginning. */
    private static float[] loop(float[] clip) {
        int blend = Math.min(735, clip.length / 4);  // one period of the 60 Hz hum
        float[] loop = java.util.Arrays.copyOf(clip, clip.length - blend);
        for (int i = 0; i < blend; i++) {
            float mix = (float) i / blend;
            loop[i] = clip[i] * mix + clip[loop.length + i] * (1 - mix);
        }
        return loop;
    }

    // ---- Client thread ----

    public synchronized void receive(SoundPayload payload) {
        long time = origin + (long) payload.tick() * TICK;
        if (!synced || time < now || time > now + MAX_LEAD) {
            origin = now + LEAD - (long) payload.tick() * TICK;
            time = now + LEAD;
            synced = true;
        }
        SoundPayload.State state = payload.state();
        on = state.on();
        int age = payload.ticksOn() * TICK;
        at(time, () -> {
            fan.on = state.on();
            hardDisk.turn(state.hardDisk(), age);
            for (int i = 0; i < floppies.length; i++) {
                floppies[i].turn((state.motors() >> i & 1) != 0, 0);
            }
            speaker.hz = state.speakerHz();
        });
        for (HeadMove move : payload.moves()) {
            long start = time + move.delayMillis() * (long) RATE / 1000;
            if (move.hardDisk()) {
                seekHardDisk(start, move.cylinders());
            } else {
                for (int i = 0; i < Math.min(move.cylinders(), 80); i++) {
                    at(start + (long) (i * FLOPPY_STEP_SECONDS * RATE), () -> play(step(floppySteps), FLOPPY_STEP));
                }
            }
        }
        if (pending.size() > MAX_PENDING) {
            skip();
        }
    }

    private void seekHardDisk(long start, int cylinders) {
        double seconds = DISK_SEEK_SECONDS + DISK_TRACK_SECONDS * cylinders;
        at(start, () -> play(step(diskSteps), DISK_STEP));
        if (seconds > AUDIBLE_SEEK_SECONDS && diskSeek.length > 0) {
            int length = (int) (seconds * RATE);
            at(start, () -> voices.add(new Voice(diskSeek, DISK_SEEK, length)));
            at(start + length, () -> play(step(diskSteps), DISK_STEP));
        }
    }

    private void at(long time, Runnable action) {
        pending.add(new Event(time, orders++, action));
    }

    /** Nobody is listening, so nothing takes events away. Keep only their effect. */
    private void skip() {
        for (Event event; (event = pending.poll()) != null; ) {
            event.action.run();
        }
        voices.clear();
        synced = false;
    }

    /** Volume of the constant noise of the fan and the hard disk; it carries less far than the rest. */
    public synchronized void setHum(float value) { hum = value; }

    /** Whether the computer is off and its last sound has died away. */
    public synchronized boolean isFinished() {
        return !on && pending.isEmpty() && voices.isEmpty() && fan.speed == 0 && hardDisk.isSilent()
                && floppies[0].isSilent() && floppies[1].isSilent();
    }

    // ---- Sound thread ----

    public synchronized void render(float[] out) {
        for (int i = 0; i < out.length; i++, now++) {
            while (!pending.isEmpty() && pending.peek().time <= now) {
                pending.poll().action.run();
            }
            float sum = hum * (FAN * fan.next() + DISK_MOTOR * hardDisk.next()) + SPEAKER * speaker.next()
                    + FLOPPY_MOTOR * (floppies[0].next() + floppies[1].next());
            for (int v = voices.size() - 1; v >= 0; v--) {
                Voice voice = voices.get(v);
                sum += voice.next();
                if (voice.position >= voice.length) {
                    voices.remove(v);
                }
            }
            out[i] = Math.clamp(sum, -1F, 1F);
        }
    }

    private void play(float[] clip, float gain) {
        if (clip.length > 0 && voices.size() < MAX_VOICES) {
            voices.add(new Voice(clip, gain, clip.length));
        }
    }

    /** A random variant, but never the same twice in a row. */
    private float[] step(float[][] variants) {
        lastStep = (lastStep + 1 + random.nextInt(variants.length - 1)) % variants.length;
        return variants[lastStep];
    }

    /** One recording played once, or repeated up to a length. */
    private static final class Voice {
        private final float[] clip;
        private final float gain;
        private final int length;
        private int position;

        Voice(float[] clip, float gain, int length) {
            this.clip = clip;
            this.gain = gain;
            this.length = length;
        }

        float next() { return clip[position++ % clip.length] * gain; }
    }

    /** A motor: it speeds up, turns and runs down. */
    private static final class Spinner {
        private final float[] start, loop, stop;
        private boolean on;
        private int startAt, loopAt, stopAt;
        private float startLevel, loopLevel;

        Spinner(float[] start, float[] loop, float[] stop) {
            this.start = start;
            this.loop = loop;
            this.stop = stop;
            startAt = start.length;
            stopAt = stop.length;
        }

        /** @param age samples since it was really switched on */
        void turn(boolean value, int age) {
            if (value == on) {
                return;
            }
            on = value;
            if (on) {
                startAt = Math.min(age, start.length);
                startLevel = 1;
                stopAt = stop.length;
            } else {
                stopAt = 0;
            }
        }

        boolean isSilent() { return !on && loopLevel == 0 && stopAt >= stop.length; }

        float next() {
            float fade = 1F / CROSSFADE;
            boolean looping = on && startAt >= start.length - CROSSFADE;
            loopLevel = Math.clamp(loopLevel + (looping ? fade : -fade), 0F, 1F);
            startLevel = Math.clamp(startLevel - (on && !looping ? 0 : fade), 0F, 1F);
            float sum = 0;
            if (startAt < start.length) {
                sum += start[startAt++] * startLevel;
            }
            if (loopLevel > 0 && loop.length > 0) {
                sum += loop[loopAt] * loopLevel;
                loopAt = (loopAt + 1) % loop.length;
            }
            if (stopAt < stop.length) {
                sum += stop[stopAt++];
            }
            return sum;
        }
    }

    /** One loop whose pitch and volume follow the speed of the blades. */
    private static final class Fan {
        private static final float SPEED_UP = 1 / (1.5F * RATE), SLOW_DOWN = 1 / (2.5F * RATE);
        private final float[] loop;
        private boolean on;
        private float speed;
        private double position;

        Fan(float[] loop) {
            this.loop = loop;
        }

        float next() {
            speed = Math.clamp(speed + (on ? SPEED_UP : -SLOW_DOWN), 0F, 1F);
            if (speed == 0 || loop.length == 0) {
                return 0;
            }
            int i = (int) position;
            float part = (float) (position - i);
            float sample = loop[i] * (1 - part) + loop[(i + 1) % loop.length] * part;
            position = (position + speed) % loop.length;
            return sample * speed;
        }
    }

    /** A square wave of the exact pitch, softened by a small paper cone. */
    private static final class Speaker {
        private static final float RAMP = 1F / (RATE / 1000);
        private static final double HIGHEST = 16000;
        private double hz, playing, phase;
        private float level, cone;

        float next() {
            boolean sounds = hz > 0 && hz < HIGHEST;
            if (sounds) {
                playing = hz;
            }
            level = Math.clamp(level + (sounds ? RAMP : -RAMP), 0F, 1F);
            double step = playing / RATE;
            phase = (phase + step) % 1;
            double wave = (phase < 0.5 ? 1 : -1) + corner(phase, step) - corner((phase + 0.5) % 1, step);
            cone += ((float) wave * level - cone) * 0.6F;
            return cone;
        }

        /** Rounds the jump at phase 0, or tones above a few kHz would whistle at wrong pitches. */
        private static double corner(double phase, double step) {
            if (phase < step) {
                double t = phase / step;
                return t + t - t * t - 1;
            }
            if (phase > 1 - step) {
                double t = (phase - 1) / step;
                return t * t + t + t + 1;
            }
            return 0;
        }
    }
}
