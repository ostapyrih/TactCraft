package tactcraft.emulator;

import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A sound card like the first Sound Blasters: the synthesizer of an AdLib at 388h (also at 228h), and a signal
 * processor at 220h that plays recordings, 8 bits, mono, by itself or through DMA channel 1.
 *
 * <p>It makes no sound. It notes what a listener needs for that, see {@link CardSound}.
 */
final class SoundCard implements Card {
    static final int ADLIB = 0x388, DMA_CHANNEL = 1;
    /** Version 2.00: it can repeat a buffer, but knows no high speed. */
    private static final int VERSION = 0x200;
    private static final int HIGHEST_RATE = 23_000, LOWEST_RATE = 4_000, DIRECT_RATE = 11_025;
    private static final int MOST_WRITES = 4096;
    private static final long TICK = Pit8253.FREQUENCY / Machine.TICKS_PER_SECOND, RESET_TIME = 120;

    private final IoPort port;
    private final DmaController dma;

    // The synthesizer
    private final byte[] registers = new byte[256];
    private int selected;
    private final long[] timerEnds = {NEVER, NEVER};
    private int timerFlags;
    private final int[] writes = new int[MOST_WRITES];
    private int writeCount;

    // The signal processor
    private final ArrayDeque<Integer> answers = new ArrayDeque<>();
    private int lastAnswer = 0xAA, command = -1, argument, argumentsLeft;
    private boolean resetting, speaker, interrupting;
    private int timeConstant = 256 - 1_000_000 / DIRECT_RATE, blockSize = 0x800;
    /** Samples of the block that are still to come, 0 when nothing plays. */
    private int blockLeft;
    private boolean repeating, silent, paused;
    /** When the block, or what is left of it after a pause, began, and how much of it has been taken. */
    private long began;
    private int taken;
    private int direct = 0x80;
    /** Samples written one by one: time and value. */
    private final List<long[]> directWrites = new ArrayList<>();
    private boolean directActive;

    private long tickStart;
    private final List<CardSound.Piece> pieces = new ArrayList<>();
    private final ByteArrayOutputStream piece = new ByteArrayOutputStream();
    private int pieceRate;
    private long pieceStart;

    SoundCard(IoPort port, DmaController dma) {
        this.port = port;
        this.dma = dma;
    }

    @Override
    public IoPort port() { return port; }

    @Override
    public boolean isInterrupting() { return interrupting; }

    // ---- Synthesizer ----

    int readSynth() { return timerFlags | 0x06; }

    private void updateTimers(long now) {
        for (int i = 0; i < 2; i++) {
            if (timerEnds[i] <= now) {
                int control = registers[4];
                if ((control & (0x40 >> i)) == 0) {
                    timerFlags |= 0x80 | 0x40 >> i;
                }
                long period = timerPeriod(i);
                timerEnds[i] += ((now - timerEnds[i]) / period + 1) * period;
            }
        }
    }

    /** 80 microseconds for each step of the first timer, 320 for the second. */
    private long timerPeriod(int timer) {
        return Math.max(1, (256 - (registers[2 + timer] & 0xFF)) * (timer == 0 ? 80L : 320L) * Pit8253.FREQUENCY / 1_000_000);
    }

    void writeSynth(int offset, int value, long now) {
        if ((offset & 1) == 0) {
            selected = value;
            return;
        }
        if (selected == 4) {
            if ((value & 0x80) != 0) {
                timerFlags = 0;
                return;
            }
            for (int i = 0; i < 2; i++) {
                boolean runs = (value >> i & 1) != 0;
                if (!runs) {
                    timerEnds[i] = NEVER;
                } else if (timerEnds[i] == NEVER) {
                    timerEnds[i] = now + timerPeriod(i);
                }
            }
        }
        boolean changes = registers[selected] != (byte) value;
        registers[selected] = (byte) value;
        // The timers cannot be heard.
        if (changes && (selected < 2 || selected > 4) && writeCount < MOST_WRITES) {
            writes[writeCount++] = CardSound.write(millis(now), selected, value);
        }
    }

    /** All registers of the synthesizer, for someone who begins to listen. */
    byte[] synthRegisters() { return registers.clone(); }

    private int millis(long time) { return (int) Math.clamp(Math.round((time - tickStart) * 1000.0 / Pit8253.FREQUENCY), 0, 49); }

    // ---- Bus ----

