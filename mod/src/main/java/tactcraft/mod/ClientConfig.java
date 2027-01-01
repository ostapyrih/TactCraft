package tactcraft.mod;

import net.neoforged.neoforge.common.ModConfigSpec;

/** What each player chooses for themselves. */
public final class ClientConfig {
    public static final ModConfigSpec.BooleanValue CRT;
    static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        CRT = b.comment("Whether the picture of a game console looks like on a picture tube. The window of the console has a button for it.").define("crt", true);
        SPEC = b.build();
    }

    private ClientConfig() { }
}
