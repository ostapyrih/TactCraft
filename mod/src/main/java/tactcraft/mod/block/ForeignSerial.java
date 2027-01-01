package tactcraft.mod.block;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.api.SerialSocket;
import tactcraft.api.SocketPlace;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Registry;

/** The serial port of a block of another mod. */
public class ForeignSerial implements SerialSocket, SerialPeer {
    private static final int CHECK_INTERVAL = 20;

    private final BlockEntity owner;
    /** Null when the layout finds one. */
    private final SocketPlace place;
    private final SocketLayout layout;
    private final Device device;
    private End cable;

    public ForeignSerial(BlockEntity owner, SocketPlace place, Device device) {
        this.owner = owner;
        this.place = place;
        layout = place == null ? new SocketLayout(owner) : null;
        this.device = device;
    }

    protected final SerialPeer other() { return SerialPeer.at(owner.getLevel(), cable); }

    @Override
    public SocketPlace place() { return place != null ? place : layout.place(SocketLayout.Kind.DB25, 0); }

    boolean isPlacedByLayout() { return layout != null; }

    @Override
    public boolean isConnected() { return cable != null; }

    @Override
    public boolean isComputerReady() {
        SerialPeer computer = other();
        return computer != null && (computer.linesFrom(cable.port()) & SerialEvent.DSR) != 0;
    }

    @Override
    public void send(byte[] characters) {
        SerialPeer computer = other();
        if (computer != null && characters.length > 0) {
            computer.receive(cable.port(), SerialDeviceBlockEntity.events(characters));
        }
    }

    @Override
    public boolean use(Player player, ItemStack stack) {
        if (stack.is(Registry.SERIAL_CABLE.get()) || stack.is(Registry.PHONE_DATA_CABLE.get())) {
            Cables.useSerialCable(player, stack, owner, -1);
            return true;
        }
        if (cable == null || !stack.is(Registry.SCREWDRIVER.get())) {
            return false;
        }
        DeferredItem<Item> item = itemOfCable();
        pull();
        Cables.click(owner.getLevel(), owner.getBlockPos(), 0.8F);
        player.getInventory().placeItemBackInInventory(item.toStack());
        return true;
    }

    private DeferredItem<Item> itemOfCable() {
        SerialPeer other = other();
        return other == null || other.cableItem() == null ? Registry.SERIAL_CABLE : other.cableItem();
    }

    private void pull() {
        SerialPeer computer = other();
        if (computer != null) {
            computer.set(cable.port(), null);
        }
        set(0, null);
    }

    @Override
    public void tick() {
        if (cable != null && owner.getLevel().getGameTime() % CHECK_INTERVAL == 0 && owner.getLevel().isLoaded(cable.pos())) {
            SerialPeer computer = other();
            if (computer == null || !new End(owner.getBlockPos(), 0).equals(computer.cable(cable.port()))) {
                set(0, null);
            }
        }
    }

    @Override
    public void remove() {
        if (cable != null) {
            DeferredItem<Item> item = itemOfCable();
            pull();
            Cables.drop(owner.getLevel(), owner.getBlockPos(), item);
        }
    }

    @Override
    public void save(CompoundTag tag) {
        if (cable != null) {
            tag.put("serial_cable", NbtUtils.writeBlockPos(cable.pos()));
            tag.putByte("serial_port", (byte) cable.port());
        }
    }

    @Override
    public void load(CompoundTag tag) {
        int port = tag.getByte("serial_port");
        cable = port < 0 || port >= SerialPorts.MAX ? null
                : NbtUtils.readBlockPos(tag, "serial_cable").map(pos -> new End(pos, port)).orElse(null);
    }

    protected void cableChanged() { device.cableChanged(); }

    // ---- For the other end ----

    /** It connects to a modem as well as to a computer. */
    @Override
    public DeferredItem<Item> cableItem() { return null; }

    @Override
    public boolean isService() { return true; }

    @Override
    public BlockPos position() { return owner.getBlockPos(); }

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
        owner.setChanged();
        cableChanged();
    }

    @Override
    public void receive(int port, List<SerialEvent> events) {
        byte[] characters = SerialDeviceBlockEntity.characters(events);
        if (characters.length > 0 && device.isReady()) {
            device.received(characters);
        }
    }

    @Override
    public int linesFrom(int port) { return device.isReady() ? SerialEvent.DSR | SerialEvent.CTS : 0; }
}
