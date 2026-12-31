package tactcraft.mod;

import java.util.List;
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
    public static final ModConfigSpec.IntValue ARCHIVE_CACHE_MEGABYTES;
    public static final ModConfigSpec.BooleanValue ARCHIVE_UPLOADS;
    public static final ModConfigSpec.BooleanValue ARCHIVE_GITHUB;
    public static final ModConfigSpec.ConfigValue<String> ARCHIVE_TOPIC;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ARCHIVE_AUTHORS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ARCHIVE_HIDDEN;
    public static final ModConfigSpec.BooleanValue CARTRIDGE_FILES, CARTRIDGE_WRITING;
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
        ARCHIVE_CACHE_MEGABYTES = b.comment("What each ender archive may keep of the programs that it has fetched from GitHub, MB. The oldest go first.")
                .worldRestart().defineInRange("archiveCacheMegabytes", 16, 2, 1024);
        ARCHIVE_UPLOADS = b.comment("Whether players may put programs into the ender archive.")
                .define("archiveUploads", true);
        ARCHIVE_GITHUB = b.comment("Whether the ender archive also offers programs from public repositories on GitHub. The fetched ones of all archives together take as much again on the disk.")
                .worldRestart().define("archiveGithub", true);
        ARCHIVE_TOPIC = b.comment("The topic that authors put on such a repository.")
                .worldRestart().define("archiveTopic", "tactcraft-software", o -> o instanceof String s && s.matches("[a-z0-9][a-z0-9-]{0,49}"));
        ARCHIVE_AUTHORS = b.comment("If not empty, only programs of these owners on GitHub are offered.")
                .worldRestart().defineListAllowEmpty("archiveAuthors", List.of(), () -> "", o -> o instanceof String);
        ARCHIVE_HIDDEN = b.comment("Never offered: owners on GitHub, or single repositories as owner/name.")
                .worldRestart().defineListAllowEmpty("archiveHidden", List.of(), () -> "", o -> o instanceof String);
        CARTRIDGE_WRITING = b.comment("Whether players may write games from computers on chips and cartridges.",
                        "The game cannot tell whose game it is: switch it off if players write games that are not theirs.")
                .define("cartridgeWriting", true);
        CARTRIDGE_FILES = b.comment("Whether the owner of the server may put .nes and .gb files from config/tactcraft/cartridges on cartridges, with /tactcraft cartridge.",
                        "Players get these files when they see the game. Put only files there that you may hand out.")
                .define("cartridgeFiles", false);
        SPEC = b.build();
    }

    private Config() { }
}
