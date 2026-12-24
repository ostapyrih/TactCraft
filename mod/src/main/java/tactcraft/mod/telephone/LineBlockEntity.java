package tactcraft.mod.telephone;

import net.minecraft.core.BlockPos;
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
import tactcraft.telephone.Exchange;

/** Something at the end of a telephone line. */
public abstract class LineBlockEntity extends BlockEntity {
    private static final int CHECK_INTERVAL = 20;

    private BlockPos exchange;
    private int line;

    LineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** Whether current flows in the line, so that the exchange notices this device. */
    abstract boolean isOffHook();

    /** The exchange that the cable goes to, or null. */
    public BlockPos exchangePos() { return exchange; }

    /** The socket there, from 0. */
    public int line() { return line; }

    /** The exchange when its chunk is loaded, or null. */
    ExchangeBlockEntity exchange() {
        return exchange != null && level.isLoaded(exchange) && level.getBlockEntity(exchange) instanceof ExchangeBlockEntity found
                && worldPosition.equals(found.device(line)) ? found : null;
    }

    /** @param pos the exchange, or null to take the cable off. The exchange has to be told too. */
    void setLine(BlockPos pos, int socket) {
        exchange = pos;
        line = socket;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Takes the cable off at both ends. Returns false when there is none. */
    boolean disconnect() {
        if (exchange == null) {
            return false;
        }
        ExchangeBlockEntity other = exchange();
        if (other != null) {
            other.setDevice(line, null);
        }
        setLine(null, 0);
        return true;
    }

    void serverTick() {
        if (exchange != null && level.getGameTime() % CHECK_INTERVAL == 0 && level.isLoaded(exchange) && exchange() == null) {
            setLine(null, 0);
        }
    }

    private void saveLine(CompoundTag tag) {
        if (exchange != null) {
            tag.put("exchange", NbtUtils.writeBlockPos(exchange));
            tag.putByte("line", (byte) line);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveLine(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        line = Math.clamp(tag.getByte("line"), 0, Exchange.LINES - 1);
        exchange = NbtUtils.readBlockPos(tag, "exchange").orElse(null);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveLine(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
