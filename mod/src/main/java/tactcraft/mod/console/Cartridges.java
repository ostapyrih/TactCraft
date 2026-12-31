package tactcraft.mod.console;

import com.mojang.brigadier.arguments.StringArgumentType;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import tactcraft.console.PocketRom;
import tactcraft.console.Rom;
import tactcraft.mod.Config;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;

/**
 * What is on cartridges, and what their batteries keep. A cartridge is known by the name of a game of the mod, or by
 * {@link #FILE} and the name of a file that the owner of the server has put into a folder.
 */
public final class Cartridges {
    public static final String FILE = "file:";
    /** Before the name of a file in the folder of the world: see {@link WrittenGame}. */
    public static final String WRITTEN = "written:";
    private static final int MOST_BATTERY_BYTES = 0x8000, MAX_UNPACKED = 256 * 1024;

    private Cartridges() { }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> event.getDispatcher().register(Commands.literal("tactcraft").requires(source -> source.hasPermission(2))
                .then(Commands.literal("cartridge").then(Commands.argument("file", StringArgumentType.greedyString())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(files(), builder))
                        .executes(context -> give(context.getSource(), StringArgumentType.getString(context, "file")))))));
    }

    private static Path folder() { return FMLPaths.CONFIGDIR.get().resolve("tactcraft/cartridges"); }

    private static List<String> files() {
        try (Stream<Path> files = Files.list(folder())) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.toLowerCase(java.util.Locale.ROOT).endsWith(".nes") || isPocket(name)).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static boolean isPocket(String file) { return file.toLowerCase(java.util.Locale.ROOT).matches(".*\\.gbc?"); }

    private static int give(CommandSourceStack source, String file) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!Config.CARTRIDGE_FILES.get()) {
            source.sendFailure(Component.translatable("message.tactcraft.cartridge_files_off"));
            return 0;
        }
        try {
            if (isPocket(file)) {
                loadPocket(source.getServer(), FILE + file, true);
            } else {
                load(source.getServer(), FILE + file);
            }
        } catch (IOException e) {
            source.sendFailure(Component.translatable("message.tactcraft.cartridge_no_file", folder().toString()));
            return 0;
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.translatable("message.tactcraft.cartridge_" + e.getMessage()));
            return 0;
        }
        ItemStack stack = (isPocket(file) ? Registry.POCKET_CARTRIDGE_WRITTEN : Registry.CARTRIDGE_WRITTEN).toStack();
        stack.set(Registry.CARTRIDGE_FILE.get(), file);
        source.getPlayerOrException().getInventory().placeItemBackInInventory(stack);
        return 1;
    }

    /** @throws IllegalArgumentException with what is wrong: "format", "size", "mapper" or "files_off" */
    public static byte[] load(MinecraftServer server, String cartridge) throws IOException {
        byte[] file = read(server, cartridge);
        Rom.of(file);
        return file;
    }

    /** The same for a small cartridge. Without a console with colours, "colour" can be wrong with it, too. */
    public static byte[] loadPocket(MinecraftServer server, String cartridge, boolean coloured) throws IOException {
        byte[] file = read(server, cartridge);
        if (PocketRom.of(file).onlyColours() && !coloured) {
            throw new IllegalArgumentException("colour");
        }
        return file;
    }

    private static byte[] read(MinecraftServer server, String cartridge) throws IOException {
        if (cartridge.startsWith(FILE)) {
            if (!Config.CARTRIDGE_FILES.get()) {
                throw new IllegalArgumentException("files_off");
            }
            String name = cartridge.substring(FILE.length());
            if (!files().contains(name)) {  // so no name can lead out of the folder
                throw new IOException("no such file");
            }
            Path path = folder().resolve(name);
            if (Files.size(path) > Math.max(Rom.LARGEST, PocketRom.LARGEST)) {
                throw new IllegalArgumentException("size");
            }
            return Files.readAllBytes(path);
        } else if (cartridge.startsWith(WRITTEN)) {
            return WrittenGame.load(server, cartridge.substring(WRITTEN.length()));
        } else {
            return ofTheMod(cartridge);
        }
    }

    public static byte[] ofTheMod(String game) throws IOException {
        try (InputStream in = Rom.class.getResourceAsStream("/tactcraft/cartridge/" + game + (game.startsWith("pocket_") ? ".gb" : ".nes"))) {
            if (in == null) {
                throw new IOException("no such game");
            }
            return in.readAllBytes();
        }
    }

    private static Path batteryFile(MinecraftServer server, UUID id) {
        return server.getWorldPath(LevelResource.ROOT).resolve("tactcraft/cartridges").resolve(id + ".sav");
    }

    /** What the battery of this cartridge has kept, or nothing. */
    public static byte[] battery(MinecraftServer server, UUID id) {
        try {
            byte[] memory = Files.readAllBytes(batteryFile(server, id));
            return memory.length <= MOST_BATTERY_BYTES ? memory : new byte[0];
        } catch (IOException e) {
            return new byte[0];
        }
    }

    public static void keep(MinecraftServer server, UUID id, byte[] memory) {
        if (Arrays.equals(memory, battery(server, id))) {
            return;
        }
        Path file = batteryFile(server, id);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, memory);
        } catch (IOException e) {
            TactCraft.LOG.error("Cannot keep the memory of a cartridge in {}", file, e);
        }
    }

    // States are mostly zeros

    public static byte[] pack(byte[] data) {
        if (data.length == 0) {
            return data;
        }
        Deflater deflater = new Deflater();
        try {
            deflater.setInput(data);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] piece = new byte[4096];
            while (!deflater.finished()) {
                out.write(piece, 0, deflater.deflate(piece));
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    /** Null when it is damaged or far too large. */
    public static byte[] unpack(byte[] packed) {
        if (packed.length == 0) {
            return packed;
        }
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(packed);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] piece = new byte[4096];
            while (!inflater.finished()) {
                int size = inflater.inflate(piece);
                if (size == 0 || out.size() > MAX_UNPACKED) {
                    return null;
                }
                out.write(piece, 0, size);
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            return null;
        } finally {
            inflater.end();
        }
    }
}
