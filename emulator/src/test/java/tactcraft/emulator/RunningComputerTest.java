package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayDeque;
import java.util.List;
import org.junit.jupiter.api.Test;

class RunningComputerTest {
    private final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
    private final byte[] cmos = new byte[128];
    private final RunningComputer computer = new RunningComputer(
            new Machine(Console.config(Machine.XT_SPEED, FloppyType.F360K, List.of(), cmos)), cmos, tasks::add);

    @Test
    void skipsTicksInsteadOfQueueingThem() {
        for (int i = 0; i < 10; i++) {
            computer.tick();
        }
        assertEquals(1, tasks.size());
        assertEquals(9, computer.skippedTicks());
    }

    @Test
    void aCommandCanTryAgainInTheNextTick() {
        int[] tries = {0};
        RunningComputer.Command[] command = new RunningComputer.Command[1];
        command[0] = m -> {
            tries[0]++;
            computer.submit(command[0]);
        };
        computer.submit(command[0]);
        for (int i = 1; i <= 3; i++) {
            computer.tick();
            tasks.remove().run();
            assertEquals(i, tries[0]);
        }
    }

    @Test
    void stopRunsQueuedCommandsThenTheLastOne() {
        StringBuilder log = new StringBuilder();
        computer.tick();
        computer.submit(m -> log.append("queued "));
        var done = computer.stop(m -> log.append("last"));
        while (!tasks.isEmpty()) {
            tasks.remove().run();
        }
        assertTrue(done.isDone());
        assertEquals("queued last", log.toString());
        computer.tick();
        assertTrue(tasks.isEmpty());
    }

    @Test
    void aFailureStopsTheComputerButStillLetsItClose() {
        computer.submit(m -> { throw new java.io.IOException("broken"); });
        computer.tick();
        tasks.remove().run();
        assertTrue(computer.hasFailed());
        boolean[] closed = {false};
        computer.stop(m -> closed[0] = true);
        tasks.remove().run();
        assertTrue(closed[0]);
    }
}
