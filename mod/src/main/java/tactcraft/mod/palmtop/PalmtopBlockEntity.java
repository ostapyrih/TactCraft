package tactcraft.mod.palmtop;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.emulator.BatteryGauge;
import tactcraft.emulator.Machine;
import tactcraft.emulator.RunningComputer;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.ComputerHost;
import tactcraft.mod.block.ScreenSender;
import tactcraft.mod.block.SerialPorts;
import tactcraft.mod.computer.ComputerManager;
import tactcraft.mod.computer.DiskStore;
import tactcraft.mod.computer.MediumSlot;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.walkie.Rechargeable;

/**
 * The computer in a palmtop: an XT with 640 KB, a colour card on a grey display, a disk in memory and COM1. Its switch does
 * not end the programs. They wait, also in a pocket, until it is on again.
 */
public final class PalmtopBlockEntity extends BlockEntity implements ComputerHost, MainsPower.Appliance {
    private static final int CMOS_SIZE = 128, SECOND = 20, SCREEN_INTERVAL = 2;
    /** A notebook without a disk that turns. Its battery lasts for two hours of play. */
    public static final double WATTS = 5, EFFICIENCY = 0.85;
    /**
     * VoltCraft charges as if an hour of play were a day, while this computer uses its battery in the time of the player. So
     * the charger works in that time, too: what goes in is what comes out, less the losses, and that takes two hours.
     */
    public static final int SLOWER = 24;

    private final MainsPower mains = MainsPower.of(this, () -> ((isOn() ? WATTS : 0) + wanted()) / EFFICIENCY,
            new MainsPower.Inlet(15.05, 0.65, 11.3, MainsPower.Plug.LOW_VOLTAGE));
    private final SerialPorts serial = new SerialPorts(this);
    private final ScreenSender screen = new ScreenSender();
    private ItemStack item = Registry.PALMTOP_ITEM.toStack();
    private ItemStack card = ItemStack.EMPTY;
    private final MediumSlot slot = new MediumSlot((machine, disk) -> machine.insertFloppy(0, disk));
    /** On the client. */
    private boolean cardShown;
    private byte[] cmos = new byte[CMOS_SIZE];
    private boolean on;
    private RunningComputer computer;
    /** What the programs have heard about the battery. */
    private BatteryGauge shown;

    public PalmtopBlockEntity(BlockPos pos, BlockState state) { super(Registry.PALMTOP_ENTITY.get(), pos, state); }

    @Override
    public MainsPower mains() { return mains; }

    public boolean isOn() { return on; }

    @Override
    public UUID computerId() { return item.get(Registry.DISK_ID.get()); }

    @Override
    public RunningComputer running() { return computer; }

    @Override
    public SerialPorts serial() { return serial; }

    @Override
    public CaseBack.Card card(int position) { return position == 0 ? CaseBack.Card.SERIAL : CaseBack.Card.NONE; }

    // ---- The item ----

    void setItem(ItemStack stack) {
        card = stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne();
        stack.remove(DataComponents.CONTAINER);
        item = stack;
        cmos = Arrays.copyOf(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getByteArray("cmos"), CMOS_SIZE);
        setChanged();
    }

