package tactcraft.mod.printer;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import tactcraft.mod.Registry;
import tactcraft.mod.console.CartridgeItem;
import tactcraft.mod.pocket.PocketCartridgeItem;

/** Puts a sticker on a cartridge, over the one that was there. What the cartridge holds stays. */
public final class StickerRecipe extends CustomRecipe {
    public StickerRecipe(CraftingBookCategory category) { super(category); }

    @Override
    public boolean matches(CraftingInput input, Level level) { return !assemble(input, level.registryAccess()).isEmpty(); }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack sticker = ItemStack.EMPTY, cartridge = ItemStack.EMPTY;
        for (ItemStack stack : input.items()) {
            if (stack.is(Registry.LABEL_PRINTED.get()) && sticker.isEmpty() && Sticker.of(stack) != null) {
                sticker = stack;
            } else if ((stack.getItem() instanceof CartridgeItem || stack.getItem() instanceof PocketCartridgeItem) && cartridge.isEmpty()) {
                cartridge = stack;
            } else if (!stack.isEmpty()) {
                return ItemStack.EMPTY;
            }
        }
        if (sticker.isEmpty() || cartridge.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack made = cartridge.copyWithCount(1);
        made.set(Registry.STICKER.get(), Sticker.of(sticker));
        return made;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) { return width * height >= 2; }

    @Override
    public RecipeSerializer<?> getSerializer() { return Registry.STICKER_RECIPE.get(); }
}
