package tactcraft.emulator;

/** Run with: gradle :emulator:benchmark */
public final class Benchmark {
    private static final double IBM_PC_MIPS = 0.33;

    public static void main(String[] args) {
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
