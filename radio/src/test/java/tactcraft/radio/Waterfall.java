package tactcraft.radio;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.SplittableRandom;
import javax.imageio.ImageIO;

/** Two minutes of a busy 2 m band and of the GSM and WaveLAN band, as an analyser on a hill shows them. */
final class Waterfall {
    private static final int WIDTH = 1000, HEIGHT = 300, LEFT = 60, TOP = 46;
    private static final long LINE = 400_000;

    public static void main(String[] args) throws Exception {
        Ether ether = new Ether(new FlatWorld(EtherTest::hills), 10, 10, 3);
        SplittableRandom random = new SplittableRandom(4);
        Site analyser = ether.addSite(new Point(0, 130, 0));
        Site near = ether.addSite(new Point(40, EtherTest.hills(40, 30) + 3, 30));
        Site[] sites = new Site[40];
        for (int i = 0; i < sites.length; i++) {
            int x = random.nextInt(-1500, 1500), z = random.nextInt(-1500, 1500);
            sites[i] = ether.addSite(new Point(x, EtherTest.hills(x, z) + 6, z));
        }
        BufferedImage image = new BufferedImage(LEFT + WIDTH + 20, 2 * (TOP + HEIGHT + 34), BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 4; i++) {
            ether.start(sites[i], Antenna.whip(10, 945), Mode.GSM, 936 + 5 * i, 43, Transmission.ALL_SLOTS, 0, "cell");
        }
        Transmission[] voices = new Transmission[8];
        Transmission jammer = null;
        Transmission lan = null;
        for (int y = 0; y < HEIGHT; y++) {
            long now = y * LINE;
            for (int i = 0; i < 12; i++) {
                if (random.nextInt(9) == 0) {
                    ether.send(sites[i], Antenna.whip(3, 145), Mode.AFSK_1200, 144.8 + 0.2 * (i % 2), 40,
                            now + random.nextLong(LINE), 100, i);
                }
            }
            for (int i = 0; i < voices.length; i++) {
                if (random.nextInt(voices[i] == null ? 40 : 12) == 0) {
                    if (voices[i] == null) {
                        voices[i] = ether.start(sites[12 + i], Antenna.whip(0, 145), Mode.FM, 145.2 + 0.075 * i, 37,
                                Transmission.ALL_SLOTS, now, "voice");
                    } else {
                        ether.stop(voices[i], now);
                        voices[i] = null;
                    }
                }
            }
            if (y == 170) {
                jammer = ether.start(sites[30], Antenna.whip(0, 145), Mode.NOISE, 145.3, 43, Transmission.ALL_SLOTS, now, "");
            } else if (y == 225) {
                ether.stop(jammer, now);
            }
            if (y % 40 == 20) {
                lan = ether.start(near, Antenna.whip(0, 915), Mode.WAVELAN, 915, 24, Transmission.ALL_SLOTS, now, "");
            } else if (y % 40 == 35) {
                ether.stop(lan, now);
            }
            for (int i = 0; i < 6; i++) {
                if (random.nextInt(25) == 0) {
                    ether.stop(ether.start(sites[20 + i], Antenna.whip(-3, 900), Mode.GSM, 891 + 5 * (i % 4) + 0.6 * i, 33,
                            1, now, "call"), now + 15 * LINE);
                }
            }
            ether.advance(now + LINE / 2);
            draw(image, TOP, y, ether.spectrum(analyser, Antenna.whip(0, 145), 144.6, 146, WIDTH, 7), -135, -65);
            draw(image, 2 * TOP + HEIGHT + 34, y, ether.spectrum(analyser, Antenna.whip(0, 915), 888, 960, WIDTH, 7), -120, -45);
            ether.advance(now + LINE);
        }
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        axis(g, TOP, "2 м: пакети на 144,8 і 145,0, голос праворуч, згодом глушилка", 144.6, 146, 0.2);
        axis(g, 2 * TOP + HEIGHT + 34, "900 МГц: телефони й WaveLAN на 902–928 ліворуч, вишки праворуч", 888, 960, 10);
        File file = new File(args[0]);
        file.getParentFile().mkdirs();
        ImageIO.write(image, "png", file);
    }

    private static void draw(BufferedImage image, int top, int y, float[] line, double low, double high) {
        for (int x = 0; x < line.length; x++) {
            float level = (float) Math.clamp((line[x] - low) / (high - low), 0, 1);
            image.setRGB(LEFT + x, top + y, Color.HSBtoRGB(0.68F * (1 - level), 1 - level * level * 0.6F, 0.12F + 0.88F * level));
        }
    }

    private static void axis(Graphics2D g, int top, String title, double from, double to, double step) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 17));
        g.drawString(title, LEFT, top - 16);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        g.drawString("0 с", 12, top + 12);
        g.drawString(HEIGHT * LINE / 1_000_000 + " с", 12, top + HEIGHT);
        for (double mhz = Math.ceil(from / step - 1e-6) * step; mhz <= to + 1e-6; mhz += step) {
            int x = LEFT + (int) Math.min(WIDTH - 1, (mhz - from) / (to - from) * WIDTH);
            g.drawLine(x, top + HEIGHT, x, top + HEIGHT + 5);
            g.drawString(step < 1 ? String.format("%.1f", mhz) : String.format("%.0f", mhz), x - 14, top + HEIGHT + 20);
        }
    }
}
