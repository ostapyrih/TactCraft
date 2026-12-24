package tactcraft.mod;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Settings that are needed before a world is loaded, one file for the whole game. */
public final class CommonConfig {
    public static final ModConfigSpec.BooleanValue CRAFTABLE_SOFTWARE;
    static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        CRAFTABLE_SOFTWARE = b.comment("Whether the FreeDOS floppy has a recipe. For worlds without villagers. Takes effect after /reload.")
                .define("craftableSoftware", false);
        SPEC = b.build();
    }

    private CommonConfig() { }
}
