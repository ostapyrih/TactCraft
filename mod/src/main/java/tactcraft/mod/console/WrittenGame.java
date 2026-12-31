package tactcraft.mod.console;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import tactcraft.console.PocketRom;
import tactcraft.console.Rom;
import tactcraft.emulator.ChipLink;
import tactcraft.mod.Config;
import tactcraft.mod.Registry;

/**
 * A game that a player has written on a chip. The file itself is in the folder of the world, named after what is in it,
 * so that a thousand copies take the place of one.
 *
 * @param pocket whether it is for the pocket console
 */
public record WrittenGame(String id, String title, boolean pocket) {
    private static final Pattern ID = Pattern.compile("[0-9a-f-]{32,40}");
    private static final int LONGEST_TITLE = 32;
    public static final Codec<WrittenGame> CODEC = RecordCodecBuilder.create(b -> b.group(Codec.STRING.fieldOf("id").forGetter(WrittenGame::id),
            Codec.string(0, LONGEST_TITLE).fieldOf("title").forGetter(WrittenGame::title),
            Codec.BOOL.optionalFieldOf("pocket", false).forGetter(WrittenGame::pocket)).apply(b, WrittenGame::new));
    public static final StreamCodec<ByteBuf, WrittenGame> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(64), WrittenGame::id,
            ByteBufCodecs.stringUtf8(LONGEST_TITLE), WrittenGame::title, ByteBufCodecs.BOOL, WrittenGame::pocket, WrittenGame::new);

    public static WrittenGame of(ItemStack stack) { return stack.get(Registry.GAME.get()); }

    ItemStack on(ItemStack stack) {
        stack.set(Registry.GAME.get(), this);
        return stack;
    }

    /** What a device that writes any chip answers to a computer that sends this file. */
    static int judge(byte[] file) {
        if (!PocketRom.looksLikeOne(file) || !Config.CARTRIDGE_WRITING.get()) {
            return judgeLarge(file);
        }
        try {
            PocketRom.of(file);
            return ChipLink.OK;
        } catch (IllegalArgumentException e) {
            return ChipLink.REFUSED;
        }
    }

    /** The same for the console at the television. */
    static int judgeLarge(byte[] file) {
        if (!Config.CARTRIDGE_WRITING.get()) {
            return ChipLink.FORBIDDEN;
        }
        try {
            Rom.of(file);
            return ChipLink.OK;
        } catch (IllegalArgumentException e) {
            return ChipLink.REFUSED;
        }
    }

    private static Path file(MinecraftServer server, String id) throws IOException {
        if (!ID.matcher(id).matches()) {  // it comes from an item, so it must not lead anywhere else
            throw new IOException("no such game");
        }
        return server.getWorldPath(LevelResource.ROOT).resolve("tactcraft/games").resolve(id + ".nes");
    }

    static WrittenGame store(MinecraftServer server, ChipLink.File sent) throws IOException {
        try {
            byte[] sum = MessageDigest.getInstance("SHA-256").digest(sent.data());
            String id = HexFormat.of().formatHex(sum, 0, 16);
            store(server, id, sent.data());
            return new WrittenGame(id, sent.name(), PocketRom.looksLikeOne(sent.data()));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static void store(MinecraftServer server, String id, byte[] data) throws IOException {
        Path file = file(server, id);
        Files.createDirectories(file.getParent());
        Files.write(file, data);
    }

    static byte[] load(MinecraftServer server, String id) throws IOException {
        Path file = file(server, id);
        if (Files.size(file) > Math.max(Rom.LARGEST, PocketRom.LARGEST)) {
            throw new IOException("too large");
        }
        return Files.readAllBytes(file);
    }
}
