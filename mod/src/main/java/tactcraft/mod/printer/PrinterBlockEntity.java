package tactcraft.mod.printer;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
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
import tactcraft.mod.console.Cartridges;
import tactcraft.mod.power.MainsPower;

/** A dot matrix printer: what is on its paper, how much of that is left, and its cable. */
public final class PrinterBlockEntity extends BlockEntity implements MainsPower.Appliance, ParallelPeer {
    private static final double IDLE_WATTS = 12, PRINTING_WATTS = 45;
    /** 80 characters in a second. */
    private static final int SPEED = 4;
    /** Columns of a picture go much faster than letters. */
    private static final int DOTS_SPEED = 32;
    private static final Vec3 SOCKET = new Vec3(5, 2.2, 14.5);
    private static final int FEED_TICKS = 2, SKIP_SHEET_TICKS = 20, SKIP_LABEL_TICKS = 6, HEAD_SOUND = 10, CHECK_INTERVAL = 20;
    static final int SHEETS_IN_PACK = 32, MOST_SHEETS = 2 * SHEETS_IN_PACK;
    /** Printed sheets hang together; a longer strip falls out by itself. */
    public static final int MOST_PRINTED = 8;
    static final int MOST_LABELS = 64;

    private final MainsPower mains;
    private final PrinterLink link = new PrinterLink();
    private final PrintedPage page = new PrintedPage();
    private final List<String> printed = new ArrayList<>(), pictures = new ArrayList<>();
    private final List<Sticker> stickers = new ArrayList<>();
    private int sheets, labels;
    /** Whether it takes labels now and not paper, even when there are none left. */
    private boolean onLabels;
    private boolean colour;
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

    public int labels() { return labels; }

    public boolean hasColourRibbon() { return colour; }

    private int left() { return onLabels ? labels : sheets; }

