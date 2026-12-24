package tactcraft.mod.telephone;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;

/** A pole or a box that telephone lines pass. It has no work of its own. */
public final class WirePointBlockEntity extends BlockEntity implements WirePoint {
    /** Lines on one crossarm, six at each insulator. */
    private static final int POLE_LINES = 24;
    private static final double[] INSULATORS = {2, 5.5, 10.5, 14};

    private final Wires wires = new Wires();

    public WirePointBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.WIRE_POINT_ENTITY.get(), pos, state);
    }

    private WirePointBlock.Kind kind() { return ((WirePointBlock) getBlockState().getBlock()).kind(); }

    private boolean isDistribution() { return kind() == WirePointBlock.Kind.DISTRIBUTION; }

    @Override
    public Wires wires() { return wires; }

    @Override
    public boolean isTerminal() { return false; }

    // In a distribution box port 0 is for the thick cable and its core 1 goes to port 1. Elsewhere a line has two ports.

    @Override
    public int choose(Wire wire, int pointed, WirePoint from) {
        if (isDistribution()) {
            if (wire == Wire.MULTI) {
                return wires.get(0) == null ? 0 : -1;
            }
            if (wire != Wire.SINGLE) {
                return -1;
            }
            if (pointed > 0 && pointed <= Wire.MULTI.cores) {
                return wires.get(pointed) == null ? pointed : -1;
            }
            for (int port = 1; port <= Wire.MULTI.cores; port++) {
                if (wires.get(port) == null) {
                    return port;
                }
            }
            return -1;
        }
        int lines = kind() == WirePointBlock.Kind.POLE ? POLE_LINES : 1;
        if (pointed >= 0 && pointed < 2 * lines) {
            return wires.get(pointed) == null && (wires.get(pointed ^ 1) == null || wires.get(pointed ^ 1).wire() == wire) ? pointed : -1;
        }
        int unused = -1;
        for (int line = 0; line < lines; line++) {
            Wires.Cable a = wires.get(2 * line), b = wires.get(2 * line + 1);
            if (a == null && b == null) {
                unused = unused < 0 ? 2 * line : unused;
            } else if ((a == null || b == null) && (a == null ? b : a).wire() == wire && goesOn(2 * line + (a == null ? 1 : 0), from)) {
                return 2 * line + (a == null ? 0 : 1);
            }
        }
        return unused;
    }

    /** Whether a cable from somewhere should go on with the line at a port, which is open here. */
    private boolean goesOn(int port, WirePoint from) {
        if (from == null || kind() == WirePointBlock.Kind.JUNCTION) {
            return true;
        }
        WirePoint other = Lines.terminal(this, port);
        return other != null && other != from && (wires.get(port).wire() == Wire.TRUNK || other instanceof LineDevice != from instanceof LineDevice);
    }

    @Override
    public Core through(int port, int core) {
        return !isDistribution() ? new Core(port ^ 1, core) : port == 0 ? new Core(1 + core, 0) : new Core(0, port - 1);
    }

    @Override
    public int next(int port) { return !isDistribution() && wires.get(port ^ 1) == null ? port ^ 1 : -1; }

    @Override
    public Socket socket(int port) {
        Direction facing = getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        return switch (kind()) {
            case POLE -> new Socket(ExchangeSockets.place(facing, INSULATORS[port / 2 % 4], 14 - 0.5 * (port / 8), 8), null, false);
            case JUNCTION -> new Socket(ExchangeSockets.place(facing, port == 0 ? 6.8 : 9.2, 5, 14.75), Direction.DOWN, false);
            case DISTRIBUTION -> port == 0 ? new Socket(ExchangeSockets.place(facing, 8, 14, 14), Direction.UP, false)
                    : new Socket(ExchangeSockets.place(facing, 3.6 + 0.8 * (port - 1), 2, 14), Direction.DOWN, false);
        };
    }

    /**
     * The screwdriver takes a line off, first one that ends here.
     *
     * @param pointed the port under the cross-hair, or -1
     */
    void unscrew(Player player, int pointed) {
        List<Integer> ports = List.copyOf(wires.all().keySet());
        if (ports.isEmpty()) {
            return;
        }
        if (isDistribution()) {
            Lines.unscrew(player, this, wires.get(pointed) != null ? pointed : ports.getLast());
            return;
        }
        int port = ports.stream().filter(p -> wires.get(p ^ 1) == null).findFirst().orElse(ports.getLast());
        Lines.unscrew(player, this, port);
        Lines.unscrew(player, this, port ^ 1);
    }

    /** Lines that pass here or end here. */
    int lines() {
        return isDistribution() ? (int) wires.all().keySet().stream().filter(port -> port > 0).count()
                : (int) wires.all().keySet().stream().map(port -> port / 2).distinct().count();
    }

    @Override
    public void wiresChanged() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        wires.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        wires.load(tag);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveCustomOnly(registries); }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
