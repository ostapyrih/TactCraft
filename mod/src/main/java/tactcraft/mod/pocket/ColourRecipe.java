package tactcraft.mod.pocket;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import tactcraft.mod.Registry;

/** A pocket console and dyes: the cartridge stays in it, and the cells, of which the new one needs fewer, come back. */
public final class ColourRecipe extends ShapelessRecipe {
    private final ItemStack result;

    private ColourRecipe(ShapelessRecipe recipe) {
        super(recipe.getGroup(), recipe.category(), recipe.getResultItem(null), recipe.getIngredients());
        result = recipe.getResultItem(null);
    }

    private static ItemStack console(CraftingInput input) {
        return input.items().stream().filter(stack -> stack.getItem() instanceof PocketItem).findFirst().orElse(ItemStack.EMPTY);
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack made = result.copy(), before = console(input);
        made.copyFrom(before, DataComponents.CONTAINER, DataComponents.CUSTOM_NAME, Registry.DISK_ID.get());
        return made;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> left = super.getRemainingItems(input);
        ItemStack console = console(input);
        List<ItemStack> cells = console.getItem() instanceof PocketItem item ? item.cells(console) : List.of();
        int next = 0;
        for (int i = 0; i < left.size() && next < cells.size(); i++) {
            if (!input.getItem(i).isEmpty()) {
                left.set(i, cells.get(next++).copy());  // the three dyes and the console have room for all four
            }
        }
        return left;
    }

    @Override
    public RecipeSerializer<?> getSerializer() { return Registry.COLOUR_RECIPE.get(); }

    /** Written like any shapeless recipe. */
    public static final class Serializer implements RecipeSerializer<ColourRecipe> {
        @Override
        public MapCodec<ColourRecipe> codec() { return RecipeSerializer.SHAPELESS_RECIPE.codec().xmap(ColourRecipe::new, recipe -> recipe); }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ColourRecipe> streamCodec() {
            return RecipeSerializer.SHAPELESS_RECIPE.streamCodec().map(ColourRecipe::new, recipe -> recipe);
        }
    }
}
