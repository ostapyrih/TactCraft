package tactcraft.emulator;

/** Run with: gradle :emulator:benchmark */
public final class Benchmark {
    private static final double IBM_PC_MIPS = 0.33;

    public static void main(String[] args) throws java.io.IOException {
        for (boolean paged : new boolean[] {false, true}) {
            Memory mem = new Memory(1024);
            mem.mapRam(0, 0xA0000);
            Cpu386 cpu = Cpu386Test.flat(mem);
            if (paged) {
                Cpu386Test.turnPagingOn(cpu, mem);
            }
            mem.load(0x1000, Benchmark.class.getResourceAsStream("/sieve32.bin").readAllBytes());
            cpu.setIp(0x1000);
            cpu.setReg(Cpu.SP, 0x8000);
            cpu.setReg(Cpu.SI, 0x110000);
            for (int round = 1; round <= 4; round++) {
                long executed = 0, start = System.nanoTime();
                while (executed < 100_000_000L) {
                    executed += cpu.run(50_000);
                }
                System.out.printf("386%s: %.0f million instructions/s%n", paged ? " with paging" : "", executed * 1000.0 / (System.nanoTime() - start));
            }
        }
        Cpu8086 cpu = Programs.machine(new Memory(), PortBus.EMPTY, Programs.SIEVE);
        cpu.setFlags(0);
        for (int round = 1; round <= 5; round++) {
            long executed = 0;
            long start = System.nanoTime();
            while (executed < 200_000_000L) {
                executed += cpu.run(16_500);  // one game tick of an IBM PC
                if (cpu.isHalted()) {
                    cpu.reset();
                    for (int s = 0; s < 4; s++) {
                        cpu.setSeg(s, 0x1000);
                    }
                    cpu.setIp(0x100);
                    cpu.setReg(Cpu8086.SP, 0xFFF0);
                }
            }
            double mips = executed * 1000.0 / (System.nanoTime() - start);
            System.out.printf("round %d: %.0f million instructions/s, about %.0f busy IBM PCs per core%n",
                    round, mips, mips / IBM_PC_MIPS);
        }
    }
}
