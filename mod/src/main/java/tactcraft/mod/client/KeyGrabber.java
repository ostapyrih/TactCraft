package tactcraft.mod.client;

/** A screen that gets every key before Minecraft does something with it. */
public interface KeyGrabber {
    /** @return false when Minecraft should handle the key as usual */
    boolean grabKey(int key, int scan, int action, int modifiers);
}
