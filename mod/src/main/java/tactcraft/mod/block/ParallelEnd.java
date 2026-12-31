package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

/** The end of a parallel cable at a device: which computer it leads to. */
public final class ParallelEnd {
    private static final int CHECK_INTERVAL = 20;
    private final BlockEntity owner;
    private BlockPos computer;
    private int port;

    public ParallelEnd(BlockEntity owner) {
        this.owner = owner;
    }

    public BlockPos computerPos() { return computer; }

    public boolean isAt(BlockPos pcCase, int position) { return pcCase.equals(computer) && port == position; }

    void setComputer(BlockPos pcCase, int position) {
        computer = pcCase;
        port = position;
        owner.setChanged();
        owner.getLevel().sendBlockUpdated(owner.getBlockPos(), owner.getBlockState(), owner.getBlockState(), Block.UPDATE_CLIENTS);
    }

    private PcCaseBlockEntity connected() {
        return PcCaseBlockEntity.at(owner.getLevel().getBlockEntity(computer), port) instanceof PcCaseBlockEntity pcCase
                && pcCase.parallel().has(owner.getBlockPos(), CaseBack.onShelf(port)) ? pcCase : null;
    }

    /** Takes the cable off at both ends. Returns false when there is none. */
    public boolean disconnect() {
        if (computer == null) {
            return false;
        }
        PcCaseBlockEntity pcCase = connected();
        if (pcCase != null) {
            pcCase.parallel().disconnect(CaseBack.onShelf(port));
        }
        if (computer != null) {
            setComputer(null, 0);
        }
        return true;
    }

    /** Every tick: forgets a computer that is gone. */
    public void check() {
        Level level = owner.getLevel();
        if (computer != null && level.getGameTime() % CHECK_INTERVAL == 0 && level.isLoaded(computer) && connected() == null) {
            setComputer(null, 0);
        }
    }

    public void save(CompoundTag tag) {
        if (computer != null) {
            tag.put("computer", NbtUtils.writeBlockPos(computer));
            tag.putInt("port", port);
        }
    }

    public void load(CompoundTag tag) {
        computer = NbtUtils.readBlockPos(tag, "computer").orElse(null);
        port = tag.getInt("port");
    }
}
