package tactcraft.mod.block;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.emulator.Disk;
import tactcraft.emulator.RunningComputer;
import tactcraft.emulator.ScreenFrame;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.computer.CaseMenu;
import tactcraft.mod.computer.ComputerManager;
import tactcraft.mod.computer.DiskStore;
import tactcraft.mod.computer.HardwareCheck;
import tactcraft.mod.network.ScreenPayload;
import tactcraft.mod.power.MainsPower;

/** A computer in the world: its parts, whether it is on, and who is watching its screen. */
public final class PcCaseBlockEntity extends BlockEntity implements MenuProvider {
    private static final int CMOS_SIZE = 128;
    private static final double WATCH_DISTANCE = 32;
    private static final int SCREEN_INTERVAL = 2;
    /** An XT supply loses almost a third of its power as heat. */
    private static final double PSU_EFFICIENCY = 0.7;
    /** After a chunk loads, its power network needs a moment. A computer that slept waits this long for it. */
    private static final int WAKE_PATIENCE = 100;

    private final CaseInventory parts = new CaseInventory() {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            if (level != null && !level.isClientSide && isFloppy(slot)) {
                floppyChanged(slot);
            }
        }
    };
    private UUID id = UUID.randomUUID();
    private byte[] cmos = new byte[CMOS_SIZE];
    private boolean on;
    private final MainsPower mains = MainsPower.of(this, () -> on ? parts.load() / PSU_EFFICIENCY : 0);
    private int ticksWithoutPower;

    private RunningComputer computer;
    /** Drives the running machine was built with, by slot: its number in the machine, or -1. */
    private final int[] driveNumbers = new int[CaseInventory.DRIVES];
    private int driveCount;
    private double speakerHz;
    /** The last frame each nearby player has received. */
    private final Map<UUID, ScreenFrame> watchers = new HashMap<>();

    public PcCaseBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.PC_CASE_ENTITY.get(), pos, state);
    }

    public UUID computerId() { return id; }

    public CaseInventory parts() { return parts; }

    public boolean isOn() { return on; }

    public MainsPower mains() { return mains; }

    /** The picture right now, or null when the machine is not running. */
    public ScreenFrame frame() { return computer == null ? null : computer.output().frame(); }

    // ---- What players do ----

    public void togglePower(Player player) {
        level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, on ? 0.7F : 0.9F);
        if (on) {
            switchOff();
            return;
        }
        var fault = HardwareCheck.check(parts, mains.isPresent());
        mains.reset();
        if (fault.isPresent()) {
            if (fault.get().beeps()) {
                playSpeaker(220);
            }
            player.displayClientMessage(Component.translatable(fault.get().translationKey()), true);
        } else if (ComputerManager.get().isFull()) {
            player.displayClientMessage(Component.translatable("message.tactcraft.too_many"), true);
        } else {
            setOn(true);
        }
    }

    public void insertFloppy(Player player, ItemStack stack) {
        for (int i = 0; i < CaseInventory.DRIVES; i++) {
            int slot = CaseInventory.FIRST_FLOPPY + i;
            if (parts.getStackInSlot(slot).isEmpty() && parts.isItemValid(slot, stack)) {
                parts.setStackInSlot(slot, stack.split(1));
                level.playSound(null, worldPosition, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.4F, 0.6F);
                return;
            }
        }
        player.displayClientMessage(Component.translatable("message.tactcraft.no_free_drive"), true);
    }

    public void ejectFloppy(Player player) {
        for (int slot = CaseInventory.SIZE - 1; slot >= CaseInventory.FIRST_FLOPPY; slot--) {
            ItemStack floppy = parts.getStackInSlot(slot);
            if (!floppy.isEmpty()) {
                parts.setStackInSlot(slot, ItemStack.EMPTY);
                player.getInventory().placeItemBackInInventory(floppy);
                level.playSound(null, worldPosition, SoundEvents.WOODEN_BUTTON_CLICK_OFF, SoundSource.BLOCKS, 0.4F, 0.6F);
                return;
            }
        }
    }

    /** A key event from a player. Ignored without a keyboard, as is everything typed at a switched-off computer. */
    public void key(int scanCode) {
        if (computer != null && Connections.hasKeyboard(level, worldPosition)) {
            computer.submit(machine -> machine.key(scanCode));
        }
    }

    // ---- Life of the machine ----

    void serverTick() {
        if (on && !mains.isPresent()) {
            powerFailed();
        } else {
            ticksWithoutPower = 0;
        }
        if (on && computer == null && mains.isPresent()) {
            start();
        }
        if (computer != null) {
            computer.tick();
            if (computer.hasFailed()) {
                TactCraft.LOG.error("The computer at {} crashed and was switched off", worldPosition);
                switchOff();
            } else {
                observe(computer.output());
            }
        }
        if (level.getGameTime() % SCREEN_INTERVAL == 0) {
            sendScreen();
        }
    }

    /** Memory is lost, disks are not. */
    private void powerFailed() {
        if (computer != null) {
            switchOff();
        } else if (++ticksWithoutPower > WAKE_PATIENCE && ComputerManager.get().isReady(id)) {
            ComputerManager.get().forget(id);
            setOn(false);
        }
    }

    private void start() {
        ComputerManager manager = ComputerManager.get();
        if (manager == null || !manager.isReady(id)) {
            return;  // still writing files from last time
        }
        if (HardwareCheck.check(parts, true).isPresent()) {
            setOn(false);
            return;
        }
        for (int slot = 0; slot < CaseInventory.SIZE; slot++) {
            DiskStore.identify(parts.getStackInSlot(slot));
        }
        driveCount = 0;
        for (int i = 0; i < CaseInventory.DRIVES; i++) {
            boolean connected = HardwareCheck.hasFloppyController(parts)
                    && !parts.getStackInSlot(CaseInventory.FIRST_DRIVE + i).isEmpty();
            driveNumbers[i] = connected ? driveCount++ : -1;
        }
        try {
            computer = manager.start(this, parts, cmos.clone());
            setChanged();
        } catch (IOException | RuntimeException e) {
            TactCraft.LOG.error("The computer at {} cannot start", worldPosition, e);
            setOn(false);
        }
    }

    private void observe(RunningComputer.Output output) {
        if (!java.util.Arrays.equals(output.cmos(), cmos)) {
            cmos = output.cmos();
            setChanged();
        }
        if (output.speakerHz() != speakerHz) {
            speakerHz = output.speakerHz();
            if (speakerHz > 0) {
                playSpeaker(speakerHz);
            }
        }
    }

    /** Plays the nearest pitch in the two octaves the game can do. */
    private void playSpeaker(double hz) {
        double pitch = hz / 370;
        while (pitch > 2) {
            pitch /= 2;
        }
        while (pitch < 0.5) {
            pitch *= 2;
        }
        level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.5F, (float) pitch);
    }

    private void floppyChanged(int slot) {
        int bay = slot - CaseInventory.FIRST_FLOPPY;
        ItemStack stack = parts.getStackInSlot(slot);
        DiskStore.identify(stack);
        if (computer != null && driveNumbers[bay] >= 0) {
            int drive = driveNumbers[bay];
            ItemStack medium = stack.copy();
            DiskStore disks = ComputerManager.get().disks();
            computer.submit(machine -> {
                DiskStore.close(machine.insertFloppy(drive, null));
                Disk disk = disks.open(medium);
                machine.insertFloppy(drive, disk);
            });
        }
        updateState();
    }

    private void switchOff() {
        stop(false);
        setOn(false);
    }

    /** Freezes the machine until the chunk or the server comes back. */
    public void sleep() { stop(true); }

    private void stop(boolean asleep) {
        if (computer != null) {
            ComputerManager.get().stop(this, computer, driveCount, asleep);
            computer = null;
            speakerHz = 0;
        }
    }

    private void setOn(boolean value) {
        on = value;
        setChanged();
        updateState();
    }

    private void updateState() {
        BlockState state = getBlockState();
        boolean disk = false;
        for (int i = CaseInventory.FIRST_FLOPPY; i < CaseInventory.SIZE; i++) {
            disk |= !parts.getStackInSlot(i).isEmpty();
        }
        BlockState next = state.setValue(PcCaseBlock.ON, on).setValue(PcCaseBlock.DISK, disk);
        if (next != state && !isRemoved()) {
            level.setBlock(worldPosition, next, Block.UPDATE_CLIENTS);
        }
    }

    /** The block is gone: lose the memory, drop the parts. */
    void dismantle() {
        stop(false);
        on = false;
        for (int slot = 0; slot < CaseInventory.SIZE; slot++) {
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
                    parts.getStackInSlot(slot));
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        mains.attach();
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        sleep();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        stop(false);  // does nothing after onChunkUnloaded
        mains.detach();
    }

    // ---- Screen ----

    private void sendScreen() {
        ScreenFrame frame = frame();
        if (frame == null && watchers.isEmpty()) {
            return;
        }
        Map<UUID, ScreenFrame> previous = new HashMap<>(watchers);
        watchers.clear();
        for (ServerPlayer player : ((ServerLevel) level).players()) {
            if (!player.blockPosition().closerThan(worldPosition, WATCH_DISTANCE)) {
                continue;
            }
            ScreenFrame known = previous.get(player.getUUID());
            if (frame == null) {
                if (known != null) {
                    player.connection.send(ScreenPayload.off(worldPosition));
                }
                continue;
            }
            watchers.put(player.getUUID(), frame);
            if (known != frame) {
                player.connection.send(ScreenPayload.of(worldPosition, known, frame));
            }
        }
    }

    // ---- Menu and saving ----

    @Override
    public Component getDisplayName() { return getBlockState().getBlock().getName(); }

    @Override
    public AbstractContainerMenu createMenu(int window, Inventory inventory, Player player) {
        return new CaseMenu(window, inventory, parts, () -> on, this::togglePower,
                ContainerLevelAccess.create(level, worldPosition));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("parts", parts.serializeNBT(registries));
        tag.putUUID("computer", id);
        tag.putByteArray("cmos", cmos);
        tag.putBoolean("on", on);
        mains.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        parts.deserializeNBT(registries, tag.getCompound("parts"));
        if (tag.hasUUID("computer")) {
            id = tag.getUUID("computer");
        }
        cmos = java.util.Arrays.copyOf(tag.getByteArray("cmos"), CMOS_SIZE);
        on = tag.getBoolean("on");
        mains.load(tag);
    }
}
