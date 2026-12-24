package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tactcraft.emulator.Cpu8086.*;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Behaviour the QEMU vectors cannot cover: 8086 quirks, interrupts, ports and scheduling. */
class Cpu8086Test {
    private final Memory mem = new Memory();
    private final List<String> portLog = new ArrayList<>();
    private final PortBus ports = new PortBus() {
        @Override public int in8(int port) { return port & 0xFF; }
        @Override public void out8(int port, int value) { portLog.add("%x=%x".formatted(port, value)); }
    };

    private Cpu8086 cpu(String hex) {
        return Programs.machine(mem, ports, HexFormat.of().parseHex(hex));
    }

    private int word(int address) {
        return mem.read8(address) | mem.read8(address + 1) << 8;
    }

    /** Points a vector at 0000:offset. */
    private void vector(int number, int offset) {
        mem.write8(number * 4, offset);
        mem.write8(number * 4 + 1, offset >> 8);
    }

    @Test
    void startsAtTheResetVector() {
        Cpu8086 cpu = new Cpu8086(mem, ports, () -> 0);
        assertEquals(0xFFFF, cpu.getSeg(CS));
        assertEquals(0, cpu.getIp());
        assertEquals(0xF002, cpu.getFlags());
    }

    @Test
    void runsAWholeProgram() {
        Cpu8086 cpu = cpu(HexFormat.of().formatHex(Programs.SIEVE));
        while (!cpu.isHalted()) {
            assertTrue(cpu.run(1000) <= 1000);
        }
        assertEquals(Programs.PRIMES_BELOW_10000, cpu.getReg(DX));
        assertEquals(0, cpu.run(1000), "a halted CPU must not consume its budget");
    }

    @Test
    void pushSpStoresTheDecrementedValue() {
        cpu("54").run(1);
        assertEquals(0xFFEE, word(0x1FFEE));
    }

    @Test
    void pushedFlagsHaveTheHighBitsSet() {
        cpu("9C").run(1);
        assertEquals(0xF002, word(0x1FFEE));
    }

    @Test
    void shiftCountIsNotMasked() {
        Cpu8086 cpu = cpu("D3E0");  // shl ax,cl
        cpu.setReg(AX, 1);
        cpu.setReg(CX, 32);
        cpu.run(1);
        assertEquals(0, cpu.getReg(AX));
    }

    @Test
    void wordAccessWrapsInsideTheSegment() {
        Cpu8086 cpu = cpu("A3FFFF");  // mov [ffff],ax
        cpu.setSeg(DS, 0x3000);
        cpu.setReg(AX, 0x1234);
        cpu.run(1);
        assertEquals(0x34, mem.read8(0x3FFFF));
        assertEquals(0x12, mem.read8(0x30000));
        assertEquals(0, mem.read8(0x40000));
    }

    @Test
    void addressesWrapAtOneMegabyte() {
        Cpu8086 cpu = cpu("A01000");  // mov al,[0010]
        mem.write8(0, 0x5A);
        cpu.setSeg(DS, 0xFFFF);
        cpu.run(1);
        assertEquals(0x5A, cpu.getReg(AX) & 0xFF);
    }

    @Test
    void romIgnoresWrites() {
        Cpu8086 cpu = cpu("A20000");  // mov [0],al
        mem.load(0xF0000, new byte[] {0x77});
        cpu.setSeg(DS, 0xF000);
        cpu.run(1);
        assertEquals(0x77, mem.read8(0xF0000));
    }

    @Test
    void opcode60IsAnAliasOf70() {
        Cpu8086 cpu = cpu("6410");  // 74 = jz
        cpu.setFlags(ZF);
        cpu.run(1);
        assertEquals(0x112, cpu.getIp());
    }

    @Test
    void divideErrorReturnsAfterTheDivision() {
        Cpu8086 cpu = cpu("F6F3");  // div bl
        vector(0, 0x500);
        cpu.run(1);
        assertEquals(0x500, cpu.getIp());
        assertEquals(0, cpu.getSeg(CS));
        assertEquals(0x102, word(0x1FFEA));
        assertEquals(0x1000, word(0x1FFEC));
    }

