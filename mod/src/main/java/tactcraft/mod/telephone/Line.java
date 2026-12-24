package tactcraft.mod.telephone;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import tactcraft.telephone.Exchange;

/** The end of a telephone line at a device. Both ends remember it, and it holds only while they agree. */
public final class Line {
    private static final int CHECK_INTERVAL = 20;

    private final BlockEntity owner;
    private BlockPos exchange;
    private int socket;

    Line(BlockEntity owner) {
        this.owner = owner;
    }

    /** The exchange that the cable goes to, or null. */
    BlockPos exchangePos() { return exchange; }

    int socket() { return socket; }

    /** The exchange when its chunk is loaded, or null. */
    ExchangeBlockEntity exchange() {
        return exchange != null && owner.getLevel().isLoaded(exchange)
                && owner.getLevel().getBlockEntity(exchange) instanceof ExchangeBlockEntity found
                && owner.getBlockPos().equals(found.device(socket)) ? found : null;
    }

    /** @param pos the exchange, or null to take the cable off. The exchange has to be told too. */
    void set(BlockPos pos, int newSocket) {
        exchange = pos;
        socket = newSocket;
        owner.setChanged();
        owner.getLevel().sendBlockUpdated(owner.getBlockPos(), owner.getBlockState(), owner.getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Takes the cable off at both ends. Returns false when there is none. */
    boolean disconnect() {
        if (exchange == null) {
            return false;
        }
        ExchangeBlockEntity other = exchange();
        if (other != null) {
            other.setDevice(socket, null);
        }
        set(null, 0);
        return true;
    }

    /** Call every tick: looks whether the exchange is gone. */
    void check() {
        if (exchange != null && owner.getLevel().getGameTime() % CHECK_INTERVAL == 0 && owner.getLevel().isLoaded(exchange)
                && exchange() == null) {
            set(null, 0);
        }
    }

    void save(CompoundTag tag) {
        if (exchange != null) {
            tag.put("exchange", NbtUtils.writeBlockPos(exchange));
            tag.putByte("line", (byte) socket);
        }
    }

    void load(CompoundTag tag) {
        socket = Math.clamp(tag.getByte("line"), 0, Exchange.LINES - 1);
        exchange = NbtUtils.readBlockPos(tag, "exchange").orElse(null);
    }
}
