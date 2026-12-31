package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Something that a cable connects to one port of a computer. It remembers the computer, also on the client. */
public abstract class PeripheralBlockEntity extends BlockEntity {
    static final int CHECK_INTERVAL = 4;

    /** The ports at the back of a case that take one device each. */
    public enum Port { VIDEO, KEYBOARD, MOUSE }

    private BlockPos computer;
    /** Not so for a block from a version without cables: whatever stood next to a case belonged to it then. */
    private boolean knowsCables;

    PeripheralBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public abstract Port port();

    /** Length of the cable in blocks. */
    public abstract int cableLength();

    /** Whether its plug fits that computer, and the computer understands it. */
    boolean suits(PeripheralHost host) { return true; }

    /** Which socket of {@link CaseBack} its cord goes to, or -1 for a card. */
    public int socket() { return -1; }

    /** The cable was pulled because the computer or its card is gone. */
    void onCableLoose() { }

    /** Position of the computer or the switch box at the other end of the cable, or null. */
    public BlockPos hostPos() { return computer; }

    private PeripheralHost host() {
        return computer != null && level.isLoaded(computer) && level.getBlockEntity(computer) instanceof PeripheralHost host ? host : null;
    }

    /** The computer it works for, also behind a switch box. Null while there is none or its chunk is not loaded. */
    public PcCaseBlockEntity computer() {
        PeripheralHost host = host();
        return host instanceof KvmBlockEntity box ? box.selectedComputer() : (PcCaseBlockEntity) host;
    }

    public boolean reaches(BlockPos pos) {
        double reach = cableLength() + 0.5;
        return worldPosition.distSqr(pos) <= reach * reach;
    }

    /** @param pos a computer whose port is free, or null to disconnect */
    public void connect(BlockPos pos) {
        computer = pos == null ? null : pos.immutable();
        knowsCables = true;
        PeripheralHost other = host();
        if (other != null) {
            other.attach(this);
        }
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** A player has just placed it, so nothing is connected yet. */
    void placed() { knowsCables = true; }

    /** Server only. */
    void checkCable() {
        if (!knowsCables) {
            knowsCables = true;
            setChanged();
            for (Direction side : Direction.values()) {
                if (computer == null && level.getBlockEntity(worldPosition.relative(side)) instanceof PcCaseBlockEntity c
                        && suits(c) && c.device(port()) == null) {
                    connect(c.getBlockPos());
                }
            }
        }
        if (computer != null && level.isLoaded(computer)) {
            PeripheralHost other = host();
            if (other == null || !suits(other) || !other.attach(this)) {
                connect(null);
                onCableLoose();
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveCable(tag);
    }

    private void saveCable(CompoundTag tag) {
        tag.putBoolean("cables", knowsCables);
        if (computer != null) {
            tag.put("computer", NbtUtils.writeBlockPos(computer));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        knowsCables = tag.getBoolean("cables");
        computer = NbtUtils.readBlockPos(tag, "computer").orElse(null);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveCable(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
