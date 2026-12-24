package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;

/** Compares single instructions with QEMU. See tools/generate_vectors.py for the format. */
class CpuVectorTest {
    private static final String[] NAMES =
            {"AX", "CX", "DX", "BX", "SP", "BP", "SI", "DI", "ES", "CS", "SS", "DS", "IP", "FLAGS"};

    @Test
    void matchesQemu() throws Exception {
        byte[] pattern = new byte[Memory.SIZE];
        for (int a = 0; a < pattern.length; a++) {
            pattern[a] = (byte) (a * 31 + (a >> 8) * 17 + (a >> 5));
        }
        Memory mem = new Memory();
        mem.mapRam(0, Memory.SIZE);
        mem.load(0, pattern);
        Cpu8086 cpu = new Cpu8086(mem, PortBus.EMPTY, () -> 0);
        List<String> failures = new ArrayList<>();
        int count = 0;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(getClass().getResourceAsStream("/cpu-vectors.txt.gz"))))) {
            for (String line; (line = in.readLine()) != null; count++) {
                String problem = check(cpu, mem, pattern, line);
                if (problem != null) {
                    failures.add(problem + "   " + line);
                }
            }
        }
        assertTrue(count > 10_000, "vectors are missing");
        assertEquals(0, failures.size(), () -> failures.size() + " mismatches:\n"
                + String.join("\n", failures.subList(0, Math.min(40, failures.size()))));
    }

    private static String check(Cpu8086 cpu, Memory mem, byte[] pattern, String line) {
        String[] fields = line.split("\\|", -1);
        byte[] code = HexFormat.of().parseHex(fields[0]);
        int[] before = parse(fields[1]);
        int[] after = parse(fields[2]);
        int mask = Integer.parseInt(fields[3], 16);

        for (int i = 0; i < 8; i++) {
            cpu.setReg(i, before[i]);
        }
        for (int i = 0; i < 4; i++) {
            cpu.setSeg(i, before[8 + i]);
        }
        cpu.setIp(before[12]);
        cpu.setFlags(before[13]);
        int start = (before[9] << 4) + before[12];
        mem.load(start, code);
        do {
            cpu.run(1);  // a repeated string instruction stays put until it is finished
        } while (cpu.getIp() == before[12] && isRepeated(code));

        // Undo the code and every expected write; memory must then equal the pattern again.
        mem.load(start, Arrays.copyOfRange(pattern, start, start + code.length));
        String memoryProblem = null;
        if (!fields[4].isEmpty()) {
            for (String write : fields[4].split(",")) {
                String[] pair = write.split("=");
                int address = Integer.parseInt(pair[0], 16);
                int value = Integer.parseInt(pair[1], 16);
                if (mem.read8(address) != value) {
                    memoryProblem = "memory at %x: expected %x, got %x".formatted(address, value, mem.read8(address));
                }
                mem.write8(address, pattern[address]);
            }
        }
        int stray = mem.mismatch(pattern);
        if (stray >= 0) {
            memoryProblem = "unexpected write at %x".formatted(stray);
            mem.load(0, pattern);
        }

        for (int i = 0; i < 13; i++) {
            int value = i < 8 ? cpu.getReg(i) : i < 12 ? cpu.getSeg(i - 8) : cpu.getIp();
            if (value != after[i]) {
                return "%s: expected %x, got %x".formatted(NAMES[i], after[i], value);
            }
        }
        if ((cpu.getFlags() & mask) != (after[13] & mask)) {
            return "FLAGS: expected %x, got %x".formatted(after[13] & mask, cpu.getFlags() & mask);
        }
        return memoryProblem;
    }

    private static boolean isRepeated(byte[] code) {
        int op = code[0] & 0xFF;
        if ((op & 0xE7) == 0x26) {
            op = code[1] & 0xFF;
        }
        return op == 0xF2 || op == 0xF3;
    }

    private static int[] parse(String s) {
        return Arrays.stream(s.split(" ")).mapToInt(v -> Integer.parseInt(v, 16)).toArray();
    }
}
