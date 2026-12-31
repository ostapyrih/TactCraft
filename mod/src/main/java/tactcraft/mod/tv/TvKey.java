package tactcraft.mod.tv;

/** What a button at a television or on its remote control does. */
public enum TvKey {
    POWER, CHANNEL_DOWN, CHANNEL_UP, VOLUME_DOWN, VOLUME_UP, INPUT,
    /** Each click a bit louder; after the loudest it starts at silence. */
    VOLUME_KNOB,
    CHANNEL_1, CHANNEL_2, CHANNEL_3, CHANNEL_4, CHANNEL_5, CHANNEL_6, CHANNEL_7, CHANNEL_8, CHANNEL_9;

    public static TvKey channel(int number) { return values()[CHANNEL_1.ordinal() + number - 1]; }

    /** 1 to 9, or 0 for other buttons. */
    public int channel() { return Math.max(0, ordinal() - CHANNEL_1.ordinal() + 1); }

    public String label() { return "gui.tactcraft." + (channel() > 0 ? "tv_channel" : this == POWER ? "power" : "tv_" + name().toLowerCase(java.util.Locale.ROOT)); }
}
