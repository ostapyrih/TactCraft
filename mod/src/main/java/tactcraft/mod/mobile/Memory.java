package tactcraft.mod.mobile;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What a mobile telephone remembers. */
public record Memory(boolean on, List<Text> texts, List<Entry> names) {
    static final int MOST_TEXTS = 10, MOST_NAMES = 20, LONGEST_NAME = 12, LONGEST_NUMBER = 12;
    public static final Memory NEW = new Memory(false, List.of(), List.of());

    /** A message that came. */
    public record Text(String from, String text, boolean read) {
        private static final Codec<Text> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.STRING.fieldOf("from").forGetter(Text::from),
                Codec.STRING.fieldOf("text").forGetter(Text::text), Codec.BOOL.fieldOf("read").forGetter(Text::read)).apply(i, Text::new));
        private static final StreamCodec<ByteBuf, Text> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Text::from,
                ByteBufCodecs.STRING_UTF8, Text::text, ByteBufCodecs.BOOL, Text::read, Text::new);
    }

    /** A line of the telephone book. */
    public record Entry(String name, String number) {
        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.STRING.fieldOf("name").forGetter(Entry::name),
                Codec.STRING.fieldOf("number").forGetter(Entry::number)).apply(i, Entry::new));
        private static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Entry::name,
                ByteBufCodecs.STRING_UTF8, Entry::number, Entry::new);
    }

    public static final Codec<Memory> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.BOOL.fieldOf("on").forGetter(Memory::on),
            Text.CODEC.listOf().fieldOf("texts").forGetter(Memory::texts), Entry.CODEC.listOf().fieldOf("names").forGetter(Memory::names)).apply(i, Memory::new));
    public static final StreamCodec<ByteBuf, Memory> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Memory::on,
            Text.STREAM_CODEC.apply(ByteBufCodecs.list()), Memory::texts, Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), Memory::names, Memory::new);

    Memory switched(boolean next) { return new Memory(next, texts, names); }

    private static <T> List<T> without(List<T> list, int index) {
        List<T> next = new ArrayList<>(list);
        if (index >= 0 && index < next.size()) {
            next.remove(index);
        }
        return List.copyOf(next);
    }

    /** The newest message comes first. When there is no room, the oldest goes. */
    Memory received(String from, String text) {
        List<Text> next = new ArrayList<>(texts);
        next.addFirst(new Text(from, text, false));
        return new Memory(on, List.copyOf(next.subList(0, Math.min(MOST_TEXTS, next.size()))), names);
    }

    Memory read(int index) {
        if (index < 0 || index >= texts.size()) {
            return this;
        }
        List<Text> next = new ArrayList<>(texts);
        next.set(index, new Text(next.get(index).from, next.get(index).text, true));
        return new Memory(on, List.copyOf(next), names);
    }

    Memory withoutText(int index) { return new Memory(on, without(texts, index), names); }

    Memory withoutName(int index) { return new Memory(on, texts, without(names, index)); }

    Memory named(String name, String number) {
        List<Entry> next = new ArrayList<>(names);
        next.removeIf(entry -> entry.name.equals(name));
        if (next.size() < MOST_NAMES) {
            next.add(new Entry(name, number));
        }
        next.sort(java.util.Comparator.comparing(Entry::name));
        return new Memory(on, texts, List.copyOf(next));
    }

    public long unread() { return texts.stream().filter(t -> !t.read).count(); }

    /** The name that belongs to a number, or the number. */
    public String name(String number) {
        return names.stream().filter(entry -> entry.number.equals(number)).map(Entry::name).findFirst().orElse(number);
    }
}
