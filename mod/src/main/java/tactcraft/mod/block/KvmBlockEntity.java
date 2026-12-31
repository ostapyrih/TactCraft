package tactcraft.mod.block;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.Registry;

/**
 * One monitor, one keyboard and one mouse for up to four computers. Each computer believes that all three are its own;
 * the box lives on the current of the keyboard sockets.
 */
public final class KvmBlockEntity extends BlockEntity implements PeripheralHost {
    public static final int COMPUTERS = 4, CABLE_LENGTH = 4;

    private final BlockPos[] computers = new BlockPos[COMPUTERS];
    private final Map<PeripheralBlockEntity.Port, BlockPos> devices = new EnumMap<>(PeripheralBlockEntity.Port.class);

    public KvmBlockEntity(BlockPos pos, BlockState state) { super(Registry.KVM_ENTITY.get(), pos, state); }

    // ---- The side of the people ----

    @Override
    public BlockPos device(PeripheralBlockEntity.Port port) { return PeripheralHost.check(level, worldPosition, devices, port); }

    @Override
    public boolean attach(PeripheralBlockEntity device) {
        BlockPos other = device(device.port());
        if (other != null && !other.equals(device.getBlockPos())) {
            return false;
        }
        devices.put(device.port(), device.getBlockPos());
        return true;
    }

    /** Where the cord of a device goes in, from the corner of the block. */
    public Vec3 socket(PeripheralBlockEntity.Port port) {
        return turned(switch (port) {
            case VIDEO -> new Vec3(13.4, 1.5, 14.2);
            case KEYBOARD -> new Vec3(12.7, 3.2, 14.1);
            case MOUSE -> new Vec3(14.1, 3.2, 14.1);
        });
    }

    // ---- The side of the computers ----

    /** Counted from 0. */
    public int selected() { return getBlockState().getValue(KvmBlock.SELECTED) - 1; }

    /** @param index from 0 */
    public void select(int index) {
        level.setBlock(worldPosition, getBlockState().setValue(KvmBlock.SELECTED, index + 1), Block.UPDATE_CLIENTS);
    }

    /** Position of a computer, or null. */
    public BlockPos computer(int index) { return computers[index]; }

    public PcCaseBlockEntity selectedComputer() {
        BlockPos pos = computers[selected()];
        return pos != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer ? computer : null;
    }

    /** From 0, or -1 for a computer that is not connected here. */
    public int indexOf(BlockPos computer) {
        for (int i = 0; i < COMPUTERS; i++) {
            if (computer.equals(computers[i])) {
                return i;
            }
        }
        return -1;
    }

    /** A free place, or -1. */
    int free() {
        for (int i = 0; i < COMPUTERS; i++) {
            if (computers[i] == null) {
                return i;
            }
        }
        return -1;
    }

    /** @param computer null to disconnect */
    void link(int index, PcCaseBlockEntity computer) {
        computers[index] = computer == null ? null : computer.getBlockPos().immutable();
        if (computer != null) {
            computer.attach(this);
        }
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Where the cable to a computer goes in, from the corner of the block. */
    public Vec3 socket(int index, PeripheralBlockEntity.Port port) {
        double x = 2.2 + 2.7 * index;
        return turned(switch (port) {
            case VIDEO -> new Vec3(x, 1.5, 14.2);
            case KEYBOARD -> new Vec3(x - 0.65, 3.2, 14.1);
            case MOUSE -> new Vec3(x + 0.65, 3.2, 14.1);
        });
    }

    private Vec3 turned(Vec3 at) { return FacingBlock.turned(getBlockState().getValue(HorizontalDirectionalBlock.FACING), at); }

    void serverTick() {
        if (level.getGameTime() % PeripheralBlockEntity.CHECK_INTERVAL != 0) {
            return;
        }
        for (int i = 0; i < COMPUTERS; i++) {
            BlockPos pos = computers[i];
            if (pos != null && level.isLoaded(pos)
                    && !(level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer && suits(computer) && computer.attach(this))) {
                link(i, null);
                Cables.drop(level, worldPosition, Registry.KVM_CABLE);
            }
        }
    }

    /** Whether the three plugs of its cable fit there. */
    static boolean suits(PcCaseBlockEntity computer) {
        return computer.type().hasPs2() && computer.videoCard() >= 0 && computer.card(computer.videoCard()) == CaseBack.Card.VGA;
    }

    void dropCables() {
        for (BlockPos computer : computers) {
            if (computer != null) {
                Cables.drop(level, worldPosition, Registry.KVM_CABLE);
            }
        }
    }

    // ---- Saving ----

    private void saveCables(CompoundTag tag) {
        for (int i = 0; i < COMPUTERS; i++) {
            if (computers[i] != null) {
                tag.put("computer" + i, NbtUtils.writeBlockPos(computers[i]));
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveCables(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (int i = 0; i < COMPUTERS; i++) {
            computers[i] = NbtUtils.readBlockPos(tag, "computer" + i).orElse(null);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveCables(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
