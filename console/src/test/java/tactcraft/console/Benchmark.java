package tactcraft.console;

import java.nio.file.Files;
import java.nio.file.Path;

/** How long a second of a game takes on one core. */
final class Benchmark {
    private Benchmark() { }

    public static void main(String[] arguments) throws Exception {
        for (String file : arguments) {
            Simeiko console = new Simeiko(Rom.of(Files.readAllBytes(Path.of(file))));
            int[] pixels = new int[Simeiko.WIDTH * Simeiko.HEIGHT];
            for (int round = 0; round < 4; round++) {
                long start = System.nanoTime();
                for (int i = 0; i < 600; i++) {
                    console.frame(0, 0);
                    console.render(pixels);
                    console.takeSound();
                }
                System.out.printf("%s: %.2f ms per picture, state %d bytes%n", Path.of(file).getFileName(), (System.nanoTime() - start) / 600e6, console.save().length);
            }
        }
    }
}
