package tactcraft.mod.palmtop;

import java.io.IOException;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.emulator.Disk;
import tactcraft.emulator.PortableDrive;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.SerialDeviceBlockEntity;
import tactcraft.mod.computer.ComputerManager;
import tactcraft.mod.computer.DiskStore;

/** A 3.5" floppy drive at a COM port, on the cells in it. DRVLINK.SYS makes a drive of it. */
public final class PortableDriveBlockEntity extends SerialDeviceBlockEntity {
    private static final double IDLE_WATTS = 0.05, BUSY_WATTS = PortableDriveItem.BUSY_WATTS;
    private static final int SECOND = 20;

    private final PortableDrive drive = new PortableDrive();
    private ItemStack item = Registry.PORTABLE_DRIVE_ITEM.toStack();
    private ItemStack floppy = ItemStack.EMPTY;
    private Disk disk;
    private boolean started, powered;

    public PortableDriveBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.PORTABLE_DRIVE_ENTITY.get(), pos, state, null);
    }

    @Override
    public Vec3 serialSocket() { return new Vec3(9.5, 1.1, 13.6); }

    private double watts() { return drive.isTurning() ? BUSY_WATTS : cable(0) == null ? 0 : IDLE_WATTS; }

    @Override
    protected double demand() { return 0; }

    @Override
    protected boolean isWorking() { return powered; }

    /** Asked when the cells or their charge may have changed, not all the time. */
    private void checkPower() { powered = item.getItem() instanceof PortableDriveItem drive && drive.hasPower(item); }

    @Override
    protected void receive(byte[] characters) { }

    @Override
    public void receive(int port, List<SerialEvent> events) {
        if (isWorking()) {
            drive.receive(events);
        }
    }

    // ---- The item and the floppy in it ----

    void setItem(ItemStack stack) {
        floppy = stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne();
        stack.remove(DataComponents.CONTAINER);
        item = stack;
        checkPower();
        setChanged();
    }

    /** Gives the item back. A second time there is nothing. */
    ItemStack takeItem() {
        close();
        ItemStack stack = item;
        if (!stack.isEmpty() && !floppy.isEmpty()) {
            stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(floppy)));
        }
        item = floppy = ItemStack.EMPTY;
        powered = false;
        return stack;
    }

    public boolean hasFloppy() { return !floppy.isEmpty(); }

    /** Puts another floppy in, or none, and returns the one that was there. */
    ItemStack swap(ItemStack next) {
        close();
        ItemStack before = floppy;
        floppy = next;
        play((next.isEmpty() ? Registry.SOUND_FLOPPY_EJECT : Registry.SOUND_FLOPPY_INSERT).get(), 0.5F, 1.1F);
        setChanged();
        return before;
    }

    private void open() {
        DiskStore.identify(floppy);
        try {
            disk = ComputerManager.get().disks().open(floppy);
            drive.insert(disk);
        } catch (IOException e) {
            TactCraft.LOG.error("The floppy at {} cannot be opened", worldPosition, e);
        }
    }

    private void close() {
        drive.insert(null);
        if (disk != null) {
            try {
                DiskStore.close(disk);
            } catch (IOException e) {
                TactCraft.LOG.error("A disk image was not closed cleanly", e);
            }
            disk = null;
        }
    }

    Component describe() {
        PortableDriveItem kind = (PortableDriveItem) Registry.PORTABLE_DRIVE_ITEM.get();
        return !isWorking() ? Component.translatable("message.tactcraft.drive_needs_cells")
                : Component.translatable(cable(0) == null ? "message.tactcraft.portable_drive_loose" : "message.tactcraft.portable_drive_empty",
                        kind.percent(item));
    }

    // ---- Work ----

    private void play(SoundEvent sound, float volume, float pitch) { level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, pitch); }

    void serverTick() {
        if (!started) {
            started = true;
            checkPower();
            drive.start(level.random.nextInt());
        }
        boolean fullSecond = isCheckTime(this);
        if (fullSecond) {
            checkSerial();
            useBattery();
        }
        if (disk == null && !floppy.isEmpty() && (fullSecond || !drive.isTurning())) {
            open();
        }
        if (isWorking()) {
            send(drive.tick());
            if (drive.takeMoved()) {
                play(Registry.SOUND_MODEM_RELAY.get(), 0.15F, 0.6F);
            }
        }
        BlockState now = getBlockState().setValue(PortableDriveBlock.DISK, hasFloppy()).setValue(PortableDriveBlock.ON, isWorking() && drive.isTurning());
        if (now != getBlockState()) {
            level.setBlock(worldPosition, now, Block.UPDATE_CLIENTS);
        }
    }

    private void useBattery() {
        if (watts() > 0 && item.getItem() instanceof PortableDriveItem drive) {
            drive.drain(item, watts(), SECOND);
            setChanged();
        }
        checkPower();
    }

    /** Takes the serial cable off. Returns false when there is none. */
    boolean unplug() { return pullSerial(); }

    // ---- Life and saving ----

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        close();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        close();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("item", item.saveOptional(registries));
        tag.put("floppy", floppy.saveOptional(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("item")) {
            item = ItemStack.parseOptional(registries, tag.getCompound("item"));
            floppy = ItemStack.parseOptional(registries, tag.getCompound("floppy"));
        }
    }
}
