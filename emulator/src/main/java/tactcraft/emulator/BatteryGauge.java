package tactcraft.emulator;

/**
 * What a portable computer knows about its battery. Five ports that can only be read, from {@link #BASE}:
 * 0 always B7h, 1 percent, 2 bit 0 on the mains and bit 1 charging, 3-4 minutes that are left, FFFFh when nobody knows.
 * Computers without a battery do not have them. The host tells the state again after a load, so it is not saved.
 */
public record BatteryGauge(int percent, boolean mains, boolean charging, int minutes) {
    static final int BASE = 0x2D0, SIZE = 5;
    public static final int UNKNOWN = 0xFFFF;

    int read(int port) {
        return switch (port) {
            case 0 -> 0xB7;
            case 1 -> percent;
            case 2 -> (mains ? 1 : 0) | (charging ? 2 : 0);
            case 3 -> minutes & 0xFF;
            default -> minutes >> 8 & 0xFF;
        };
    }
}
