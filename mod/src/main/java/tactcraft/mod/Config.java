package tactcraft.mod;

import net.neoforged.neoforge.common.ModConfigSpec;
import tactcraft.emulator.Machine;

/** Server settings, one file per world. */
public final class Config {
    public static final ModConfigSpec.IntValue WORKER_THREADS;
    public static final ModConfigSpec.IntValue MAX_RUNNING;
    public static final ModConfigSpec.IntValue XT_SPEED;
    public static final ModConfigSpec.BooleanValue OVERHEATING;
    static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        WORKER_THREADS = b.comment("Threads that simulate computers. The game itself never waits for them.")
                .worldRestart().defineInRange("workerThreads", 2, 1, 16);
        MAX_RUNNING = b.comment("Computers that may be switched on at the same time in the whole world.")
                .defineInRange("maxRunningComputers", 64, 0, 4096);
        XT_SPEED = b.comment("Instructions per second of an 8086. The real one managed about 330000.")
                .defineInRange("xtSpeed", Machine.XT_SPEED, 50_000, 10_000_000);
        OVERHEATING = b.comment("Whether a computer that is too hot makes errors and stops.")
                .define("overheating", true);
        SPEC = b.build();
    }

    private Config() { }
}
