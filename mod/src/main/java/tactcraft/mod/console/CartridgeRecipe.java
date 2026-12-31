package tactcraft.mod.console;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import tactcraft.mod.Registry;

/** Puts a written chip into an empty cartridge, or takes it out again. The game goes along. */
public final class CartridgeRecipe extends CustomRecipe {
    public CartridgeRecipe(CraftingBookCategory category) { super(category); }

    @Override
    public boolean matches(CraftingInput input, Level level) { return !assemble(input, level.registryAccess()).isEmpty(); }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack chip = ItemStack.EMPTY, cartridge = ItemStack.EMPTY, written = ItemStack.EMPTY;
        for (ItemStack stack : input.items()) {
            if (stack.is(Registry.EPROM_WRITTEN.get()) && chip.isEmpty()) {
                chip = stack;
            } else if ((stack.is(Registry.CARTRIDGE_BLANK.get()) || stack.is(Registry.POCKET_CARTRIDGE_BLANK.get())) && cartridge.isEmpty()) {
                cartridge = stack;
            } else if ((stack.is(Registry.CARTRIDGE_WRITTEN.get()) || stack.is(Registry.POCKET_CARTRIDGE_WRITTEN.get())) && written.isEmpty()) {
                written = stack;
            } else if (!stack.isEmpty()) {
                return ItemStack.EMPTY;
            }
        }
        if (written.isEmpty() && !chip.isEmpty() && !cartridge.isEmpty() && WrittenGame.of(chip) != null) {
            boolean pocket = WrittenGame.of(chip).pocket();
            return pocket != cartridge.is(Registry.POCKET_CARTRIDGE_BLANK.get()) ? ItemStack.EMPTY  // it would not fit
                    : WrittenGame.of(chip).on((pocket ? Registry.POCKET_CARTRIDGE_WRITTEN : Registry.CARTRIDGE_WRITTEN).toStack());
        }
        return !written.isEmpty() && chip.isEmpty() && cartridge.isEmpty() && WrittenGame.of(written) != null
                ? WrittenGame.of(written).on(Registry.EPROM_WRITTEN.toStack()) : ItemStack.EMPTY;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> left = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        for (int i = 0; i < left.size(); i++) {
            if (input.getItem(i).is(Registry.CARTRIDGE_WRITTEN.get())) {
                left.set(i, Registry.CARTRIDGE_BLANK.toStack());
            } else if (input.getItem(i).is(Registry.POCKET_CARTRIDGE_WRITTEN.get())) {
                left.set(i, Registry.POCKET_CARTRIDGE_BLANK.toStack());
            }
        }
        return left;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) { return width * height >= 1; }

    @Override
    public RecipeSerializer<?> getSerializer() { return Registry.CARTRIDGE_RECIPE.get(); }
}