    private void play(SoundEvent sound, float volume) {
        level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, 1);
    }

    // ---- Printing ----

    void serverTick() {
        cable.check();
        boolean on = mains.isPresent();
        link.set(on, left() > 0);
        sinceHeadSound++;
        printing = on && left() > 0 && (wait > 0 || !link.isEmpty());
        if (!on) {
            link.clear();
        } else if (wait > 0) {
            wait--;
        } else if (printing) {
            print();
        }
    }

    private void print() {
        for (int work = 0; work < DOTS_SPEED && wait == 0 && left() > 0; ) {
            int c = link.poll();
            if (c < 0) {
                break;
            }
            PrintedPage.Action action = page.accept(c);
            work += action == PrintedPage.Action.DOTS ? 1 : DOTS_SPEED / SPEED;
            switch (action) {
                case PRINT, DOTS -> {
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
                    wait = onLabels ? SKIP_LABEL_TICKS : SKIP_SHEET_TICKS;
                    play(Registry.SOUND_PRINTER_FEED.get(), 0.5F);
                    finishSheet();
                }
                default -> { }
            }
        }
        setChanged();
    }

    private void finishSheet() {
        keepSheet();
        if (printed.size() >= MOST_PRINTED) {
            Block.popResource(level, worldPosition.above(), takePrinted());
        }
        if (stickers.size() >= MOST_LABELS) {
            takeStickers().forEach(stack -> Block.popResource(level, worldPosition.above(), stack));
        }
    }

    private void keepSheet() {
        if (onLabels) {
            stickers.add(Sticker.takeFrom(page));
            labels--;
            updatePaper();
            return;
        }
        pictures.add(Pictures.store(level.getServer(), page.picture()));
        printed.add(page.finish());
        setSheets(sheets - 1);
    }

    /** Equal ones in one stack. */
    private List<ItemStack> takeStickers() {
        List<ItemStack> stacks = new ArrayList<>();
        for (Sticker sticker : stickers) {
            ItemStack last = stacks.isEmpty() ? ItemStack.EMPTY : stacks.getLast();
            if (!last.isEmpty() && sticker.equals(Sticker.of(last)) && last.getCount() < last.getMaxStackSize()) {
                last.grow(1);
            } else {
                ItemStack stack = Registry.LABEL_PRINTED.toStack();
                stack.set(Registry.STICKER.get(), sticker);
                stacks.add(stack);
            }
        }
        stickers.clear();
        setChanged();
        return stacks;
    }

    private ItemStack takePrinted() {
        ItemStack stack = PrintoutItem.of(printed, pictures);
        printed.clear();
        pictures.clear();
        setChanged();
        return stack;
    }

    private void setSheets(int count) {
        sheets = count;
        updatePaper();
    }

    private void updatePaper() {
        setChanged();
        page.setLabel(onLabels);
        BlockState state = getBlockState().setValue(PrinterBlock.PAPER, left() > 0);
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

    /** Takes as many as fit. From now on it prints on labels. */
    boolean addLabels(ItemStack stack, Player player) {
        int count = Math.min(stack.getCount(), MOST_LABELS - labels);
        if (onLabels && count == 0) {
            return false;
        }
        if (!onLabels) {
            throwOut();
            onLabels = true;
        }
        labels += count;
        stack.consume(count, player);
        updatePaper();
        play(Registry.SOUND_PRINTER_FEED.get(), 0.5F);
        return true;
    }

    /** Takes the labels out, so that it prints on paper again. Nothing when there is paper in it. */
    List<ItemStack> removeLabels() {
        if (!onLabels) {
            return List.of();
        }
        throwOut();
        List<ItemStack> out = takeStickers();
        if (labels > 0) {
            out.add(new ItemStack(Registry.LABEL_BLANK.get(), labels));
        }
        labels = 0;
        onLabels = false;
        updatePaper();
        play(Registry.SOUND_PRINTER_FEED.get(), 0.5F);
        return out;
    }

    boolean isOnLabels() { return onLabels; }

    /** Returns false when it is in already. */
    boolean setColourRibbon(boolean in) {
        if (colour == in) {
            return false;
        }
        colour = in;
        page.setColourRibbon(in);
        setChanged();
        return true;
    }

    private void throwOut() {
        if (page.isUsed() && left() > 0) {
            keepSheet();
        }
    }

    /** Tears off what is printed. A sheet that is not full is thrown out first. Returns nothing when there is none. */
    public ItemStack tearOff() {
        if (!onLabels) {
            throwOut();
        }
        return printed.isEmpty() ? ItemStack.EMPTY : takePrinted();
    }

    void press(Player player) {
        if (printing) {
            player.displayClientMessage(Component.translatable("message.tactcraft.printer_printing"), true);
            return;
        }
        List<ItemStack> out = tearOffAll();
        if (out.isEmpty()) {
            player.displayClientMessage(describe(), true);
        } else {
            play(Registry.SOUND_PRINTER_FEED.get(), 0.5F);
            out.forEach(player.getInventory()::placeItemBackInInventory);
        }
    }

    /** Sheets and stickers. */
    private List<ItemStack> tearOffAll() {
        throwOut();
        List<ItemStack> out = takeStickers();
        ItemStack paper = tearOff();
        if (!paper.isEmpty()) {
            out.addFirst(paper);
        }
        return out;
    }

    private Component describe() {
        String state = !mains.isPresent() ? "printer_off" : left() == 0 ? onLabels ? "printer_no_labels" : "printer_no_paper" : cable.computerPos() == null ? "printer_no_computer" : onLabels ? "printer_ready_labels" : "printer_ready";
        return Component.translatable("message.tactcraft." + state, left());
    }

    /** What falls out when the block is broken. */
    void dismantle() {
        broken = true;  // or taking the last sheet would bring the block back
        if (cable.disconnect()) {
            Block.popResource(level, worldPosition, Registry.PARALLEL_CABLE.toStack());
        }
        removeLabels().forEach(stack -> Block.popResource(level, worldPosition, stack));
        tearOffAll().forEach(stack -> Block.popResource(level, worldPosition, stack));
        if (colour) {
            Block.popResource(level, worldPosition, Registry.PRINTER_RIBBON_COLOUR.toStack());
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
        }
        tag.putIntArray("head", page.state());  // it may be in the middle of a command
        byte[] picture = page.picture();
        if (picture.length > 0) {
            tag.putByteArray("picture", Cartridges.pack(picture));
        }
        tag.putInt("labels", labels);
        tag.putBoolean("onLabels", onLabels);
        tag.putBoolean("colour", colour);
        Sticker.CODEC.listOf().encodeStart(NbtOps.INSTANCE, stickers).ifSuccess(list -> tag.put("stickers", list));
        ListTag names = new ListTag();
        pictures.forEach(name -> names.add(StringTag.valueOf(name)));
        tag.put("pictures", names);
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
            labels = tag.getInt("labels");
            onLabels = tag.getBoolean("onLabels");
            colour = tag.getBoolean("colour");
            page.setLabel(onLabels);
            page.setColourRibbon(colour);
            if (tag.contains("position")) {  // from before there were pictures
                page.load(tag.getString("page"), tag.getInt("position"));
            } else {
                byte[] picture = Cartridges.unpack(tag.getByteArray("picture"));
                String text = tag.contains("page") ? tag.getString("page") : " ".repeat(PrintedPage.LINES * PrintedPage.COLUMNS);
                page.load(text, picture == null ? new byte[0] : picture, tag.getIntArray("head"));
            }
            stickers.clear();
            Sticker.CODEC.listOf().parse(NbtOps.INSTANCE, tag.getList("stickers", Tag.TAG_COMPOUND)).ifSuccess(stickers::addAll);
            pictures.clear();
            tag.getList("pictures", Tag.TAG_STRING).forEach(name -> pictures.add(name.getAsString()));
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
