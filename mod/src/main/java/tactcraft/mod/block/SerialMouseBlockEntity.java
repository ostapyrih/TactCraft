package tactcraft.mod.block;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Registry;

/**
 * A mouse on a COM port, which speaks like the one of Microsoft: 1200 baud, seven bits, three characters for each
 * move. It lives on the current of the handshake lines and says "M" when a program switches them on.
 */
public final class SerialMouseBlockEntity extends BlockEntity implements SerialPeer {
    static final int CABLE_LENGTH = 3;
    private static final int CHECK_INTERVAL = 20;
    private static final int DIVISOR_1200 = 96, FORMAT_7N1 = 2;
    /** A move takes 25 ms at this speed, so two fit a tick. */
    private static final int MOVES_PER_TICK = 2;

    private End cable;
    private boolean greet, wasReady;
    private int x, y, buttons;
    private int sentButtons;

    public SerialMouseBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.SERIAL_MOUSE_ENTITY.get(), pos, state);
    }

    /** Position of the computer at the other end, or null. */
    public BlockPos computerPos() { return cable == null ? null : cable.pos(); }

    /** @param x to the right @param y down @param buttons bit 0 left, bit 1 right */
    public void move(int x, int y, int buttons) {
        this.x = Math.clamp(this.x + x, -2000, 2000);
        this.y = Math.clamp(this.y + y, -2000, 2000);
        this.buttons = buttons;
    }

    void serverTick() {
        SerialPeer computer = SerialPeer.at(level, cable);
        if (level.getGameTime() % CHECK_INTERVAL == 0 && cable != null && level.isLoaded(cable.pos())
                && (computer == null || !new End(worldPosition, 0).equals(computer.cable(cable.port())))) {
            set(0, null);
            return;
        }
        List<Integer> characters = speak(computer == null ? 0 : computer.linesFrom(cable.port()));
        if (!characters.isEmpty()) {
            computer.receive(cable.port(), characters.stream().map(c -> SerialEvent.data(0, c, DIVISOR_1200, FORMAT_7N1)).toList());
        }
    }

    /** What it says in one tick, given the lines of the computer as {@link SerialPeer#linesFrom} reports them. */
    public List<Integer> speak(int seen) {
        boolean ready = (seen & SerialEvent.CTS) != 0;  // drivers look for a mouse by switching RTS off and on
        greet |= ready && !wasReady;
        wasReady = ready;
        List<Integer> characters = new ArrayList<>();
        if (!ready) {
            x = y = 0;  // no current, no mouse
            return characters;
        }
        if (greet) {
            greet = false;
            characters.add((int) 'M');
        }
        for (int i = 0; i < MOVES_PER_TICK && (x != 0 || y != 0 || buttons != sentButtons); i++) {
            int dx = Math.clamp(x, -127, 127), dy = Math.clamp(y, -127, 127);
            x -= dx;
            y -= dy;
            sentButtons = buttons;
            characters.add(0x40 | (buttons & 1) << 5 | (buttons & 2) << 3 | (dy & 0xC0) >> 4 | (dx & 0xC0) >> 6);
            characters.add(dx & 0x3F);
            characters.add(dy & 0x3F);
        }
        return characters;
    }

    void unplug() {
        SerialPeer computer = SerialPeer.at(level, cable);
        if (computer != null) {
            computer.set(cable.port(), null);
        }
        cable = null;
    }

    // ---- The port ----

    /** Its cord is part of it. */
    @Override
    public DeferredItem<Item> cableItem() { return Registry.MOUSE_SERIAL_ITEM; }

    @Override
    public BlockPos position() { return worldPosition; }

    @Override
    public boolean hasPorts() { return true; }

    @Override
    public int free() { return cable == null ? 0 : -1; }

    @Override
    public int number(int port) { return 0; }

    @Override
    public End cable(int port) { return port == 0 ? cable : null; }

    @Override
    public void set(int port, End end) {
        cable = end;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    public void receive(int port, List<SerialEvent> events) {
        for (SerialEvent event : events) {
            if (event.kind() == SerialEvent.Kind.LINES && (event.value() & SerialEvent.RTS) == 0) {
                wasReady = false;  // also when it was off for less than a tick
            }
        }
    }

    @Override
    public int linesFrom(int port) { return 0; }

    // ---- Saving ----

    private void saveCable(CompoundTag tag) {
        if (cable != null) {
            tag.put("computer", NbtUtils.writeBlockPos(cable.pos()));
            tag.putInt("port", cable.port());
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveCable(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int port = Math.clamp(tag.getInt("port"), 0, ServerRackBlockEntity.PORTS - 1);
        cable = NbtUtils.readBlockPos(tag, "computer").map(pos -> new End(pos, port)).orElse(null);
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
