package tactcraft.mod.pocket;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;

/** The pocket console, also the one with colours. Its cartridge and the AA cells of VoltCraft, four or two, stay with the item. {@link Pockets} does the rest. */
public class PocketItem extends Item {
    public static final double WATTS = 0.7, COLOUR_WATTS = 0.4;

    private final boolean coloured;

    public PocketItem(boolean coloured) {
        super(new Properties().stacksTo(1));
        this.coloured = coloured;
    }

    public boolean isColoured() { return coloured; }

    public double watts() { return coloured ? COLOUR_WATTS : WATTS; }

    // Without VoltCraft there are no cells and it just runs.

    public boolean hasCells() { return false; }

    public boolean hasPower(ItemStack stack) { return true; }

    /** Of the weakest cell. */
    public int percent(ItemStack stack) { return 100; }

    /** @param ticks during which it took them */
    public void drain(ItemStack stack, double watts, int ticks) { }

    /** What is in it. */
    public List<ItemStack> cells(ItemStack stack) { return List.of(); }

    protected void openCells(Player player, InteractionHand hand) { }

    public static ItemStack cartridge(ItemStack stack) { return stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne(); }

    static void setCartridge(ItemStack stack, ItemStack cartridge) {
        if (cartridge.isEmpty()) {
            stack.remove(DataComponents.CONTAINER);
        } else {
            stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(cartridge)));
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server) {
            if (player.isSecondaryUseActive() && hasCells()) {
                openCells(player, hand);
            } else {
                Pockets.open(server, stack);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** The cells drain while it is held; that should not look like taking another one. */
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack old, ItemStack now, boolean slotChanged) { return slotChanged || !ItemStack.isSameItem(old, now); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        ItemStack cartridge = cartridge(stack);
        lines.add((cartridge.isEmpty() ? Component.translatable("tooltip.tactcraft.pocket_empty") : cartridge.getHoverName().copy()).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.tactcraft.pocket").withStyle(ChatFormatting.DARK_GRAY));
        if (coloured) {
            lines.add(Component.translatable("tooltip.tactcraft.pocket_color").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (hasCells()) {
            lines.add((percent(stack) > 0 ? Component.translatable("tooltip.tactcraft.walkie_battery", percent(stack))
                    : Component.translatable("tooltip.tactcraft.no_cells")).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable(coloured ? "tooltip.tactcraft.pocket_color_cells" : "tooltip.tactcraft.pocket_cells").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    @Override
    public boolean isBarVisible(ItemStack stack) { return percent(stack) > 0 && percent(stack) < 100; }

    @Override
    public int getBarWidth(ItemStack stack) { return (int) Math.round(0.13 * percent(stack)); }

    @Override
    public int getBarColor(ItemStack stack) { return percent(stack) > 20 ? 0x5DB85D : 0xE84C3C; }
}