    @Override
    public int read(int register, long now) {
        return switch (register) {
            case 0x8, 0x9 -> {
                updateTimers(now);
                yield readSynth();
            }
            case 0xA -> {
                if (!answers.isEmpty()) {
                    lastAnswer = answers.remove();
                }
                yield lastAnswer;
            }
            case 0xC -> 0x7F;    // ready for a command
            case 0xE -> {
                interrupting = false;
                yield answers.isEmpty() ? 0x7F : 0xFF;
            }
            default -> 0xFF;
        };
    }

    @Override
    public void write(int register, int value, long now) {
        switch (register) {
            case 0x6 -> {
                if ((value & 1) != 0) {
                    resetting = true;
                } else if (resetting) {
                    resetting = false;
                    resetProcessor(now);
                    answers.add(0xAA);
                }
            }
            case 0x8, 0x9 -> {
                updateTimers(now);
                writeSynth(register, value, now);
            }
            case 0xC -> writeProcessor(value, now);
            default -> { }
        }
    }

    private void resetProcessor(long now) {
        take(now);
        endPiece();
        answers.clear();
        command = -1;
        blockLeft = 0;
        repeating = paused = silent = interrupting = speaker = false;
    }

    private void writeProcessor(int value, long now) {
        take(now);
        if (argumentsLeft > 0 && command >= 0) {
            argument |= value << 8 * (arguments(command) - argumentsLeft);
            if (--argumentsLeft == 0) {
                execute(command, argument, now);
                command = -1;
            }
            return;
        }
        argument = 0;
        argumentsLeft = arguments(value);
        if (argumentsLeft == 0) {
            execute(value, 0, now);
        } else {
            command = value;
        }
    }

    private static int arguments(int command) {
        return switch (command) {
            case 0x10, 0x40, 0xE0 -> 1;
            case 0x14, 0x15, 0x48, 0x80 -> 2;
            default -> 0;
        };
    }

    private void execute(int what, int value, long now) {
        switch (what) {
            case 0x10 -> {
                direct = value;
                if (directWrites.size() < 4096) {
                    directWrites.add(new long[] {now, value});
                }
            }
            case 0x14, 0x15 -> begin(value + 1, false, false, now);
            case 0x1C -> begin(blockSize, true, false, now);
            case 0x20 -> answers.add(0x80);    // nothing at the microphone
            case 0x40 -> timeConstant = value;
            case 0x48 -> blockSize = value + 1;
            case 0x80 -> begin(value + 1, false, true, now);
            case 0xD0 -> {
                if (!paused && blockLeft > 0) {
                    paused = true;
                    endPiece();
                }
            }
            case 0xD1 -> speaker = true;
            case 0xD3 -> speaker = false;
            case 0xD4 -> {
                if (paused) {
                    paused = false;
                    began = now;
                    taken = 0;
                }
            }
            case 0xD8 -> answers.add(speaker ? 0xFF : 0);
            case 0xDA -> repeating = false;
            case 0xE0 -> answers.add(~value & 0xFF);
            case 0xE1 -> {
                answers.clear();
                answers.add(VERSION >> 8);
                answers.add(VERSION & 0xFF);
            }
            case 0xF2 -> interrupting = true;
            default -> { }
        }
    }

    private void begin(int length, boolean repeat, boolean silence, long now) {
        endPiece();
        blockLeft = length;
        repeating = repeat;
        silent = silence;
        paused = false;
        began = now;
        taken = 0;
    }

    /** Microseconds from one sample to the next. */
    private int period() { return Math.clamp(256 - timeConstant, 1_000_000 / HIGHEST_RATE + 1, 1_000_000 / LOWEST_RATE); }

    private long timeOf(int sample) { return began + (long) sample * period() * Pit8253.FREQUENCY / 1_000_000; }

    /** Plays everything up to now. */
    private void take(long now) {
        while (blockLeft > 0 && !paused) {
            long due = Math.max(0, now - began) * 1_000_000 / ((long) period() * Pit8253.FREQUENCY);
            int count = (int) Math.min(blockLeft, due - taken);
            if (count <= 0) {
                return;
            }
            byte[] samples = new byte[count];
            Arrays.fill(samples, (byte) 0x80);
            int got = silent ? count : dma.toCard(DMA_CHANNEL, samples, 0, count);
            if (speaker && !silent && got > 0) {
                if (piece.size() == 0) {
                    pieceStart = timeOf(taken);
                    pieceRate = 1_000_000 / period();
                }
                piece.write(samples, 0, got);
            }
            if (got < count) {
                // Nobody has prepared the memory: the card waits for its byte.
                began = now - (long) (taken + got) * period() * Pit8253.FREQUENCY / 1_000_000;
            }
            taken += got;
            blockLeft -= got;
            if (blockLeft == 0) {
                interrupting = true;
                if (repeating) {
                    began = timeOf(taken);
                    taken = 0;
                    blockLeft = blockSize;
                }
            } else if (got < count) {
                return;
            }
        }
    }

