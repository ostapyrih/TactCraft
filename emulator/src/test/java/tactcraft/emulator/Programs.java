package tactcraft.emulator;

import java.util.HexFormat;

/** Machine code shared by the tests and the benchmark. */
final class Programs {
    /**
     * Assembled for offset 0x100. Sieves the numbers below 10000 into DS:1000, leaves the number
     * of primes in DX, halts, and starts over when woken.
     */
    static final byte[] SIEVE = HexFormat.of().parseHex("bf0010b91027b001fcf3aabe020089f0f7e609d2751e3d1027731980bc001000740f89c3c68700100001f381fb102772f346ebdabe0210b90e2731d2ac9801c2e2faf4ebbb");
    static final int PRIMES_BELOW_10000 = 1229;

    private Programs() { }

    /** A CPU with 640 KiB of RAM, all segments at 0x1000 and the code at 1000:0100. */
    static Cpu8086 machine(Memory mem, PortBus ports, byte[] code) {
        mem.mapRam(0, 640 * 1024);
        mem.load(0x10100, code);
        Cpu8086 cpu = new Cpu8086(mem, ports, () -> 8);
        for (int s = 0; s < 4; s++) {
            cpu.setSeg(s, 0x1000);
        }
        cpu.setIp(0x100);
        cpu.setReg(Cpu8086.SP, 0xFFF0);
        return cpu;
    }
}
