package tactcraft.mod.archive;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import tactcraft.archive.Library;
import tactcraft.mod.Config;
import tactcraft.mod.TactCraft;

/** The programs of this world, the same in all its ender archives: in the directory tactcraft/archive of the world. */
public final class Archive {
    private static Library library;
    private static boolean failed;

    private Archive() { }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            library = null;
            failed = false;
        });
    }

    /** Null when the directory cannot be read. */
    public static Library library() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (library == null && !failed && server != null) {
            try {
                library = new Library(server.getWorldPath(LevelResource.ROOT).resolve(TactCraft.ID).resolve("archive"),
                        Config.ARCHIVE_MEGABYTES.get() * 1_000_000L);
            } catch (IOException e) {
                failed = true;
                LogUtils.getLogger().error("Cannot open the programs of the ender archive", e);
            }
        }
        return library;
    }
}
