package tactcraft.mod.telephone;

import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;

/** The telephone cables that end at a block, by port. Both ends remember a cable. */
public final class Wires {
    /** The other end. */
    public record Cable(BlockPos pos, int port, Wire wire) { }

    private final Map<Integer, Cable> cables = new TreeMap<>();

    public Cable get(int port) { return cables.get(port); }

    public Map<Integer, Cable> all() { return cables; }

    void put(int port, Cable cable) { cables.put(port, cable); }

    void remove(int port) { cables.remove(port); }

    public void save(CompoundTag tag) {
        ListTag list = new ListTag();
        cables.forEach((port, cable) -> {
            CompoundTag entry = new CompoundTag();
            entry.putByte("port", (byte) (int) port);
            entry.put("to", NbtUtils.writeBlockPos(cable.pos));
            entry.putByte("at", (byte) cable.port);
            entry.putByte("wire", (byte) cable.wire.ordinal());
            list.add(entry);
        });
        tag.put("wires", list);
    }

    /** Returns false for blocks from before there were poles. */
    public boolean load(CompoundTag tag) {
        cables.clear();
        for (Tag element : tag.getList("wires", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) element;
            int wire = Math.clamp(entry.getByte("wire"), 0, Wire.values().length - 1);
            NbtUtils.readBlockPos(entry, "to").ifPresent(pos ->
                    cables.put((int) entry.getByte("port"), new Cable(pos, entry.getByte("at"), Wire.values()[wire])));
        }
        return tag.contains("wires");
    }
}
