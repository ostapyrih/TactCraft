package tactcraft.mod.printer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import tactcraft.mod.TactCraft;
import tactcraft.mod.console.Cartridges;

/** Pictures on printed sheets. They are files in the folder of the world, named after what is in them, so that copies take no place. */
public final class Pictures {
    private static final Pattern ID = Pattern.compile("[0-9a-f]{32}");
    /** More than any sheet needs. */
    public static final int LARGEST = 0x40000;

    private Pictures() { }

    private static Path file(MinecraftServer server, String id) {
        return server.getWorldPath(LevelResource.ROOT).resolve("tactcraft/prints").resolve(id + ".bin");
    }

    /** Keeps a picture of a sheet. Returns its name, or nothing when the sheet has none. */
    static String store(MinecraftServer server, byte[] picture) {
        if (picture.length == 0) {
            return "";
        }
        try {
            String id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(picture), 0, 16);
            Path file = file(server, id);
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.write(file, Cartridges.pack(picture));
            }
            return id;
        } catch (IOException e) {
            TactCraft.LOG.error("Cannot keep a printed picture", e);
            return "";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Packed, or nothing when it is lost. */
    public static byte[] load(MinecraftServer server, String id) {
        if (!ID.matcher(id).matches()) {  // it comes from an item, so it must not lead anywhere else
            return new byte[0];
        }
        try {
            Path file = file(server, id);
            return Files.size(file) <= LARGEST ? Files.readAllBytes(file) : new byte[0];
        } catch (IOException e) {
            return new byte[0];
        }
    }
}
