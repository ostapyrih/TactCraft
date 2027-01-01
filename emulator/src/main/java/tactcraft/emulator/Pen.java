package tactcraft.emulator;

/**
 * The pen for the display of a palmtop. Six ports that can only be read, from {@link #BASE}: 0 always 9Eh, 1 how often it
 * came down since this port was read, 2-3 and 4 the place on a display of 640 x 200 points, 5 whether it touches now.
 * Computers without such a display do not have them. A tap that nobody has looked at is lost when the computer is saved.
 */
final class Pen {
    static final int BASE = 0x2D8, SIZE = 6;
    private static final int WIDTH = 640, HEIGHT = 200, NEAR = 12;
    private int x, y, taps;
    private boolean down;

    void move(int toX, int toY, boolean touches) {
        int newX = Math.clamp(toX, 0, WIDTH - 1), newY = Math.clamp(toY, 0, HEIGHT - 1);
        if (touches && !down) {
            boolean same = Math.abs(newX - x) <= NEAR && Math.abs(newY - y) <= NEAR;
            taps = same ? Math.min(taps + 1, 255) : 1;  // what was touched elsewhere before is no longer known
        }
        if (touches) {  // lifting it does not move it
            x = newX;
            y = newY;
        }
        down = touches;
    }

    int read(int port) {
        return switch (port) {
            case 0 -> 0x9E;
            case 1 -> {
                int seen = taps;
                taps = 0;
                yield seen;
            }
            case 2 -> x & 0xFF;
            case 3 -> x >> 8;
            case 4 -> y;
            default -> down ? 1 : 0;
        };
    }
}