    private void endPiece() {
        if (piece.size() > 0) {
            pieces.add(new CardSound.Piece(millis(pieceStart), pieceRate, piece.toByteArray()));
            piece.reset();
        }
    }

    /** What could be heard since the last call. */
    CardSound takeSound(long start, long now) {
        updateTimers(now);
        take(now);
        endPiece();
        if (!directWrites.isEmpty() || directActive) {
            directPiece(start);
        }
        tickStart = now;
        if (writeCount == 0 && pieces.isEmpty()) {
            return CardSound.NONE;
        }
        CardSound sound = new CardSound(Arrays.copyOf(writes, writeCount), List.copyOf(pieces));
        writeCount = 0;
        pieces.clear();
        return sound;
    }

    /** Programs that write each sample themselves do so at any pace. */
    private void directPiece(long start) {
        directActive = !directWrites.isEmpty();
        if (speaker && directActive) {
            byte[] samples = new byte[DIRECT_RATE / Machine.TICKS_PER_SECOND];
            int level = directLevel, next = 0;
            for (int i = 0; i < samples.length; i++) {
                long time = start + i * TICK / samples.length;
                while (next < directWrites.size() && directWrites.get(next)[0] <= time) {
                    level = (int) directWrites.get(next++)[1];
                }
                samples[i] = (byte) level;
            }
            pieces.add(new CardSound.Piece(0, DIRECT_RATE, samples));
        }
        directLevel = direct;
        directWrites.clear();
    }

    private int directLevel = 0x80;

    void syncDma(long now) { take(now); }

    @Override
    public long nextEvent() {
        return blockLeft == 0 || paused ? NEVER : Math.max(timeOf(taken + blockLeft) + 1, lastRun + RESET_TIME);
    }

    private long lastRun = -RESET_TIME;

    @Override
    public void run(long now) {
        lastRun = now;
        take(now);
    }

    @Override
    public void reset(long now) {
        resetProcessor(now);
        lastAnswer = 0xAA;
        for (int i = 0; i < 256; i++) {
            // Quiet at once: the volume of every operator, and no note held.
            selected = i;
            writeSynth(1, i >= 0x40 && i < 0x56 ? 0x3F : i == 4 ? 0x60 : 0, now);
        }
        timerEnds[0] = timerEnds[1] = NEVER;
        timerFlags = 0;
        selected = 0;
        dma.reset();
    }

    @Override
    public void save(DataOutput out) throws IOException {
        out.write(registers);
        out.writeByte(selected);
        out.writeLong(timerEnds[0]);
        out.writeLong(timerEnds[1]);
        out.writeByte(timerFlags);
        out.writeByte(answers.size());
        for (int answer : answers) {
            out.writeByte(answer);
        }
        out.writeByte(lastAnswer);
        out.writeShort(command);
        out.writeInt(argument);
        out.writeByte(argumentsLeft);
        for (boolean flag : new boolean[] {resetting, speaker, interrupting, repeating, silent, paused}) {
            out.writeBoolean(flag);
        }
        out.writeByte(timeConstant);
        out.writeInt(blockSize);
        out.writeInt(blockLeft);
        out.writeLong(began);
        out.writeInt(taken);
        out.writeByte(direct);
        dma.save(out);
    }

    @Override
    public void load(DataInput in) throws IOException {
        in.readFully(registers);
        selected = in.readUnsignedByte();
        timerEnds[0] = in.readLong();
        timerEnds[1] = in.readLong();
        timerFlags = in.readUnsignedByte();
        answers.clear();
        for (int count = in.readUnsignedByte(); count > 0; count--) {
            answers.add(in.readUnsignedByte());
        }
        lastAnswer = in.readUnsignedByte();
        command = in.readShort();
        argument = in.readInt();
        argumentsLeft = in.readUnsignedByte();
        resetting = in.readBoolean();
        speaker = in.readBoolean();
        interrupting = in.readBoolean();
        repeating = in.readBoolean();
        silent = in.readBoolean();
        paused = in.readBoolean();
        timeConstant = in.readUnsignedByte();
        blockSize = Math.clamp(in.readInt(), 1, 0x10000);
        blockLeft = Math.clamp(in.readInt(), 0, 0x10000);
        began = in.readLong();
        taken = Math.max(0, in.readInt());
        directLevel = direct = in.readUnsignedByte();
        dma.load(in);
    }
}
