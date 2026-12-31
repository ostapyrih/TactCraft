package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The floppy that comes with the sound card. */
class SoundProgramsTest {
    private static final int ESC = 0x01, DOWN = 0x50;
    private final List<CardSound> heard = new ArrayList<>();

    private static MemoryDisk floppy(FloppyType type, Path path) throws Exception {
        return new MemoryDisk(type.geometry(), Files.readAllBytes(path), false);
    }

    private static Path software(String name) { return Path.of(System.getProperty("software"), name); }

    private static Console boot(Processor processor, int speed, VideoCard video, List<IoPort> ports, FloppyType second) throws Exception {
        Console c = new Console(new Machine(new Machine.Config(processor, speed, 640, video,
                List.of(FloppyType.F360K, second), List.of(), ports, new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, floppy(FloppyType.F360K, Path.of(System.getProperty("freedos.image"))));
        c.machine.insertFloppy(1, floppy(FloppyType.F360K, software("sound.img")));
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
        return c;
    }

    private void listen(Console c, int ticks) {
        for (int i = 0; i < ticks; i++) {
            c.run(1);
            heard.add(c.machine.takeSound());
        }
    }

    /** Synthesizes what was heard, and keeps it for human ears. @return the loudest sample */
    private float render(String name) throws Exception {
        FmSynth synth = new FmSynth();
        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        float peak = 0;
        double done = 0;
        for (CardSound sound : heard) {
            int next = 0;
            for (int i = 0; i < FmSynth.RATE / 20; i++) {
                while (next < sound.writes().length && sound.writes()[next] >> 16 <= i * 1000L / FmSynth.RATE) {
                    synth.write(sound.writes()[next] >> 8 & 0xFF, sound.writes()[next++] & 0xFF);
                }
                float sample = synth.next();
                peak = Math.max(peak, Math.abs(sample));
                int value = (int) (sample * 32767);
                pcm.write(value);
                pcm.write(value >> 8);
            }
        }
        Path target = Path.of("build/sounds");
        Files.createDirectories(target);
        try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(target.resolve(name + ".wav")))) {
            out.write("RIFF".getBytes(StandardCharsets.US_ASCII));
            out.writeInt(Integer.reverseBytes(36 + pcm.size()));
            out.write("WAVEfmt ".getBytes(StandardCharsets.US_ASCII));
            for (int value : new int[] {16, 0x10001, FmSynth.RATE, FmSynth.RATE * 2, 0x100002}) {
                out.writeInt(Integer.reverseBytes(value));
            }
            out.write("data".getBytes(StandardCharsets.US_ASCII));
            out.writeInt(Integer.reverseBytes(pcm.size()));
            pcm.writeTo(out);
        }
        return peak;
    }

    private void waitForPrompt(Console c, int seconds) {
        for (int i = 0; i < seconds * 20; i++) {
            listen(c, 1);
            if (c.screen().stripTrailing().endsWith("B:\\>")) {
                return;
            }
        }
        throw new AssertionError("still playing:\n" + c.screen());
    }

    @Test
    void anXtPlaysEveryTune() throws Exception {
        Console c = boot(Processor.I8086, Machine.XT_SPEED, VideoCard.MDA, List.of(IoPort.SOUND_IRQ7), FloppyType.F360K);
        // Seconds from bars and tempo, and a little for the floppy.
        for (Object[] tune : new Object[][] {{"odejoy", 32}, {"shchedr", 37}, {"minuet", 23}, {"blinchyk", 22}}) {
            c.type("cls\rplay " + tune[0] + ".tun\r");
            heard.clear();
            listen(c, 40);
            waitForPrompt(c, 60);
            int length = heard.size() / 20;
            assertTrue(Math.abs(length - (int) tune[1]) <= 5, tune[0] + " took " + length + " s");
            float peak = render((String) tune[0]);
            assertTrue(peak > 0.1 && peak < 0.99, tune[0] + " peaks at " + peak);
        }
        c.type("time\r");
        c.await("Current time", 10);    // the clock went on by itself
        assertTrue(c.screen().contains("10:3"), c.screen());
    }

    @Test
    void menuPlaysRecordings() throws Exception {
        Console c = boot(Processor.I8086, Machine.XT_SPEED, VideoCard.CGA, List.of(IoPort.SOUND_IRQ7), FloppyType.F360K);
        c.type("play\r");
        c.await("DINGDONG", 10);
        c.await("Enter: play", 5);
        while (!c.screen().contains("0:0")) {
            c.press(DOWN);
            c.run(10);
            if (chosen(c).contains("DINGDONG")) {
                c.type("\r");
                listen(c, 40);
                break;
            }
        }
        listen(c, 100);
        int samples = heard.stream().flatMap(s -> s.pieces().stream()).mapToInt(p -> p.samples().length).sum();
        assertTrue(samples >= 24255, samples + " samples");
        assertTrue(heard.stream().flatMap(s -> s.pieces().stream()).allMatch(p -> Math.abs(p.rate() - 11025) < 100));
        assertEquals(CardSound.NONE, c.machine.takeSound());
        c.press(ESC);
        c.await("B:\\>", 5);
    }

    /** The line that is written dark on bright. */
    private static String chosen(Console c) {
        byte[] data = c.machine.frame().data();
        String[] lines = c.screen().split("\n");
        for (int row = 0; row < lines.length; row++) {
            if (data[(row * 80 + 17) * 2 + 1] == 0x70 && row < 18) {
                return lines[row];
            }
        }
        return "";
    }

    @Test
    void complainsWithoutACard() throws Exception {
        Console c = boot(Processor.I8086, Machine.XT_SPEED, VideoCard.MDA, List.of(), FloppyType.F360K);
        c.type("play\r");
        c.await("There is no sound card", 10);
    }

    @Test
    void tellsTheLineOfAMistake() throws Exception {
        Console c = boot(Processor.I8086, Machine.XT_SPEED, VideoCard.MDA, List.of(IoPort.SOUND_IRQ5), FloppyType.F360K);
        for (String line : new String[] {"copy con a:x.tun", "tempo 100", "1 piano cde", "1 cxe"}) {
            c.type(line + "\r");
            c.run(40);
        }
        c.press(0x40);  // F6: the end
        c.type("\r");
        c.run(60);
        c.type("play a:x.tun\r");
        c.await("mistake in line 3", 10);
    }
}
