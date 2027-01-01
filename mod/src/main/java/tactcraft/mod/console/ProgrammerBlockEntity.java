package tactcraft.mod.console;

import java.io.IOException;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import tactcraft.emulator.ChipLink;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.ParallelEnd;
import tactcraft.mod.block.ParallelPeer;
import tactcraft.mod.power.MainsPower;

/** Writes games on chips, one after the other, as many as the computer has asked for. */
public final class ProgrammerBlockEntity extends BlockEntity implements MainsPower.Appliance, ParallelPeer {
    /** What the computer is told: nothing, no blank chips, the written ones are in the way, or the file is gone. */
    static final int FINE = 0, NO_CHIPS = 1, FULL = 2, LOST = 3;
    static final int BLANK = 0, WRITTEN = 1;
    private static final double IDLE_WATTS = 3, WRITING_WATTS = 9;
    /** A tenth of a second for a kilobyte, as the quick way of 1986 needs for a chip of 128 KB: about 13 seconds. */
    private static final int TICKS_PER_KILOBYTE = 2, SHORTEST = 20;
    private static final Vec3 SOCKET = new Vec3(8, 1.75, 14);

    private final MainsPower mains = MainsPower.of(this, () -> isWriting() ? WRITING_WATTS : IDLE_WATTS, new MainsPower.Inlet(3, 1.75, 14, MainsPower.Plug.DC_12));
    private final ParallelEnd cable = new ParallelEnd(this);
    private final ChipLink link = new ChipLink(ChipLink.PROGRAMMER, WrittenGame::judge);
    private final ItemStackHandler chips = new ItemStackHandler(2) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) { return stack.is(slot == BLANK ? Registry.EPROM_BLANK.get() : Registry.EPROM_WRITTEN.get()); }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            show();
        }
    };
    private WrittenGame job, readable;
    private int kilobytes, left, done, progress, problem;

    public ProgrammerBlockEntity(BlockPos pos, BlockState state) { super(Registry.PROGRAMMER_ENTITY.get(), pos, state); }

    @Override
    public MainsPower mains() { return mains; }

    @Override
    public ParallelEnd parallelEnd() { return cable; }

    @Override
    public ChipLink link() { return link; }

    @Override
    public Vec3 parallelSocket() { return SOCKET; }

    private boolean isWriting() { return left > 0 && problem == FINE; }

    /** For hoppers: blank chips in from everywhere, written ones out. */
    public IItemHandler hopperSide() {
        return new IItemHandler() {
            @Override public int getSlots() { return chips.getSlots(); }
            @Override public ItemStack getStackInSlot(int slot) { return chips.getStackInSlot(slot); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return slot == BLANK ? chips.insertItem(slot, stack, simulate) : stack; }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return slot == WRITTEN ? chips.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
            }
            @Override public int getSlotLimit(int slot) { return chips.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return slot == BLANK && chips.isItemValid(slot, stack); }
        };
    }

    void serverTick() {
        cable.check();
        boolean on = mains.isPresent();
        link.setOn(on);
        if (on) {
            listen();
            write();
        }
        ItemStack written = chips.getStackInSlot(WRITTEN);
        if (!Objects.equals(readable, WrittenGame.of(written))) {
            readable = WrittenGame.of(written);
            try {
                link.setChip(readable == null ? new byte[0] : WrittenGame.load(level.getServer(), readable.id()));
            } catch (IOException e) {
                link.setChip(new byte[0]);
            }
        }
        link.report(left > 0, chips.getStackInSlot(BLANK).getCount(), left, done, problem);
        show();
    }

    private void listen() {
        if (link.takeStop()) {
            left = progress = 0;
            setChanged();
        }
        int copies = link.takeCopies();
        ChipLink.File file = link.file();
        if (copies > 0 && file != null) {
            try {
                job = WrittenGame.store(level.getServer(), file);
                kilobytes = (file.data().length + 1023) / 1024;
                left = copies;
                done = progress = 0;
            } catch (IOException e) {
                TactCraft.LOG.error("Cannot keep a game", e);
            }
            setChanged();
        }
    }

    private void write() {
        if (left == 0) {
            problem = FINE;
            return;
        }
        ItemStack chip = job.on(Registry.EPROM_WRITTEN.toStack());
        problem = chips.getStackInSlot(BLANK).isEmpty() ? NO_CHIPS : !chips.insertItem(WRITTEN, chip, true).isEmpty() ? FULL : FINE;
        if (problem != FINE || ++progress < Math.max(SHORTEST, kilobytes * TICKS_PER_KILOBYTE)) {
            return;
        }
        progress = 0;
        left--;
        done++;
        chips.extractItem(BLANK, 1, false);
        chips.insertItem(WRITTEN, chip, false);
        Cables.click(level, worldPosition, 1.5F);
    }

    private void show() {
        if (level == null || level.isClientSide || isRemoved()) {
            return;
        }
        ProgrammerBlock.Look look = isWriting() && mains.isPresent() ? ProgrammerBlock.Look.WRITING
                : chips.getStackInSlot(BLANK).isEmpty() && chips.getStackInSlot(WRITTEN).isEmpty() ? ProgrammerBlock.Look.EMPTY : ProgrammerBlock.Look.CHIP;
        if (getBlockState().getBlock() instanceof ProgrammerBlock && getBlockState().getValue(ProgrammerBlock.LOOK) != look) {
            level.setBlock(worldPosition, getBlockState().setValue(ProgrammerBlock.LOOK, look), Block.UPDATE_CLIENTS);
        }
    }

    void insert(Player player, ItemStack stack) {
        ItemStack rest = chips.insertItem(stack.is(Registry.EPROM_BLANK.get()) ? BLANK : WRITTEN, stack.copy(), false);
        if (rest.getCount() == stack.getCount()) {
            Cables.say(player, "programmer_full");
            return;
        }
        Cables.click(level, worldPosition, 1.1F);
        stack.consume(stack.getCount() - rest.getCount(), player);
        say(player);
    }

    /** With an empty hand: the written chips, then the blank ones unless they are needed. */
    void take(Player player) {
        int slot = !chips.getStackInSlot(WRITTEN).isEmpty() ? WRITTEN : left == 0 && !chips.getStackInSlot(BLANK).isEmpty() ? BLANK : -1;
        if (slot < 0) {
            say(player);
            return;
        }
        player.getInventory().placeItemBackInInventory(chips.extractItem(slot, 64, false));
        Cables.click(level, worldPosition, 0.8F);
    }

    private void say(Player player) {
        String key = !mains.isPresent() ? "programmer_off" : cable.computerPos() == null ? "programmer_no_computer" : left > 0 ? "programmer_writing" : "programmer_ready";
        player.displayClientMessage(Component.translatable("message.tactcraft." + key, chips.getStackInSlot(BLANK).getCount(), done, done + left), true);
    }

    void dismantle() {
        if (cable.disconnect()) {
            Block.popResource(level, worldPosition, Registry.PARALLEL_CABLE.toStack());
        }
        for (int i = 0; i < chips.getSlots(); i++) {
            Block.popResource(level, worldPosition, chips.getStackInSlot(i));
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        mains.attach();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        mains.detach();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        cable.save(tag);
        mains.save(tag);
        tag.put("chips", chips.serializeNBT(registries));
        if (left > 0) {
            tag.putString("game", job.id());
            tag.putString("title", job.title());
            tag.putBoolean("pocket", job.pocket());
            tag.putIntArray("job", new int[] {kilobytes, left, done, progress});
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        cable.load(tag);
        if (tag.contains("chips")) {  // clients get only the cable
            mains.load(tag);
            chips.deserializeNBT(registries, tag.getCompound("chips"));
            int[] work = tag.getIntArray("job");
            if (work.length == 4) {
                job = new WrittenGame(tag.getString("game"), tag.getString("title"), tag.getBoolean("pocket"));
                kilobytes = work[0];
                left = work[1];
                done = work[2];
                progress = work[3];
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        cable.save(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
