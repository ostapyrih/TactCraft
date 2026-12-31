package tactcraft.console;
import java.nio.file.*; import java.util.*;
/** Compares the processor with a log of a real one. */
class Scratch {
    public static void main(String[] a) throws Exception {
        Simeiko c = new Simeiko(Rom.of(Files.readAllBytes(Path.of(a[0]))));
        c.cpu().pc = 0xC000; c.cpu().stack = 0xFD; long off = -1; int n = 0;
        for (String l : Files.readAllLines(Path.of(a[1]))) {
            var p = c.cpu();
            String now = String.format("%04X A:%02X X:%02X Y:%02X P:%02X SP:%02X", p.pc, p.a, p.x, p.y, p.status, p.stack);
            String want = l.substring(0, 4) + " " + l.substring(48, 73);
            int i = l.indexOf("CYC:"); long cyc = Long.parseLong(l.substring(i + 4).trim());
            boolean cpuCycles = cyc > 341 || l.contains("PPU:");
            if (off < 0) off = c.cycles() - cyc;
            if (!now.equals(want) || cpuCycles && c.cycles() - off != cyc) { System.out.println(n + "\n" + l + "\n" + now + " " + (c.cycles() - off)); return; }
            n++; p.wanted = false; p.step();
        }
        System.out.println("all " + n + " lines, " + c.look(2) + " " + c.look(3));
    }
}
