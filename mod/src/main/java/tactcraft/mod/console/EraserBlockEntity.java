package tactcraft.mod.console;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.power.MainsPower;

/** Ultraviolet light on chips until nothing is on them any more. */
public final class EraserBlockEntity extends BlockEntity implements MainsPower.Appliance {
    /** A tray. */
    static final int MOST = 16;
    /** Twenty minutes, on the clock of the game. */
    static final int TICKS = 400;
    private static final double WATTS = 12;

    private final MainsPower mains = MainsPower.of(this, () -> isLit() ? WATTS : 0, new MainsPower.Inlet(8, 1.7, 14));
    private ItemStack chips = ItemStack.EMPTY;
    private int left;

    public EraserBlockEntity(BlockPos pos, BlockState state) { super(Registry.ERASER_ENTITY.get(), pos, state); }

    @Override
    public MainsPower mains() { return mains; }

    private boolean isLit() { return getBlockState().getValue(EraserBlock.LOOK) == EraserBlock.Look.ON; }

    private void show(EraserBlock.Look look) {
        if (getBlockState().getValue(EraserBlock.LOOK) != look) {
            level.setBlock(worldPosition, getBlockState().setValue(EraserBlock.LOOK, look), Block.UPDATE_CLIENTS);
        }
        setChanged();
    }

    void serverTick() {
        if (left == 0) {
            return;
        }
        show(mains.isPresent() ? EraserBlock.Look.ON : EraserBlock.Look.CLOSED);
        if (mains.isPresent() && --left == 0) {
            chips = Registry.EPROM_BLANK.toStack(chips.getCount());
            show(EraserBlock.Look.OPEN);
            Cables.click(level, worldPosition, 1.3F);
        }
    }

    void insert(Player player, ItemStack stack) {
        if (left > 0 || chips.is(Registry.EPROM_BLANK.get()) || chips.getCount() >= MOST) {
            Cables.say(player, left > 0 ? "eraser_works" : "eraser_full");
            return;
        }
        int count = Math.min(stack.getCount(), MOST - chips.getCount());
        if (chips.isEmpty()) {
            chips = stack.copyWithCount(count);
        } else if (ItemStack.isSameItemSameComponents(chips, stack)) {
            chips.grow(count);
        } else {
            Cables.say(player, "eraser_other");
            return;
        }
        stack.consume(count, player);
        Cables.click(level, worldPosition, 1.1F);
        show(EraserBlock.Look.OPEN);
        Cables.say(player, "eraser_start");
    }

    /** With an empty hand: closes the lid, opens it early, or takes the chips. */
    void use(Player player) {
        if (left > 0) {
            left = 0;
            show(EraserBlock.Look.OPEN);
            Cables.say(player, "eraser_stopped");
        } else if (chips.is(Registry.EPROM_WRITTEN.get()) && !player.isShiftKeyDown()) {
            left = TICKS;
            Cables.click(level, worldPosition, 0.8F);
            if (mains.isPresent()) {
                player.displayClientMessage(Component.translatable("message.tactcraft.eraser_on", TICKS / 20), true);
            } else {
                Cables.say(player, "eraser_off");
            }
        } else if (!chips.isEmpty()) {
            player.getInventory().placeItemBackInInventory(chips);
            chips = ItemStack.EMPTY;
            show(EraserBlock.Look.OPEN);
        } else {
            Cables.say(player, "eraser_empty");
        }
    }

    void dismantle() { Block.popResource(level, worldPosition, chips); }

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
        mains.save(tag);
        tag.putInt("left", left);
        if (!chips.isEmpty()) {
            tag.put("chips", chips.save(registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mains.load(tag);
        left = tag.getInt("left");
        chips = ItemStack.parseOptional(registries, tag.getCompound("chips"));
    }
}
