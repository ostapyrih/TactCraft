package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** What the boards of the 286 and the 386 have beyond an XT. */
class AtTest {
    static Console at(Processor processor, int ramKib) {
        return new Console(new Machine(new Machine.Config(processor,
                processor == Processor.I80286 ? Machine.AT_SPEED : Machine.SPEED_386, ramKib, VideoCard.CGA,
                List.of(FloppyType.F1200K), List.of(), List.of(), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
    }

    @ParameterizedTest
    @EnumSource(value = Processor.class, names = {"I80286", "I80386"})
    void theBiosFindsTheProcessorAndTheMemory(Processor processor) {
        Console c = at(processor, 4096);
        c.await("No operating system", 20);
        assertTrue(c.screen().contains(processor.name().substring(1) + " CPU"), c.screen());
        assertTrue(c.screen().contains("640 + 3072 KB OK"), c.screen());
        c = at(processor, 1024);
        c.await("640 + 384 KB OK", 20);
        c = at(processor, 640);
        c.await("640 KB OK", 20);
    }

    @Test
    void sixteenMegabytes() { at(Processor.I80386, 16384).await("640 + 15360 KB OK", 20); }
}
