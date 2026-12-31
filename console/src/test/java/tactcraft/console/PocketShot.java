package tactcraft.console;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/** Plays two pocket consoles with a cable by a script, the second one with colours: java PocketShot game.gb folder 120 A:3 2A+LEFT:5 !name ... Buttons of the second one begin with 2. */
final class PocketShot {
    private PocketShot() { }

    static int buttons(String names) {
        int value = 0;
        for (String name : names.split("\\+")) {
            value |= switch (name) {
                case "A" -> PocketKhlop.A; case "B" -> PocketKhlop.B; case "SELECT" -> PocketKhlop.SELECT; case "START" -> PocketKhlop.START;
                case "UP" -> PocketKhlop.UP; case "DOWN" -> PocketKhlop.DOWN; case "LEFT" -> PocketKhlop.LEFT; case "RIGHT" -> PocketKhlop.RIGHT;
                default -> throw new IllegalArgumentException(name);
            };
        }
        return value;
    }

    public static void main(String[] arguments) throws Exception {
        PocketRom rom = PocketRom.of(Files.readAllBytes(Path.of(arguments[0])));
        PocketKhlop[] consoles = {new PocketKhlop(rom, 1), new PocketKhlop(rom, 1, true)};
        for (int i = 2; i < arguments.length; i++) {
            String step = arguments[i];
            if (step.startsWith("!")) {
                BufferedImage image = new BufferedImage(PocketKhlop.WIDTH * 2 + 8, PocketKhlop.HEIGHT, BufferedImage.TYPE_INT_RGB);
                for (int c = 0; c < 2; c++) {
                    int[] pixels = new int[PocketKhlop.WIDTH * PocketKhlop.HEIGHT];
                    consoles[c].render(pixels);
                    for (int p = 0; p < pixels.length; p++) {
                        int abgr = pixels[p];
                        image.setRGB(p % PocketKhlop.WIDTH + c * (PocketKhlop.WIDTH + 8), p / PocketKhlop.WIDTH, abgr & 0xFF00 | (abgr & 0xFF) << 16 | abgr >> 16 & 0xFF);
                    }
                }
                javax.imageio.ImageIO.write(image, "png", new File(arguments[1], step.substring(1) + ".png"));
                continue;
            }
            int[] down = new int[2];
            String[] parts = step.split(":");
            if (parts.length > 1) {
                boolean second = parts[0].startsWith("2");
                down[second ? 1 : 0] = buttons(second ? parts[0].substring(1) : parts[0]);
            }
            for (int f = Integer.parseInt(parts[parts.length - 1]); f > 0; f--) {
                PocketKhlop.frame(consoles[0], down[0], consoles[1], down[1]);
            }
        }
    }
}
