package tactcraft.mod.pocket;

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
import tactcraft.mod.Registry;
import tactcraft.mod.console.Cartridges;
import tactcraft.mod.console.WrittenGame;
import tactcraft.mod.printer.StickerItem;
import tactcraft.mod.software.Firm;

/** A small cartridge. Using it puts it into the pocket console that the player has. */
public final class PocketCartridgeItem extends Item {
    private final String game;

    /** @param game of the mod, or null for one with the game of a player or a file of the owner of the server */
    public PocketCartridgeItem(String game) {
        super(new Properties().stacksTo(1));
        this.game = game;
    }

    /** Null when nothing is on it. */
    String contents(ItemStack stack) {
        if (stack.has(Registry.GAME.get())) {
            return Cartridges.WRITTEN + WrittenGame.of(stack).id();
        }
        String file = stack.get(Registry.CARTRIDGE_FILE.get());
        return game != null ? game : file == null ? null : Cartridges.FILE + file;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server) {
            Pockets.insert(server, hand);
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        StickerItem.title(stack, lines);
        if (stack.has(Registry.GAME.get())) {
            lines.add(Component.literal(WrittenGame.of(stack).title()).withStyle(ChatFormatting.GRAY));
        } else if (game != null) {
            lines.add(Component.translatable("tooltip.tactcraft.made_by", Firm.PIXELON.title()).withStyle(ChatFormatting.GRAY));
        } else if (stack.has(Registry.CARTRIDGE_FILE.get())) {
            lines.add(Component.literal(stack.get(Registry.CARTRIDGE_FILE.get())).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("tooltip.tactcraft.pocket_cartridge").withStyle(ChatFormatting.GRAY));
    }
}
