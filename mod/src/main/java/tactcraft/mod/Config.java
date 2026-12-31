package tactcraft.mod;

import net.neoforged.neoforge.common.ModConfigSpec;
import tactcraft.emulator.Machine;

/** Server settings, one file per world. */
public final class Config {
    public static final ModConfigSpec.IntValue WORKER_THREADS;
    public static final ModConfigSpec.IntValue MAX_RUNNING;
    public static final ModConfigSpec.IntValue XT_SPEED, AT_SPEED, SPEED_386;
    public static final ModConfigSpec.BooleanValue OVERHEATING;
    public static final ModConfigSpec.DoubleValue RADIO_SCALE;
    public static final ModConfigSpec.DoubleValue RADIO_FADING;
    public static final ModConfigSpec.BooleanValue TELEPHONES_LOAD_CHUNKS;
    public static final ModConfigSpec.IntValue ARCHIVE_MEGABYTES;
    public static final ModConfigSpec.BooleanValue ARCHIVE_UPLOADS;
    static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        WORKER_THREADS = b.comment("Threads that simulate computers. The game itself never waits for them.")
                .worldRestart().defineInRange("workerThreads", 2, 1, 16);
        MAX_RUNNING = b.comment("Computers that may be switched on at the same time in the whole world.")
                .defineInRange("maxRunningComputers", 64, 0, 4096);
        XT_SPEED = b.comment("Instructions per second of an 8086. The real one managed about 330000.")
                .defineInRange("xtSpeed", Machine.XT_SPEED, 50_000, 10_000_000);
        AT_SPEED = b.comment("Instructions per second of a 286. The real one managed about 1200000.")
                .defineInRange("atSpeed", Machine.AT_SPEED, 50_000, 20_000_000);
        SPEED_386 = b.comment("Instructions per second of a 386. The real one managed about 4000000. Lower it if many of them run at once.")
                .defineInRange("speed386", Machine.SPEED_386, 50_000, 40_000_000);
        OVERHEATING = b.comment("Whether a computer that is too hot makes errors and stops.")
                .define("overheating", true);
        RADIO_SCALE = b.comment("How many metres a block counts for radio waves. More makes every range shorter in blocks.")
                .worldRestart().defineInRange("radioMetresPerBlock", 10.0, 1, 1000);
        RADIO_FADING = b.comment("Extra loss of radio waves along the ground, dB per 1000 blocks. 0 is pure physics.")
                .worldRestart().defineInRange("radioFadingPer1000Blocks", 10.0, 0, 1000);
        TELEPHONES_LOAD_CHUNKS = b.comment("Whether a lifted telephone keeps its exchange and the computer there running when nobody is near them.")
                .define("telephonesLoadChunks", true);
        ARCHIVE_MEGABYTES = b.comment("What all programs in the ender archive may take on the disk of the server, MB. One takes 1.44 MB at most.")
                .worldRestart().defineInRange("archiveMegabytes", 64, 2, 4096);
        ARCHIVE_UPLOADS = b.comment("Whether players may put programs into the ender archive.")
                .define("archiveUploads", true);
        SPEC = b.build();
    }

    private Config() { }
}
