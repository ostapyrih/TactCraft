package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

/** Protected mode, paging, tasks and virtual 8086 mode. */
class Cpu386Test {
    /** A processor in 32-bit protected mode with all segments covering all of memory. */
    static Cpu386 flat(Memory mem) {
        Cpu386 cpu = new Cpu386(true, mem, PortBus.EMPTY, () -> 0);
        mem.setA20(true);
        long code = 0x00CF9B000000FFFFL, data = 0x00CF93000000FFFFL;
        for (int i = 0; i < 4; i++) {
            mem.write32(0x808 + i * 4, (int) ((i < 2 ? code : data) >>> (i & 1) * 32));
        }
        mem.write16(0x700, 0x17);
        mem.write32(0x702, 0x800);
        // LGDT [700h]; MOV EAX,CR0; INC AX; MOV CR0,EAX; JMP DWORD 8:514h
        byte[] boot = HexFormat.of().parseHex("0f01160007" + "0f20c0" + "40" + "0f22c0" + "66ea140500000800"
                + "b810000000" + "8ed8" + "8ec0" + "8ed0" + "8ee0" + "8ee8");
        mem.load(0x500, boot);
        for (int i = 0; i < 6; i++) {
            cpu.setSeg(i, 0);
        }
        cpu.setIp(0x500);
        cpu.run(11);
        assertEquals(0x10, cpu.getSeg(Cpu.GS));
        return cpu;
    }

    /** Maps the first 4 MiB one to one, with tables at 60000h. */
    static void turnPagingOn(Cpu386 cpu, Memory mem) {
        mem.write32(0x60000, 0x61007);
        for (int i = 0; i < 1024; i++) {
            mem.write32(0x61000 + i * 4, i << 12 | 7);
        }
        // MOV EAX,60000h; MOV CR3,EAX; MOV EAX,CR0; OR EAX,80000000h; MOV CR0,EAX
        mem.load(0x500, HexFormat.of().parseHex("b8000006000f22d80f20c00d000000800f22c0"));
        cpu.setIp(0x500);
        cpu.run(5);
    }

    /** The program prints a letter for each part that works. QEMU agrees, except that it does not check limits (S). */
    @Test
    void protectedModeOfThe386() throws IOException {
        assertEquals("PTLGSNVCIRABEDWpdfvxr", run(true, "/protected-386.bin", false));
    }

    @Test
    void protectedModeOfThe286() throws IOException {
        assertEquals("PTLGSNVCIRABED", run(false, "/protected-286.bin", false));
    }

    @Test
    void stateSurvivesSavingAfterEveryInstruction() throws IOException {
        assertEquals("PTLGSNVCIRABEDWpdfvxr", run(true, "/protected-386.bin", true));
    }

    @Test
    void aFaultWithoutHandlersShutsDown() {
        Memory mem = new Memory();
        mem.mapRam(0, 0x10000);
        Cpu386 cpu = flat(mem);
        cpu.setIp(0x1000);
        mem.write16(0x1000, 0x0B0F);  // UD2, and the vectors of real mode mean nothing here
        cpu.run(100);
        assertTrue(cpu.isShutDown());
        cpu.reset();
        assertEquals(0xFFF0, cpu.getIp());
    }

    private static String run(boolean is386, String program, boolean saving) throws IOException {
        Memory mem = new Memory();
        mem.mapRam(0, 0xA0000);
        mem.setA20(true);
        mem.load(0x10000, Cpu386Test.class.getResourceAsStream(program).readAllBytes());
        StringBuilder out = new StringBuilder();
        PortBus ports = new PortBus() {
            @Override
            public int in8(int port) { return 0xFF; }

            @Override
            public void out8(int port, int value) {
                if (port == 0xE9) {
                    out.append((char) value);
                }
            }
        };
        Cpu386 cpu = new Cpu386(is386, mem, ports, () -> 0);
        cpu.setSeg(Cpu.CS, 0x1000);
        cpu.setIp(0);
        for (int i = 0; i < 40_000 && !cpu.isHalted() && !cpu.isShutDown(); i++) {
            cpu.run(1);
            if (saving && (i < 2_000 || i % 50 == 0)) {
                ByteArrayOutputStream state = new ByteArrayOutputStream();
                cpu.save(new DataOutputStream(state));
                cpu = new Cpu386(is386, mem, ports, () -> 0);
                cpu.load(new DataInputStream(new ByteArrayInputStream(state.toByteArray())));
            }
        }
        assertTrue(cpu.isHalted(), () -> "stuck after " + out);
        return out.toString();
    }
}
