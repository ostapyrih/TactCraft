package tactcraft.mod.printer;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.emulator.PrintedPage;
import tactcraft.emulator.PrinterLink;
import tactcraft.mod.Registry;
import tactcraft.mod.block.ParallelEnd;
import tactcraft.mod.block.ParallelPeer;
import tactcraft.mod.power.MainsPower;

/** A dot matrix printer: what is on its paper, how much of that is left, and its cable. */
public final class PrinterBlockEntity extends BlockEntity implements MainsPower.Appliance, ParallelPeer {
    private static final double IDLE_WATTS = 12, PRINTING_WATTS = 45;
    /** 80 characters in a second. */
    private static final int SPEED = 4;
    private static final Vec3 SOCKET = new Vec3(5, 2.2, 14.5);
    private static final int FEED_TICKS = 2, SKIP_SHEET_TICKS = 20, HEAD_SOUND = 10, CHECK_INTERVAL = 20;
    static final int SHEETS_IN_PACK = 32, MOST_SHEETS = 2 * SHEETS_IN_PACK;
    /** Printed sheets hang together; a longer strip falls out by itself. */
    public static final int MOST_PRINTED = 8;

    private final MainsPower mains;
    private final PrinterLink link = new PrinterLink();
    private final PrintedPage page = new PrintedPage();
    private final List<String> printed = new ArrayList<>();
    private int sheets;
    private final ParallelEnd cable = new ParallelEnd(this);
    private int wait, sinceHeadSound = HEAD_SOUND;
    private boolean printing, broken;

    public PrinterBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.PRINTER_ENTITY.get(), pos, state);
        mains = MainsPower.of(this, () -> printing ? PRINTING_WATTS : IDLE_WATTS, new MainsPower.Inlet(3.5, 2.2, 14.5));
    }

    @Override
    public MainsPower mains() { return mains; }

    @Override
    public PrinterLink link() { return link; }

    @Override
    public ParallelEnd parallelEnd() { return cable; }

    @Override
    public Vec3 parallelSocket() { return SOCKET; }

    @Override
    public boolean isPrinter() { return true; }

    public int sheets() { return sheets; }

    private void play(SoundEvent sound, float volume) {
        level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, 1);
    }

    // ---- Printing ----

    void serverTick() {
        cable.check();
        boolean on = mains.isPresent();
        link.set(on, sheets > 0);
        sinceHeadSound++;
        printing = on && sheets > 0 && (wait > 0 || !link.isEmpty());
        if (!on) {
            link.clear();
        } else if (wait > 0) {
            wait--;
        } else if (printing) {
            print();
        }
    }

    private void print() {
        for (int i = 0; i < SPEED && wait == 0 && sheets > 0; i++) {
            int c = link.poll();
            if (c < 0) {
                break;
            }
            switch (page.accept(c)) {
                case PRINT -> {
                    if (sinceHeadSound >= HEAD_SOUND) {
                        sinceHeadSound = 0;
                        play(Registry.SOUND_PRINTER_HEAD.get(), 0.5F);
                    }
                }
                case RETURN -> {
                    wait = 1;
                    play(Registry.SOUND_PRINTER_RETURN.get(), 0.35F);
                }
                case FEED -> {
                    wait = FEED_TICKS;
                    play(Registry.SOUND_PRINTER_FEED.get(), 0.35F);
                }
                case PAGE -> {
                    wait = SKIP_SHEET_TICKS;
                    play(Registry.SOUND_PRINTER_FEED.get(), 0.5F);
                    finishSheet();
                }
                default -> { }
            }
        }
        setChanged();
    }

    private void finishSheet() {
        printed.add(page.finish());
        setSheets(sheets - 1);
        if (printed.size() >= MOST_PRINTED) {
            Block.popResource(level, worldPosition.above(), takePrinted());
        }
    }

    private ItemStack takePrinted() {
        ItemStack stack = PrintoutItem.of(printed);
        printed.clear();
        setChanged();
        return stack;
    }

    private void setSheets(int count) {
        sheets = count;
        setChanged();
        BlockState state = getBlockState().setValue(PrinterBlock.PAPER, sheets > 0);
        if (!broken && state != getBlockState()) {
            level.setBlock(worldPosition, state, Block.UPDATE_CLIENTS);
        }
    }

    // ---- What players do ----

    /** Returns false when it is full. */
    boolean addPaper() {
        if (sheets + SHEETS_IN_PACK > MOST_SHEETS) {
            return false;
        }
        setSheets(sheets + SHEETS_IN_PACK);
        play(Registry.SOUND_PRINTER_FEED.get(), 0.5F);
        return true;
    }

    /** Tears off what is printed. A sheet that is not full is thrown out first. Returns nothing when there is none. */
    public ItemStack tearOff() {
        if (page.isUsed() && sheets > 0) {
            printed.add(page.finish());
            setSheets(sheets - 1);
        }
        return printed.isEmpty() ? ItemStack.EMPTY : takePrinted();
    }

    void press(Player player) {
        if (printing) {
            player.displayClientMessage(Component.translatable("message.tactcraft.printer_printing"), true);
            return;
        }
        ItemStack stack = tearOff();
        if (stack.isEmpty()) {
            player.displayClientMessage(describe(), true);
        } else {
            play(Registry.SOUND_PRINTER_FEED.get(), 0.5F);
            player.getInventory().placeItemBackInInventory(stack);
        }
    }

    private Component describe() {
        String state = !mains.isPresent() ? "printer_off" : sheets == 0 ? "printer_no_paper" : cable.computerPos() == null ? "printer_no_computer" : "printer_ready";
        return Component.translatable("message.tactcraft." + state, sheets);
    }

    /** What falls out when the block is broken. */
    void dismantle() {
        broken = true;  // or taking the last sheet would bring the block back
        if (cable.disconnect()) {
            Block.popResource(level, worldPosition, Registry.PARALLEL_CABLE.toStack());
        }
        ItemStack paper = tearOff();
        if (!paper.isEmpty()) {
            Block.popResource(level, worldPosition, paper);
        }
        if (sheets >= SHEETS_IN_PACK) {
            Block.popResource(level, worldPosition, new ItemStack(Registry.PRINTER_PAPER.get(), sheets / SHEETS_IN_PACK));
        }
    }

    // ---- Saving ----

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
        tag.putInt("sheets", sheets);
        tag.putByteArray("buffer", link.save());
        if (page.isUsed()) {
            tag.putString("page", page.save());
            tag.putInt("position", page.position());
        }
        ListTag list = new ListTag();
        printed.forEach(text -> list.add(StringTag.valueOf(text)));
        tag.put("printed", list);
        mains.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        cable.load(tag);
        if (tag.contains("sheets")) {  // clients get only the cable
            sheets = tag.getInt("sheets");
            link.load(tag.getByteArray("buffer"));
            page.load(tag.getString("page"), tag.contains("position") ? tag.getInt("position") : -1);
            printed.clear();
            tag.getList("printed", Tag.TAG_STRING).forEach(text -> printed.add(text.getAsString()));
            mains.load(tag);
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
