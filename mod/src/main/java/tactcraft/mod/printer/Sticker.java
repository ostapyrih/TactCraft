package tactcraft.mod.printer;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Base64;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import tactcraft.emulator.PrintedPage;
import tactcraft.mod.Registry;

/**
 * What a player has printed on a label: a picture so small that it travels with the item, and a name.
 *
 * @param picture one ink for each dot, two in a byte, in Base64
 */
public record Sticker(String title, String picture) {
    public static final int LONGEST_TITLE = 32;
    private static final int BYTES = PrintedPage.LABEL * PrintedPage.LABEL / 2, CHARACTERS = (BYTES + 2) / 3 * 4;
    public static final Codec<Sticker> CODEC = RecordCodecBuilder.create(b -> b.group(
            Codec.string(0, LONGEST_TITLE).fieldOf("title").forGetter(Sticker::title),
            Codec.string(0, CHARACTERS).fieldOf("picture").forGetter(Sticker::picture)).apply(b, Sticker::new));
    public static final StreamCodec<ByteBuf, Sticker> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(LONGEST_TITLE), Sticker::title,
            ByteBufCodecs.stringUtf8(CHARACTERS), Sticker::picture, Sticker::new);

    /** Takes the label out of the printer. The first line of text on it is its name. */
    static Sticker takeFrom(PrintedPage page) {
        byte[] dots = page.label(), packed = new byte[BYTES];
        for (int i = 0; i < dots.length; i++) {
            packed[i / 2] |= (byte) (dots[i] << (i % 2 == 0 ? 4 : 0));
        }
        String title = page.finish().lines().map(String::strip).filter(line -> !line.isEmpty()).findFirst().orElse("");
        return new Sticker(title.substring(0, Math.min(LONGEST_TITLE, title.length())), Base64.getEncoder().encodeToString(packed));
    }

    /** Null when there is none. */
    public static Sticker of(ItemStack stack) { return stack.get(Registry.STICKER.get()); }

    /** One ink for each dot, see {@link PrintedPage}. Damaged pictures are white. */
    public byte[] dots() {
        byte[] dots = new byte[2 * BYTES], packed;
        try {
            packed = Base64.getDecoder().decode(picture);
        } catch (IllegalArgumentException e) {
            return dots;
        }
        for (int i = 0; i < dots.length && packed.length == BYTES; i++) {
            dots[i] = (byte) (packed[i / 2] >> (i % 2 == 0 ? 4 : 0) & PrintedPage.BLACK);
        }
        return dots;
    }
}