    @Test
    void signedDivisionRejectsMinus128() {
        Cpu8086 cpu = cpu("F6FB");  // idiv bl
        vector(0, 0x500);
        cpu.setReg(AX, 0xFF80);
        cpu.setReg(BX, 1);
        cpu.run(1);
        assertEquals(0x500, cpu.getIp());
    }

    @Test
    void softwareInterruptAndReturnRestoreEverything() {
        Cpu8086 cpu = cpu("CD21");
        vector(0x21, 0x500);
        mem.write8(0x500, 0xCF);  // iret
        cpu.setFlags(IF | CF);
        cpu.run(1);
        assertEquals(0, cpu.getFlags() & IF);
        cpu.run(1);
        assertEquals(0x102, cpu.getIp());
        assertEquals(0x1000, cpu.getSeg(CS));
        assertEquals(0xFFF0, cpu.getReg(SP));
        assertEquals(IF | CF, cpu.getFlags() & (IF | CF));
    }

    @Test
    void hardwareInterruptWakesAHaltedCpuOnlyWhenEnabled() {
        Cpu8086 cpu = cpu("F4");
        vector(8, 0x500);
        mem.write8(0x500, 0x90);
        cpu.setInterruptLine(true);
        cpu.run(10);
        assertTrue(cpu.isHalted());
        cpu.setFlags(IF);
        cpu.run(1);
        assertFalse(cpu.isHalted());
        assertEquals(0x501, cpu.getIp());
        assertEquals(0x101, word(0x1FFEA));
    }

    @Test
    void nmiIgnoresTheInterruptFlag() {
        Cpu8086 cpu = cpu("9090");
        vector(2, 0x500);
        mem.write8(0x500, 0x90);
        cpu.raiseNmi();
        cpu.run(1);
        assertEquals(0x501, cpu.getIp());
    }

    @Test
    void stiTakesEffectAfterTheNextInstruction() {
        Cpu8086 cpu = cpu("FB9090");
        vector(8, 0x500);
        cpu.setInterruptLine(true);
        cpu.run(2);
        assertEquals(0x102, cpu.getIp());
        cpu.run(1);
        assertEquals(0x102, word(0x1FFEA));
    }

    @Test
    void trapFlagStepsOneInstruction() {
        Cpu8086 cpu = cpu("9090");
        vector(1, 0x500);
        cpu.setFlags(TF);
        cpu.run(1);
        assertEquals(0x500, cpu.getIp());
        assertEquals(0x101, word(0x1FFEA));
        assertEquals(0, cpu.getFlags() & TF);
    }

    @Test
    void repeatedStringYieldsToTheBudgetAndToInterrupts() {
        Cpu8086 cpu = cpu("F3AA");  // rep stosb
        vector(8, 0x500);
        mem.write8(0x500, 0xCF);  // iret
        cpu.setFlags(IF);
        cpu.setReg(CX, 1000);
        cpu.setReg(DI, 0x2000);
        assertEquals(100, cpu.run(100));
        assertEquals(900, cpu.getReg(CX));
        assertEquals(0x100, cpu.getIp());
        cpu.setInterruptLine(true);
        cpu.run(1);
        cpu.setInterruptLine(false);
        assertEquals(0x100, cpu.getIp());
        assertEquals(900, cpu.run(900));
        assertEquals(0x102, cpu.getIp());
        assertEquals(0x23E8, cpu.getReg(DI));
    }

    @Test
    void endlessPrefixesDoNotHangTheHost() {
        Cpu8086 cpu = cpu("");
        byte[] prefixes = new byte[0x10000];
        java.util.Arrays.fill(prefixes, (byte) 0x26);
        mem.load(0x10000, prefixes);
        assertEquals(5, cpu.run(5));
    }

    @Test
    void portsAreReachable() {
        Cpu8086 cpu = cpu("E460EFE643");  // in al,60 / out dx,ax / out 43,al
        cpu.setReg(DX, 0x3F8);
        cpu.setReg(AX, 0x1200);
        cpu.run(3);
        assertEquals(List.of("3f8=60", "3f9=12", "43=60"), portLog);
    }
}
