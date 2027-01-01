package tactcraft.emulator;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * A computer of the XT or AT class. Call {@link #runTick()} once per game tick: it simulates 1/20 s and never
 * more than the configured number of instructions. A machine that waits costs next to nothing.
 *
 * <p>Not thread-safe. The host must hand over keys and disks on the thread that runs the machine.
 */
public final class Machine {
    public static final int TICKS_PER_SECOND = 20;
    /** Speed of a 4.77 MHz 8088, roughly. */
    public static final int XT_SPEED = 330_000;
    /** An 80286 at 8 MHz. */
    public static final int AT_SPEED = 1_200_000;
    /** An 80386DX at 20 MHz. */
    public static final int SPEED_386 = 4_000_000;
    private static final int KEYBOARD_BUFFER = 64;
    private static final int SAVE_FORMAT = 0x54430003;

    /**
     * @param processor also decides about the rest of the board
     * @param instructionsPerSecond CPU speed
     * @param ramKib a multiple of 64. What does not fit below 640 KiB becomes extended memory
     * @param video display adapter
     * @param floppyDrives up to two
     * @param hardDisks up to two
     * @param ports serial, printer and network ports on expansion cards, each at most once
     * @param cmos 128 bytes of battery-backed settings, written by the machine
     * @param clock wall clock the guest sees until it sets its own time
     */
    public record Config(Processor processor, int instructionsPerSecond, int ramKib, VideoCard video, List<FloppyType> floppyDrives,
                         List<Disk> hardDisks, List<IoPort> ports, byte[] cmos, Supplier<LocalDateTime> clock) {
        public Config {
            if (instructionsPerSecond < 1000 || ramKib < 64 || ramKib > processor.maxRamKib || ramKib % 64 != 0
                    || floppyDrives.size() > 2 || hardDisks.size() > 2 || cmos.length != 128
                    || ports.stream().distinct().count() != ports.size()) {
                throw new IllegalArgumentException("unsupported configuration");
            }
            floppyDrives = List.copyOf(floppyDrives);
            hardDisks = List.copyOf(hardDisks);
            ports = List.copyOf(ports);
        }

        /** An XT. */
        public Config(int instructionsPerSecond, int ramKib, VideoCard video, List<FloppyType> floppyDrives,
                      List<Disk> hardDisks, List<IoPort> ports, byte[] cmos, Supplier<LocalDateTime> clock) {
            this(Processor.I8086, instructionsPerSecond, ramKib, video, floppyDrives, hardDisks, ports, cmos, clock);
        }

        /** An XT without extra ports. */
        public Config(int instructionsPerSecond, int ramKib, VideoCard video, List<FloppyType> floppyDrives,
                      List<Disk> hardDisks, byte[] cmos, Supplier<LocalDateTime> clock) {
            this(instructionsPerSecond, ramKib, video, floppyDrives, hardDisks, List.of(), cmos, clock);
        }
    }

    private final int speed;
    private final int ramSize;
    /** A state saved with another BIOS would continue in the middle of the wrong code. */
    private final int format;
    private final List<Disk> hardDisks;
    private final Memory mem;
    private final Pic8259 pic = new Pic8259();
    /** Of an AT only: the second interrupt controller, and the one for the keyboard. */
    private final Pic8259 secondPic;
    private final KeyboardController keyboard;
    private boolean processorReset;
    private final Pit8253 pit = new Pit8253();
    private final VideoCard videoCard;
    private final DisplayAdapter video;
    private final Cmos cmos;
    private final DiskController disks;
    private final DiskController.Drive[] floppies;
    private final Cpu cpu;
    private final Card[] cards;
    private final DmaController dma;
    /** The sound card, or null. */
    private final SoundCard sound;
    /** The card at each address, or null. */
    private final Card[] cardAt = new Card[0x400];
    private int cardLines;
    private long tickStart;

    private final ArrayDeque<Integer> keys = new ArrayDeque<>();
    /** Pasted text that still has to be typed. */
    private String pasted = "";
    private int scanCode;
    private boolean scanCodeWaiting;
    private int systemControl;  // port 61

    /** Time in instruction slots, including those skipped while halted. */
    private long slots;
    private Activity activity = Activity.IDLE;
    private List<HeadMove> headMoves = List.of();
    private BatteryGauge battery;
    private final Pen pen = new Pen();

    public Machine(Config config) {
        speed = config.instructionsPerSecond();
        hardDisks = config.hardDisks();
        ramSize = Math.min(config.ramKib(), 640) * 1024;
        // A board with one MiB moves what the ROMs and the screen hide to the end.
        mem = new Memory(config.ramKib() <= 640 ? 0 : config.ramKib() - (config.ramKib() <= 1024 ? 640 : 1024));
        mem.mapRam(0, ramSize);
        videoCard = config.video();
        if (videoCard.hasPlanes()) {
            VgaAdapter adapter = new VgaAdapter(videoCard == VideoCard.VGA);
            video = adapter;
            mem.setWindow(adapter);
        } else {
            video = new VideoAdapter(videoCard);
            mem.mapRam(videoCard.memory, videoCard.memorySize);
        }
        byte[] bios = loadBios();
        mem.load(0xF0000, bios);
        format = SAVE_FORMAT ^ java.util.Arrays.hashCode(bios) + config.processor().ordinal();
        cmos = new Cmos(config.clock(), config.cmos());
        floppies = config.floppyDrives().stream()
                .map(type -> new DiskController.Drive(type, null)).toArray(DiskController.Drive[]::new);
        disks = new DiskController(mem, floppies, config.hardDisks().stream()
                .map(disk -> new DiskController.Drive(null, disk)).toArray(DiskController.Drive[]::new));
        dma = new DmaController(mem);
        cards = config.ports().stream().map(this::card).toArray(Card[]::new);
        sound = java.util.Arrays.stream(cards).filter(SoundCard.class::isInstance).map(SoundCard.class::cast).findFirst().orElse(null);
        for (Card card : cards) {
            java.util.Arrays.fill(cardAt, card.port().base, card.port().base + card.port().size, card);
        }
        if (config.processor().isAt()) {
            secondPic = new Pic8259();
            keyboard = new KeyboardController(new Wires());
            cpu = new Cpu386(config.processor() == Processor.I80386, mem, new Ports(), this::acknowledge);
            mem.load(0xFFFFE, new byte[] {(byte) 0xFC});  // the model byte says AT
        } else {
            secondPic = null;
            keyboard = null;
            cpu = new Cpu8086(mem, new Ports(), this::acknowledge);
        }
    }

    private Card card(IoPort port) {
        return IoPort.SOUND.contains(port) ? new SoundCard(port, dma) : port.isSerial() ? new SerialPort(port) : port.isNetwork() ? new EthernetCard(port)
                : port == IoPort.CARD_READER ? new CardReader() : port == IoPort.TAPE ? new TapeDrive() : new ParallelPort(port);
    }

    private static byte[] loadBios() {
        try (InputStream in = Machine.class.getResourceAsStream("bios.bin")) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---- Host interface ----

    /**
     * Simulates one game tick.
     *
     * @return instructions actually executed, a measure of the host time used
     */
    public int runTick() {
        long start = tickStart = clock();
        long end = slots + speed / TICKS_PER_SECOND;
        int executed = 0;
        typePasted();
        while (slots < end) {
            long now = clock();
            fireEvents(now);
            long wait = Math.min(nextCardEvent(), Math.min(pit.nextTick(), disks.finished())) - now;
            if (keyboard != null) {
                wait = Math.min(wait, keyboard.nextEvent() - now);
            }
            // Slots until the next event, rounded up; the division cannot overflow for sane waits.
            long limit = end - slots;
            if (wait < Pit8253.FREQUENCY) {
                limit = Math.min(limit, Math.max(1, (wait * speed + Pit8253.FREQUENCY - 1) / Pit8253.FREQUENCY));
            }
            int done = cpu.run((int) limit);
            executed += done;
            if (processorReset || cpu.isShutDown()) {
                processorReset = false;
                cpu.reset();
                done = Math.max(done, 1);
            }
            slots += cpu.isHalted() ? limit : done;
        }
        activity = new Activity(Math.min(1, (double) executed / Math.max(1, speed / TICKS_PER_SECOND)),
                disks.floppyMotors(clock()), disks.takeHardDiskUsed());
        headMoves = disks.takeMoves().stream().map(move -> new HeadMove(move.hardDisk(), move.drive(), move.cylinders(),
                (int) Math.max(0, (move.time() - start) * 1000 / Pit8253.FREQUENCY))).toList();
        return executed;
    }

    /** Breaks a few bits of memory, as heat does. Most hit nothing important; one may show on the screen. */
    public void corruptMemory(RandomGenerator random) {
        for (int i = 0; i < 8; i++) {
            flipBit(random.nextInt(ramSize), random);
        }
        flipBit(videoCard.memory + random.nextInt(ScreenFrame.ROWS * 160), random);
    }

    private void flipBit(int address, RandomGenerator random) {
        mem.write8(address, mem.read8(address) ^ 1 << random.nextInt(8));
    }

    /** What the last tick was like. */
    public Activity activity() { return activity; }

    /** How the heads of the drives moved during the last tick. */
    public List<HeadMove> headMoves() { return headMoves; }

    /**
     * Queues a key event as an XT scan code; releases have bit 7 set. Dropped when the queue is full.
     * The keys that only later keyboards have begin with E0h, as an event of its own.
     * While pasted text is being typed, the next key only stops that.
     */
    public void key(int code) {
        if (!pasted.isEmpty() && (code < 0x80 || code == 0xE0)) {
            // Shift, Ctrl and Alt would change the letters of the text.
            if (code != 0xE0 && code != 0x2A && code != 0x36 && code != 0x1D && code != 0x38) {
                pasted = "";
            }
            return;
        }
        typeKey(code);
    }

    /** Types a text as fast as the program reads it. See {@link PastedText}. Replaces one that is not finished. */
    public void paste(String text) { pasted = text; }

    /** Fills the keyboard buffer of the BIOS up, but never over: it would beep and lose the rest. */
    private void typePasted() {
        if (pasted.isEmpty() || (keyboard != null ? keyboard.hasKeys() : scanCodeWaiting || !keys.isEmpty())) {
            return;
        }
        int waiting = (mem.read8(0x41C) - mem.read8(0x41A) & 0x1F) / 2;
        boolean capsLock = (mem.read8(0x417) & 0x40) != 0;
        int count = Math.min(pasted.length(), Math.max(0, 14 - waiting));
        for (int i = 0; i < count; i++) {
            char c = pasted.charAt(i);
            int key = PastedText.key(c);
            if (key != 0) {
                boolean shift = (key & 0x100) != 0 ^ (capsLock && Character.isLetter(c));
                if (shift) {
                    typeKey(0x2A);
                }
                typeKey(key & 0x7F);
                typeKey(key & 0x7F | 0x80);
                if (shift) {
                    typeKey(0xAA);
                }
            }
        }
        pasted = pasted.substring(count);
    }

    private void typeKey(int code) {
        if (keyboard != null) {
            keyboard.key(code, clock());
            return;
        }
        if (keys.size() < KEYBOARD_BUFFER) {
            keys.add(code);
            nextKey();
        }
    }

    /** Plugs a mouse into the PS/2 port of a computer that has one, or takes it out. */
    public void setMouse(boolean connected) {
        if (keyboard != null) {
            keyboard.setMouse(connected);
        }
    }

    /** Moves the PS/2 mouse, right and down in counts. Buttons: 1 left, 2 right, 4 middle. */
    public void moveMouse(int x, int y, int buttons) {
        if (keyboard != null) {
            keyboard.moveMouse(x, y, buttons, clock());
        }
    }

    /** The reset button: starts anew whatever the program is doing. */
    public void reset() {
        pasted = "";
        keys.clear();
        scanCodeWaiting = false;
        systemControl = 0;
        disks.finish();
        for (Card card : cards) {
            card.reset(clock());
        }
        mem.write8(0x472, 0);  // not a warm start
        mem.write8(0x473, 0);
        if (keyboard != null) {
            keyboard.reset();
            mem.setA20(false);
            cmos.select(0x0F);
            cmos.write(0);
        }
        cpu.reset();
        updateCardLines();
    }

    /** Puts a floppy in a drive, or takes it out when null. Returns what was there before. */
    public Disk insertFloppy(int drive, Disk floppy) {
        Disk previous = floppies[drive].disk;
        floppies[drive].disk = floppy;
        floppies[drive].changed = true;
        if (floppy == null) {
            floppies[drive].stopMotor();
        }
        return previous;
    }

    public List<Disk> hardDisks() { return hardDisks; }

    /** Puts a memory card into the reader, or takes it out when null. Returns what was there before, also null without a reader. */
    public Disk insertCard(Disk card) { return cardAt[IoPort.CARD_READER.base] instanceof CardReader reader ? reader.insert(card) : null; }

    /** Puts a cassette into the streamer, or takes it out when null. Returns what was there before, also null without a streamer. */
    public Disk insertTape(Disk tape) { return cardAt[IoPort.TAPE.base] instanceof TapeDrive drive ? drive.insert(tape) : null; }

    /** For a machine that has just been loaded: the cassette was in the streamer all the time. */
    public void resumeTape(Disk tape) {
        if (cardAt[IoPort.TAPE.base] instanceof TapeDrive drive) {
            drive.resume(tape);
        }
    }

    /** Whether the streamer runs. */
    public boolean isTapeMoving() { return cardAt[IoPort.TAPE.base] instanceof TapeDrive drive && drive.isMoving(clock()); }

    /** Tells programs about the battery; null when there is none. */
    public void setBattery(BatteryGauge gauge) { battery = gauge; }

    /** The pen on the display of a portable computer, in points of 640 x 200. */
    public void pen(int x, int y, boolean touches) { pen.move(x, y, touches); }

    // ---- Ports ----

    private SerialPort serial(IoPort port) {
        return cardAt[port.base] instanceof SerialPort serial ? serial : null;
    }

    public List<IoPort> serialPorts() {
        return java.util.Arrays.stream(cards).map(Card::port).filter(IoPort::isSerial).toList();
    }

    /** What a serial port sent since the last call. Call it after every tick. */
    public List<SerialEvent> takeSerial(IoPort port) { return serial(port).takeSent(tickStart); }

    /** Hands over what the device at a serial port sent during one tick. */
    public void receiveSerial(IoPort port, List<SerialEvent> events) { serial(port).receive(events, clock()); }

    /** Makes a serial port send the state of its lines, for a device that has just been connected. */
    public void announceLines(IoPort port) { serial(port).announceLines(clock()); }

    public List<IoPort> networkPorts() {
        return java.util.Arrays.stream(cards).map(Card::port).filter(IoPort::isNetwork).toList();
    }

    private EthernetCard network(IoPort port) { return (EthernetCard) cardAt[port.base]; }

    /** Sets the six bytes that make a network card unique. They are not part of the saved state. */
    public void setNetworkAddress(IoPort port, byte[] address) { network(port).setAddress(address); }

    /** Tells a network card whether its cable can carry frames. It cannot in the beginning. */
    public void setNetworkCable(IoPort port, boolean works) { network(port).setCable(works); }

    /** What a network card sent since the last call. Call it after every tick. */
    public List<EthernetFrame> takeFrames(IoPort port) { return network(port).takeSent(tickStart); }

    /** Hands over what others sent on the cable during one tick. */
    public void receiveFrames(IoPort port, List<EthernetFrame> frames) { network(port).receive(frames, clock()); }

    /** Connects a device to a printer port. */
    public void connect(IoPort port, ParallelDevice device) { ((ParallelPort) cardAt[port.base]).connect(device, clock()); }

    /** What the eight data lines of a printer port carry. */
    public int parallelData(IoPort port) { return ((ParallelPort) cardAt[port.base]).data(); }

    /** Whether a sound card is fitted. */
    public boolean hasSoundCard() { return sound != null; }

    /** What the sound card did since the last call. Call it after every tick. */
    public CardSound takeSound() { return sound == null ? CardSound.NONE : sound.takeSound(tickStart, clock()); }

    /** The registers of its synthesizer, for someone who begins to listen. */
    public byte[] synthRegisters() { return sound.synthRegisters(); }

    public ScreenFrame frame() { return video.frame(mem); }

    /** Pitch of the PC speaker, or 0 when it is silent. */
    public double speakerHz() { return (systemControl & 3) == 3 ? pit.speakerHz() : 0; }

    public boolean isDiskBusy() { return disks.isBusy(); }

    /**
     * Writes the complete state, as if the computer were put to sleep. Disk contents and CMOS settings
     * are not included. The stream is left open.
     */
    public void save(OutputStream target) throws IOException {
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try {
            DeflaterOutputStream compressed = new DeflaterOutputStream(target, deflater, 8192);
            DataOutputStream out = new DataOutputStream(compressed);
            out.writeInt(format);
            out.writeInt(speed);
            out.writeLong(slots);
            out.writeByte(keys.size());
            for (int key : keys) {
                out.writeByte(key);
            }
            out.writeByte(scanCode);
            out.writeBoolean(scanCodeWaiting);
            out.writeByte(systemControl);
            cpu.save(out);
            pic.save(out);
            if (keyboard != null) {
                secondPic.save(out);
                keyboard.save(out);
            }
            pit.save(out);
            video.save(out);
            cmos.save(out);
            disks.save(out);
            out.writeByte(cards.length);
            for (Card card : cards) {
                out.writeByte(card.port().ordinal());
                card.save(out);
            }
            mem.save(out);
            out.flush();
            compressed.finish();
        } finally {
            deflater.end();
        }
    }

    /** Restores what {@link #save} wrote. The machine must have the same configuration; discard it on failure. */
    public void load(InputStream source) throws IOException {
        DataInputStream in = new DataInputStream(new InflaterInputStream(source));
        if (in.readInt() != format || in.readInt() != speed) {
            throw new IOException("saved by a different version or configuration");
        }
        slots = in.readLong();
        keys.clear();
        for (int count = in.readUnsignedByte(); count > 0; count--) {
            keys.add(in.readUnsignedByte());
        }
        scanCode = in.readUnsignedByte();
        scanCodeWaiting = in.readBoolean();
        systemControl = in.readUnsignedByte();
        cpu.load(in);
        pic.load(in);
        if (keyboard != null) {
            secondPic.load(in);
            keyboard.load(in);
        }
        pit.load(in);
        video.load(in);
        cmos.load(in);
        disks.load(in);
        if (in.readUnsignedByte() != cards.length) {
            throw new IOException("other cards");
        }
        for (Card card : cards) {
            if (in.readUnsignedByte() != card.port().ordinal()) {
                throw new IOException("other cards");
            }
            card.load(in);
        }
        mem.load(in);
        cardLines = cardLines();
        updateInterruptLine();
    }

    // ---- Internals ----

    /** Current time in timer clocks. */
    private long clock() {
        long s = slots + cpu.executedInRun();
        return s / speed * Pit8253.FREQUENCY + s % speed * Pit8253.FREQUENCY / speed;
    }

    private void fireEvents(long now) {
        if (pit.nextTick() <= now) {
            pit.tick(now);
            pic.request(0);
        }
        if (disks.finished() <= now) {
            disks.finish();
            pic.request(DiskController.IRQ);
        }
        if (keyboard != null) {
            keyboard.run(now);
        }
        for (Card card : cards) {
            if (card.nextEvent() <= now) {
                card.run(now);
            }
        }
        updateCardLines();
    }

    private long nextCardEvent() {
        long next = Card.NEVER;
        for (Card card : cards) {
            next = Math.min(next, card.nextEvent());
        }
        return next;
    }

    /** The interrupt lines that cards pull, as a mask. */
    private int cardLines() {
        int lines = 0;
        for (Card card : cards) {
            if (card.isInterrupting()) {
                // The second controller took line 2; what the slots call so leads to its line 9.
                lines |= 1 << (secondPic != null && card.port().irq == 2 ? 9 : card.port().irq);
            }
        }
        if (keyboard != null) {
            lines |= (keyboard.isKeyInterrupting() ? 1 << 1 : 0) | (keyboard.isMouseInterrupting() ? 1 << 12 : 0);
        }
        return lines;
    }

    /** The controller notices only the moment when a line rises, so cards that share one can hide each other. */
    private void updateCardLines() {
        int lines = cardLines();
        for (int changed = lines ^ cardLines; changed != 0; changed &= changed - 1) {
            int irq = Integer.numberOfTrailingZeros(changed);
            Pic8259 target = irq < 8 ? pic : secondPic;
            if ((lines >> irq & 1) != 0) {
                target.request(irq & 7);
            } else {
                target.cancel(irq & 7);
            }
        }
        cardLines = lines;
        updateInterruptLine();
    }

    private void updateInterruptLine() {
        if (secondPic != null) {
            if (secondPic.isInterrupting()) {
                pic.request(2);
            } else {
                pic.cancel(2);
            }
        }
        cpu.setInterruptLine(pic.isInterrupting());
    }

    private int acknowledge() {
        int vector = pic.acknowledge();
        if (secondPic != null && pic.isCascade(vector)) {
            vector = secondPic.acknowledge();
        }
        updateInterruptLine();
        return vector;
    }

    private void nextKey() {
        if (!scanCodeWaiting && !keys.isEmpty()) {
            scanCode = keys.remove();
            scanCodeWaiting = true;
            pic.request(1);
            updateInterruptLine();
        }
    }

    private final class Wires implements KeyboardController.Wires {
        @Override
        public void setA20(boolean on) { mem.setA20(on); }

        @Override
        public boolean isA20() { return mem.isA20(); }

        @Override
        public void resetProcessor() {
            processorReset = true;
            cpu.stop();
        }
    }

    private final class Ports implements PortBus {
        /** Ports that only an AT has. @return -1 when it is none of them */
        private int readAt(int port) {
            return switch (port) {
                case 0x60 -> {
                    int value = keyboard.readData(clock());
                    updateCardLines();
                    cpu.stop();
                    yield value;
                }
                case 0x61 -> {
                    // Bit 4 flips with each refresh of the memory, every 15 microseconds: programs wait by it.
                    yield systemControl & 0x0F | (int) (clock() / 18 & 1) << 4;
                }
                case 0x64 -> keyboard.readStatus();
                case 0x92 -> mem.isA20() ? 2 : 0;
                case 0xA0 -> secondPic.readCommand();
                case 0xA1 -> secondPic.readData();
                default -> -1;
            };
        }

        private boolean writeAt(int port, int value) {
            switch (port) {
                case 0x60, 0x64 -> {
                    if (port == 0x60) {
                        keyboard.writeData(value, clock());
                    } else {
                        keyboard.writeCommand(value, clock());
                    }
                    updateCardLines();
                    cpu.stop();
                }
                case 0x61 -> systemControl = value & 0x0F;
                case 0x92 -> {
                    mem.setA20((value & 2) != 0);
                    if ((value & 1) != 0) {
                        processorReset = true;
                        cpu.stop();
                    }
                }
                case 0xA0, 0xA1 -> {
                    if (port == 0xA0) {
                        secondPic.writeCommand(value);
                    } else {
                        secondPic.writeData(value);
                    }
                    updateInterruptLine();
                }
                default -> {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int in8(int port) {
            port &= 0x3FF;  // the XT decodes ten address lines
            if (port >= DiskController.BASE && port < DiskController.BASE + 16) {
                return disks.read(port - DiskController.BASE);
            }
            if (battery != null && port >= BatteryGauge.BASE && port < BatteryGauge.BASE + BatteryGauge.SIZE) {
                return battery.read(port - BatteryGauge.BASE);
            }
            if (battery != null && port >= Pen.BASE && port < Pen.BASE + Pen.SIZE) {
                return pen.read(port - Pen.BASE);
            }
            if (DmaController.owns(port)) {
                if (sound != null) {
                    sound.syncDma(clock());
                }
                return dma.read(port);
            }
            if (sound != null && port >> 1 == SoundCard.ADLIB >> 1) {
                return sound.read(8, clock());
            }
            Card card = cardAt[port];
            if (card != null) {
                int value = card.read(port - card.port().base, clock());
                updateCardLines();
                return value;
            }
            if (keyboard != null) {
                int value = readAt(port);
                if (value >= 0) {
                    return value;
                }
            }
            return switch (port) {
                case 0x20 -> pic.readCommand();
                case 0x21 -> pic.readData();
                case 0x40, 0x41, 0x42 -> pit.read(port - 0x40, clock());
                case 0x60 -> scanCode;
                case 0x61 -> systemControl;
                case 0x71 -> cmos.read();
                default -> video.read(port, clock());
            };
        }

        @Override
        public void out8(int port, int value) {
            port &= 0x3FF;
            if (port >= DiskController.BASE && port < DiskController.BASE + 16) {
                disks.write(port - DiskController.BASE, value, clock());
                cpu.stop();  // the next event may have moved
                return;
            }
            if (DmaController.owns(port)) {
                if (sound != null) {
                    sound.syncDma(clock());
                    updateCardLines();
                }
                dma.write(port, value);
                return;
            }
            if (sound != null && port >> 1 == SoundCard.ADLIB >> 1) {
                sound.write(8 | port & 1, value, clock());
                return;
            }
            Card card = cardAt[port];
            if (card != null) {
                card.write(port - card.port().base, value, clock());
                updateCardLines();
                cpu.stop();
                return;
            }
            if (keyboard != null && writeAt(port, value)) {
                return;
            }
            switch (port) {
                case 0x20 -> pic.writeCommand(value);
                case 0x21 -> pic.writeData(value);
                case 0x40, 0x41, 0x42 -> pit.write(port - 0x40, value, clock());
                case 0x43 -> pit.control(value, clock());
                case 0x61 -> {
                    if ((value & 0x80) != 0) {
                        scanCodeWaiting = false;
                    }
                    systemControl = value;
                    if ((value & 0x80) == 0) {
                        nextKey();
                    }
                }
                case 0x70 -> cmos.select(value);
                case 0x71 -> cmos.write(value);
                default -> video.write(port, value);
            }
            if (port == 0x40 || port == 0x43) {
                cpu.stop();
            }
            if (port <= 0x21) {
                updateInterruptLine();
            }
        }
    }
}
