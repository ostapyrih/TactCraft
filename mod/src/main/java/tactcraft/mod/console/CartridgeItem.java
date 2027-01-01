package tactcraft.mod.console;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import tactcraft.mod.Registry;
import tactcraft.mod.printer.StickerItem;
import tactcraft.mod.software.Firm;

/** A cartridge for the 8-bit console. */
public final class CartridgeItem extends Item {
    /** Not a game, but memory for one. */
    public static final String DEV = "dev";

    private final String game;

    /** @param game of the mod, or null for one with a file of the owner of the server */
    public CartridgeItem(String game) {
        super(new Properties().stacksTo(1));
        this.game = game;
    }

    /** Null when nothing is on it. */
    String contents(ItemStack stack) {
        if (DEV.equals(game)) {
            java.util.UUID id = stack.get(Registry.DISK_ID.get());
            return id == null ? null : Cartridges.WRITTEN + id;
        }
        if (stack.has(Registry.GAME.get())) {
            return Cartridges.WRITTEN + WrittenGame.of(stack).id();
        }
        String file = stack.get(Registry.CARTRIDGE_FILE.get());
        return game != null ? game : file == null ? null : Cartridges.FILE + file;
    }

    boolean isDev() { return DEV.equals(game); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        StickerItem.title(stack, lines);
        if (DEV.equals(game)) {
            lines.add(Component.translatable("tooltip.tactcraft.cartridge_dev").withStyle(ChatFormatting.GRAY));
        } else if (stack.has(Registry.GAME.get())) {
            lines.add(Component.literal(WrittenGame.of(stack).title()).withStyle(ChatFormatting.GRAY));
        } else if (game != null) {
            lines.add(Component.translatable("tooltip.tactcraft.made_by", Firm.PIXELON.title()).withStyle(ChatFormatting.GRAY));
        } else if (stack.has(Registry.CARTRIDGE_FILE.get())) {
            lines.add(Component.literal(stack.get(Registry.CARTRIDGE_FILE.get())).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("tooltip.tactcraft.cartridge").withStyle(ChatFormatting.GRAY));
    }
}
