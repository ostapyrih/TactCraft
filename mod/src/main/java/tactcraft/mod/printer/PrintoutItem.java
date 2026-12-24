package tactcraft.mod.printer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import tactcraft.mod.Registry;
import tactcraft.mod.client.ClientAccess;

/** Printed sheets that hang together. Use them to read. */
public final class PrintoutItem extends Item {
    private static final int TITLE = 40;

    public PrintoutItem() { super(new Properties().stacksTo(1)); }

    /** @param pages characters are those of code page 437 */
    static ItemStack of(List<String> pages) {
        ItemStack stack = Registry.PRINTOUT.toStack();
        stack.set(Registry.PRINTED_PAGES.get(), List.copyOf(pages));
        return stack;
    }

    public static List<String> pages(ItemStack stack) { return stack.getOrDefault(Registry.PRINTED_PAGES.get(), List.of()); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide && !pages(stack).isEmpty()) {
            ClientAccess.openPrintout(pages(stack));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        List<String> pages = pages(stack);
        pages.stream().flatMap(String::lines).map(String::strip).filter(line -> !line.isEmpty()).findFirst()
                .ifPresent(line -> lines.add(Component.literal(line.substring(0, Math.min(TITLE, line.length())))
                        .withStyle(ChatFormatting.GRAY)));
        lines.add(Component.translatable("tooltip.tactcraft.sheets", pages.size()).withStyle(ChatFormatting.DARK_GRAY));
    }
}
