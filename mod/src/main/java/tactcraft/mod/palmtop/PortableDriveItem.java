package tactcraft.mod.palmtop;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import tactcraft.mod.Registry;

/** A floppy drive for the road. It runs on four AA cells of VoltCraft; they and the floppy stay with the item. */
public class PortableDriveItem extends BlockItem {
    /** While the floppy turns. */
    public static final double BUSY_WATTS = 2.5;

    public PortableDriveItem() { super(Registry.PORTABLE_DRIVE.get(), new Properties().stacksTo(1)); }

    // Without VoltCraft there are no cells and it just runs.

    public boolean hasCells() { return false; }

    public boolean hasPower(ItemStack stack) { return true; }

    /** Of the weakest cell. */
    public int percent(ItemStack stack) { return 100; }

    /** @param ticks during which it took them */
    public void drain(ItemStack stack, double watts, int ticks) { }

    protected void openCells(Player player, InteractionHand hand) { }

    /** In the air it opens the lid of the cells; on a block it is placed. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!hasCells()) {
            return InteractionResultHolder.pass(stack);
        }
        if (!level.isClientSide) {
            openCells(player, hand);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.tactcraft.portable_drive").withStyle(ChatFormatting.GRAY));
        if (stack.has(DataComponents.CONTAINER)) {
            lines.add(Component.translatable("tooltip.tactcraft.with_floppy").withStyle(ChatFormatting.GRAY));
        }
        if (hasCells()) {
            lines.add((percent(stack) > 0 ? Component.translatable("tooltip.tactcraft.walkie_battery", percent(stack))
                    : Component.translatable("tooltip.tactcraft.no_cells")).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("tooltip.tactcraft.change_cells").withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    public boolean isBarVisible(ItemStack stack) { return percent(stack) > 0 && percent(stack) < 100; }

    @Override
    public int getBarWidth(ItemStack stack) { return (int) Math.round(0.13 * percent(stack)); }

    @Override
    public int getBarColor(ItemStack stack) { return percent(stack) > 20 ? 0x5DB85D : 0xE84C3C; }
}
