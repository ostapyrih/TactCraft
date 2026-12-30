package tactcraft.mod.telephone;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import tactcraft.telephone.Exchange;

/** The end of a telephone line at a device: its cable, and the exchange that the line reaches. */
public final class Line {
    private static final int CHECK_INTERVAL = 20;

    private final BlockEntity owner;
    private final Wires wires = new Wires();
    private BlockPos exchange;
    private int socket;
    private UUID id;

    Line(BlockEntity owner) {
        this.owner = owner;
    }

    Wires wires() { return wires; }

    /** Names this line for other mods as long as the block stands. */
    public UUID id() {
        if (id == null) {
            id = UUID.randomUUID();
            owner.setChanged();
        }
        return id;
    }

    /** The exchange at the other end, or null. */
    BlockPos exchangePos() { return exchange; }

    int socket() { return socket; }

    /** The exchange when its chunk is loaded, or null. */
    ExchangeBlockEntity exchange() {
        return exchange != null && owner.getLevel().isLoaded(exchange)
                && owner.getLevel().getBlockEntity(exchange) instanceof ExchangeBlockEntity found
                && owner.getBlockPos().equals(found.device(socket)) ? found : null;
    }

    /** @param pos the exchange, or null when the line is cut. The exchange has to be told too. */
    void set(BlockPos pos, int newSocket) {
        exchange = pos;
        socket = newSocket;
        changed();
    }

    void changed() {
        owner.setChanged();
        owner.getLevel().sendBlockUpdated(owner.getBlockPos(), owner.getBlockState(), owner.getBlockState(), Block.UPDATE_CLIENTS);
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
        wires.save(tag);
        if (id != null) {
            tag.putUUID("line_id", id);
        }
    }

    void load(CompoundTag tag) {
        id = tag.hasUUID("line_id") ? tag.getUUID("line_id") : null;
        socket = Math.clamp(tag.getByte("line"), 0, Exchange.LINES - 1);
        exchange = NbtUtils.readBlockPos(tag, "exchange").orElse(null);
        if (!wires.load(tag) && exchange != null) {
            wires.put(0, new Wires.Cable(exchange, socket, Wire.SINGLE));
        }
    }
}
