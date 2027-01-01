package tactcraft.mod.printer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import tactcraft.mod.Registry;
import tactcraft.mod.client.ClientAccess;
import tactcraft.mod.network.PrintedPicturePayload;

/** Printed sheets that hang together. Use them to read. */
public final class PrintoutItem extends Item {
    private static final int TITLE = 40;

    public PrintoutItem() { super(new Properties().stacksTo(1)); }

    /** @param pages characters are those of code page 437 */
    static ItemStack of(List<String> pages, List<String> pictures) {
        ItemStack stack = Registry.PRINTOUT.toStack();
        stack.set(Registry.PRINTED_PAGES.get(), List.copyOf(pages));
        if (pictures.stream().anyMatch(name -> !name.isEmpty())) {
            stack.set(Registry.PRINTED_PICTURES.get(), List.copyOf(pictures));
        }
        return stack;
    }

    public static List<String> pages(ItemStack stack) { return stack.getOrDefault(Registry.PRINTED_PAGES.get(), List.of()); }

    /** One name for each sheet, or nothing at all. */
    public static List<String> pictures(ItemStack stack) { return stack.getOrDefault(Registry.PRINTED_PICTURES.get(), List.of()); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide && !pages(stack).isEmpty()) {
            ClientAccess.openPrintout(pages(stack), pictures(stack));
        } else if (player instanceof ServerPlayer reader) {
            pictures(stack).stream().filter(name -> !name.isEmpty()).distinct().limit(PrinterBlockEntity.MOST_PRINTED)
                    .forEach(name -> PacketDistributor.sendToPlayer(reader, new PrintedPicturePayload(name, Pictures.load(reader.server, name))));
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
