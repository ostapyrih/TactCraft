package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SoundCardTest {
    private static final long SECOND = Pit8253.FREQUENCY;
    private final Memory memory = new Memory(0);
    private final DmaController dma = new DmaController(memory);
    private final SoundCard card = new SoundCard(IoPort.SOUND_IRQ7, dma);

    private void command(long now, int... bytes) {
        for (int b : bytes) {
            card.write(0xC, b, now);
        }
    }

    private void prepare(int address, int length, boolean again) {
        dma.write(0x0A, 5);
        dma.write(0x0C, 0);
        dma.write(0x0B, again ? 0x59 : 0x49);
        dma.write(2, address & 0xFF);
        dma.write(2, address >> 8 & 0xFF);
        dma.write(0x83, address >> 16);
        dma.write(3, length - 1 & 0xFF);
        dma.write(3, length - 1 >> 8);
        dma.write(0x0A, 1);
    }

    @Test
    void answersToItsReset() {
        card.write(6, 1, 0);
        card.write(6, 0, 10);
        assertEquals(0xFF, card.read(0xE, 200) | 0x7F);
        assertEquals(0xAA, card.read(0xA, 200));
        assertEquals(0x7F, card.read(0xE, 200));
        command(300, 0xE1);
        assertEquals(2, card.read(0xA, 300));
        assertEquals(0, card.read(0xA, 300));
    }

    @Test
    void adLibIsFoundByItsTimer() {
        card.write(8, 2, 0);
        card.write(9, 0xFF, 0);
        card.write(8, 4, 0);
        card.write(9, 0x60, 0);
        card.write(9, 0x80, 0);
        assertEquals(0, card.read(8, 0) & 0xE0);
        card.write(9, 0x21, 0);
        assertEquals(0xC0, card.read(8, 200) & 0xE0);
    }

    @Test
    void playsMemoryAndInterrupts() {
        memory.mapRam(0, 0x20000);
        for (int i = 0; i < 1000; i++) {
            memory.write8(0x12340 + i, i & 0xFF);
        }
        prepare(0x12340, 1000, false);
        command(0, 0xD1, 0x40, 256 - 100, 0x14, 999 & 0xFF, 999 >> 8);   // 10 kHz: a tenth of a second
        assertTrue(Math.abs(card.nextEvent() - SECOND / 10) < 20);
        card.run(SECOND / 20);
        assertFalse(card.isInterrupting());
        CardSound first = card.takeSound(0, SECOND / 20);
        card.run(card.nextEvent());
        assertTrue(card.isInterrupting());
        CardSound second = card.takeSound(SECOND / 20, SECOND / 10 + 10);
        assertEquals(1000, first.pieces().getFirst().samples().length + second.pieces().getFirst().samples().length);
        assertEquals(10_000, first.pieces().getFirst().rate());
        assertEquals((byte) 5, first.pieces().getFirst().samples()[5]);
        card.read(0xE, 0);
        assertFalse(card.isInterrupting());
        assertEquals(Card.NEVER, card.nextEvent());
    }

    @Test
    void repeatsItsBuffer() {
        memory.mapRam(0, 0x20000);
        prepare(0x10000, 256, true);
        command(0, 0xD1, 0x40, 256 - 100, 0x48, 127, 0, 0x1C);
        int interrupts = 0;
        for (long now; (now = card.nextEvent()) < SECOND; ) {
            card.run(now);
            interrupts++;
            card.read(0xE, now);
        }
        assertEquals(78, interrupts, 1);
        assertEquals(10_000, card.takeSound(0, SECOND).pieces().stream().mapToInt(p -> p.samples().length).sum(), 130);
    }

    @Test
    void waitsForMemory() {
        memory.mapRam(0, 0x20000);
        command(0, 0xD1, 0x40, 256 - 100, 0x14, 9, 0);
        card.run(SECOND);
        assertFalse(card.isInterrupting());
        prepare(0x10000, 10, false);
        card.run(SECOND + SECOND / 100);
        assertTrue(card.isInterrupting());
    }

    @Test
    void notesOnlyChanges() {
        card.write(8, 0xA0, 0);
        card.write(9, 0x44, SECOND / 100);
        card.write(9, 0x44, SECOND / 50);
        assertArrayEquals(new int[] {CardSound.write(10, 0xA0, 0x44)}, card.takeSound(0, SECOND / 20).writes());
        assertTrue(card.takeSound(SECOND / 20, SECOND / 10).isEmpty());
    }

    /** A plain sine wave: right pitch, right volume, and it fades away after the key is released. */
    @Test
    void synthesizerHitsThePitch() {
        FmSynth synth = new FmSynth();
        int[][] setup = {{0x20, 0x21}, {0x40, 0x3F}, {0x60, 0xF0}, {0x80, 0x07}, {0x23, 0x21}, {0x43, 0}, {0x63, 0xF0}, {0x83, 0x07},
            {0xA0, 0x44}, {0xB0, 0x32}};   // 440 Hz: number 244h, block 4
        assertTrue(synth.isSilent());
        for (int[] write : setup) {
            synth.write(write[0], write[1]);
        }
        int crossings = 0;
        float previous = 0, peak = 0;
        for (int i = 0; i < FmSynth.RATE; i++) {
            float sample = synth.next();
            crossings += previous < 0 && sample >= 0 ? 1 : 0;
            peak = Math.max(peak, sample);
            previous = sample;
        }
        assertEquals(440, crossings, 2);
        assertEquals(4084 / 32768F, peak, 0.002F);
        synth.write(0xB0, 0x12);
        for (int i = 0; i < FmSynth.RATE; i++) {
            synth.next();
        }
        assertTrue(synth.isSilent());
    }
}
