package tactcraft.console;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/** Plays a cartridge by a script and takes pictures: java Shot game.nes folder 60 START:3 30 RIGHT+A:20 !name 10 2UP:5 ... */
final class Shot {
    private Shot() { }

    static int buttons(String names) {
        int value = 0;
        for (String name : names.split("\\+")) {
            value |= switch (name) {
                case "A" -> Simeiko.A; case "B" -> Simeiko.B; case "SELECT" -> Simeiko.SELECT; case "START" -> Simeiko.START;
                case "UP" -> Simeiko.UP; case "DOWN" -> Simeiko.DOWN; case "LEFT" -> Simeiko.LEFT; case "RIGHT" -> Simeiko.RIGHT;
                default -> throw new IllegalArgumentException(name);
            };
        }
        return value;
    }

    static void save(Simeiko console, File to) throws Exception {
        int[] pixels = new int[Simeiko.WIDTH * Simeiko.HEIGHT];
        console.render(pixels);
        BufferedImage image = new BufferedImage(Simeiko.WIDTH, Simeiko.HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < pixels.length; i++) {
            int abgr = pixels[i];
            image.setRGB(i % Simeiko.WIDTH, i / Simeiko.WIDTH, abgr & 0xFF00 | (abgr & 0xFF) << 16 | abgr >> 16 & 0xFF);
        }
        javax.imageio.ImageIO.write(image, "png", to);
    }

    public static void main(String[] arguments) throws Exception {
        Simeiko console = new Simeiko(Rom.of(Files.readAllBytes(Path.of(arguments[0]))));
        for (int i = 2; i < arguments.length; i++) {
            String step = arguments[i];
            if (step.startsWith("!")) {
                save(console, new File(arguments[1], step.substring(1) + ".png"));
                continue;
            }
            int first = 0, second = 0, frames;
            if (step.contains(":")) {
                String names = step.substring(0, step.indexOf(':'));
                frames = Integer.parseInt(step.substring(step.indexOf(':') + 1));
                if (names.startsWith("2")) {
                    second = buttons(names.substring(1));
                } else {
                    first = buttons(names);
                }
            } else {
                frames = Integer.parseInt(step);
            }
            for (int n = 0; n < frames; n++) {
                console.frame(first, second);
            }
        }
    }
}