    /** Suspends the machine and gives the item back. A second time there is nothing. */
    ItemStack takeItem() {
        suspend();
        serial.dropAll();
        ItemStack stack = item;
        if (!stack.isEmpty()) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putByteArray("cmos", cmos));
            if (!card.isEmpty()) {
                stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(card)));
            }
        }
        item = card = ItemStack.EMPTY;
        return stack;
    }

    private double wanted() { return item.getItem() instanceof Rechargeable battery ? battery.wantedWatts(item) : 0; }

    // ---- The memory card ----

    public boolean hasCard() { return level.isClientSide ? cardShown : !card.isEmpty(); }

    /** Puts another card into the slot, or none, and returns the one that was there. */
    ItemStack swapCard(ItemStack next) {
        ItemStack before = card;
        card = next;
        DiskStore.identify(card);
        level.playSound(null, worldPosition, (next.isEmpty() ? Registry.SOUND_FLOPPY_EJECT : Registry.SOUND_FLOPPY_INSERT).get(), SoundSource.BLOCKS, 0.3F, 1.3F);
        if (computer != null) {
            slot.put(computer, card);
        }
        cablesChanged();
        return before;
    }

    @Override
    public void ejectCard(Player player) {
        if (!card.isEmpty()) {
            player.getInventory().placeItemBackInInventory(swapCard(ItemStack.EMPTY));
        }
    }

    // ---- What players do ----

    @Override
    public void togglePower(Player player) {
        if (on) {
            suspend();
        } else if (!hasPower()) {
            player.displayClientMessage(Component.translatable("message.tactcraft.battery_empty"), true);
            return;
        } else if (ComputerManager.get().isFull()) {
            player.displayClientMessage(Component.translatable("message.tactcraft.too_many"), true);
            return;
        } else {
            setOn(true);
        }
        mains.reset();
        level.playSound(null, worldPosition, Registry.SOUND_KEY.get(), SoundSource.BLOCKS, 0.4F, 0.7F);
    }

    @Override
    public void reset() {
        if (computer != null) {
            computer.submit(Machine::reset);
        }
    }

    @Override
    public void key(int scanCode) {
        if (computer != null) {
            computer.submit(machine -> machine.key(scanCode));
        }
    }

    /** Somebody touches the display, at a point of 640 x 200. */
    public void pen(int x, int y, boolean down) {
        if (computer != null) {
            computer.submit(machine -> machine.pen(x, y, down));
        }
    }

    @Override
    public void paste(String text) {
        if (computer != null) {
            computer.submit(machine -> machine.paste(text));
        }
    }

    // ---- Work ----

    private boolean hasPower() { return mains.isPresent() || Rechargeable.charge(item) > 0; }

    void serverTick() {
        serial.check();
        if (level.getGameTime() % SECOND == 0) {
            useBattery();
            showBattery();
        }
        if (on && computer == null) {
            start();
        }
        if (computer != null) {
            computer.tick();
            if (computer.hasFailed()) {
                TactCraft.LOG.error("The palmtop at {} crashed and was switched off", worldPosition);
                suspend();
            } else {
                byte[] settings = computer.output().cmos();
                if (!Arrays.equals(settings, cmos)) {
                    cmos = settings;
                    setChanged();
                }
                serial.exchange(computer);
            }
        }
        if (level.getGameTime() % SCREEN_INTERVAL == 0) {
            screen.send((ServerLevel) level, worldPosition, frame());
        }
    }

    private void useBattery() {
        if (mains.isPresent()) {
            if (wanted() > 0 && level.getGameTime() / SECOND % SLOWER == 0) {
                ((Rechargeable) item.getItem()).fill(item, wanted(), SECOND);
                setChanged();
            }
        } else if (on) {
            Rechargeable.drain(item, WATTS * SECOND / 72_000, SECOND);
            setChanged();
            if (!hasPower()) {
                suspend();
            }
        }
    }

    /** For the command BATTERY and programs of players. */
    private void showBattery() {
        if (computer == null) {
            return;
        }
        BatteryGauge gauge = new BatteryGauge(Rechargeable.percent(item), mains.isPresent(), mains.isPresent() && wanted() > 0,
                mains.isPresent() ? BatteryGauge.UNKNOWN : (int) Math.min(6000, Rechargeable.charge(item) / WATTS * 60));
        if (!gauge.equals(shown)) {
            shown = gauge;
            computer.submit(machine -> machine.setBattery(gauge));
        }
    }

    private void start() {
        DiskStore.identify(item);
        ComputerManager manager = ComputerManager.get();
        if (manager == null || !manager.isReady(computerId())) {
            return;  // still writing files from last time
        }
        boolean awake;
        try {
            awake = manager.isAsleep(computerId());
            computer = manager.startPalmtop(this, item, card, cmos.clone());
            serial.started(computer);
            shown = null;
            showBattery();
            setChanged();
        } catch (IOException | RuntimeException e) {
            TactCraft.LOG.error("The palmtop at {} cannot start", worldPosition, e);
            setOn(false);
            return;
        }
        reportStart(awake);
    }

    private void suspend() {
        sleep();
        if (on) {
            setOn(false);
        }
    }

    @Override
    public void sleep() {
        if (computer != null) {
            ComputerManager.get().stop(this, computer, 1, true);
            boolean kept = !computer.hasFailed();
            computer = null;
            serial.stopped();
            reportStop(kept);
        }
    }

    private void setOn(boolean value) {
        on = value;
        setChanged();
        if (!isRemoved() && level.getBlockState(worldPosition).getBlock() instanceof PalmtopBlock) {
            level.setBlock(worldPosition, getBlockState().setValue(PalmtopBlock.OPEN, on), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void cablesChanged() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // ---- Life and saving ----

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
        sleep();
        if (level instanceof ServerLevel server) {
            screen.send(server, worldPosition, null);
        }
        mains.detach();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("card_shown", hasCard());
        serial.save(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("item", item.saveOptional(registries));
        tag.put("card", card.saveOptional(registries));
        tag.putByteArray("cmos", cmos);
        tag.putBoolean("on", on);
        serial.save(tag);
        mains.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        serial.load(tag);
        cardShown = tag.getBoolean("card_shown");
        if (tag.contains("item")) {
            item = ItemStack.parseOptional(registries, tag.getCompound("item"));
            card = ItemStack.parseOptional(registries, tag.getCompound("card"));
            cmos = Arrays.copyOf(tag.getByteArray("cmos"), CMOS_SIZE);
            on = tag.getBoolean("on");
            mains.load(tag);
        }
    }
}
