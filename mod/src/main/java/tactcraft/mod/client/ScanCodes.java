package tactcraft.mod.client;

import java.util.Set;
import org.lwjgl.glfw.GLFW;

/** Maps physical keys to the scan codes of the 83-key XT keyboard. */
final class ScanCodes {
    private static final int[] CODES = new int[GLFW.GLFW_KEY_LAST + 1];

    static {
        row(0x02, "1234567890-=");
        row(0x10, "QWERTYUIOP[]");
        row(0x1E, "ASDFGHJKL;'`");
        row(0x2B, "\\ZXCVBNM,./");
        for (int i = 0; i < 10; i++) {
            CODES[GLFW.GLFW_KEY_F1 + i] = 0x3B + i;
        }
        int[][] others = {
                {GLFW.GLFW_KEY_ESCAPE, 0x01}, {GLFW.GLFW_KEY_BACKSPACE, 0x0E}, {GLFW.GLFW_KEY_TAB, 0x0F},
                {GLFW.GLFW_KEY_ENTER, 0x1C}, {GLFW.GLFW_KEY_LEFT_CONTROL, 0x1D}, {GLFW.GLFW_KEY_RIGHT_CONTROL, 0x1D},
                {GLFW.GLFW_KEY_LEFT_SHIFT, 0x2A}, {GLFW.GLFW_KEY_RIGHT_SHIFT, 0x36}, {GLFW.GLFW_KEY_KP_MULTIPLY, 0x37},
                {GLFW.GLFW_KEY_LEFT_ALT, 0x38}, {GLFW.GLFW_KEY_RIGHT_ALT, 0x38}, {GLFW.GLFW_KEY_SPACE, 0x39},
                {GLFW.GLFW_KEY_CAPS_LOCK, 0x3A}, {GLFW.GLFW_KEY_NUM_LOCK, 0x45}, {GLFW.GLFW_KEY_SCROLL_LOCK, 0x46},
                {GLFW.GLFW_KEY_KP_7, 0x47}, {GLFW.GLFW_KEY_KP_8, 0x48}, {GLFW.GLFW_KEY_KP_9, 0x49},
                {GLFW.GLFW_KEY_KP_SUBTRACT, 0x4A}, {GLFW.GLFW_KEY_KP_4, 0x4B}, {GLFW.GLFW_KEY_KP_5, 0x4C},
                {GLFW.GLFW_KEY_KP_6, 0x4D}, {GLFW.GLFW_KEY_KP_ADD, 0x4E}, {GLFW.GLFW_KEY_KP_1, 0x4F},
                {GLFW.GLFW_KEY_KP_2, 0x50}, {GLFW.GLFW_KEY_KP_3, 0x51}, {GLFW.GLFW_KEY_KP_0, 0x52},
                {GLFW.GLFW_KEY_KP_DECIMAL, 0x53}, {GLFW.GLFW_KEY_KP_DIVIDE, 0x35}, {GLFW.GLFW_KEY_KP_ENTER, 0x1C},
                // Keys the XT did not have act as their twins on the number pad.
                {GLFW.GLFW_KEY_HOME, 0x47}, {GLFW.GLFW_KEY_UP, 0x48}, {GLFW.GLFW_KEY_PAGE_UP, 0x49},
                {GLFW.GLFW_KEY_LEFT, 0x4B}, {GLFW.GLFW_KEY_RIGHT, 0x4D}, {GLFW.GLFW_KEY_END, 0x4F},
                {GLFW.GLFW_KEY_DOWN, 0x50}, {GLFW.GLFW_KEY_PAGE_DOWN, 0x51}, {GLFW.GLFW_KEY_INSERT, 0x52},
                {GLFW.GLFW_KEY_DELETE, 0x53}};
        for (int[] pair : others) {
            CODES[pair[0]] = pair[1];
        }
    }

    /** Keys that came with the AT and send 0E0h before their code. */
    private static final Set<Integer> GREY = Set.of(GLFW.GLFW_KEY_RIGHT_CONTROL, GLFW.GLFW_KEY_RIGHT_ALT, GLFW.GLFW_KEY_KP_ENTER,
            GLFW.GLFW_KEY_KP_DIVIDE, GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT,
            GLFW.GLFW_KEY_END, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_PAGE_DOWN, GLFW.GLFW_KEY_INSERT, GLFW.GLFW_KEY_DELETE);
    /** Added to the codes of those keys. */
    static final int PREFIXED = 0x100;

    private ScanCodes() { }

    /** As {@link #of}, for a computer that knows the newer keys. */
    static int ofAt(int glfwKey) {
        return glfwKey == GLFW.GLFW_KEY_F11 ? 0x57 : glfwKey == GLFW.GLFW_KEY_F12 ? 0x58
                : of(glfwKey) | (GREY.contains(glfwKey) ? PREFIXED : 0);
    }

    private static void row(int first, String keys) {
        for (int i = 0; i < keys.length(); i++) {
            CODES[keys.charAt(i)] = first + i;  // GLFW names printable keys by their US character
        }
    }

    /** The scan code, or 0 for keys an XT keyboard has no counterpart for. */
    static int of(int glfwKey) {
        return glfwKey >= 0 && glfwKey < CODES.length ? CODES[glfwKey] : 0;
    }
}
