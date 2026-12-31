package tactcraft.mod.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import tactcraft.mod.TactCraft;

/** All items of the mod, and what the recipes need, each 64 pixels wide with 16 around it, because some models stand out of their slot. tools/wiki.py cuts it into pictures for the wiki. */
final class IconSheet extends Screen {
    private static final int COLUMNS = 20, STEP = 24, MARGIN = 4;
    private static final List<String> OTHERS = List.of("iron_ingot", "iron_nugget", "copper_ingot", "gold_nugget", "gold_ingot", "redstone", "quartz",
            "diamond", "glowstone_dust", "glass_pane", "redstone_block", "iron_block", "copper_block", "comparator", "note_block", "piston",
            "stone_button", "paper", "book", "dried_kelp", "sugar", "stick", "brick", "oak_log", "oak_planks", "emerald",
            "black_dye", "blue_dye", "green_dye", "lime_dye", "gray_dye", "white_dye", "red_dye",
            "amethyst_shard", "string", "chest", "leather", "lightning_rod", "red_stained_glass_pane",
            "yellow_dye", "purple_dye", "cyan_dye", "slime_ball", "iron_bars", "ender_pearl", "ender_eye");

    private final int background;
    private final List<ResourceLocation> items = new ArrayList<>();

    /** Taken once on black and once on white, the two show what is transparent. */
    IconSheet(int background, Path names) throws IOException {
        super(Component.empty());
        this.background = background;
        BuiltInRegistries.ITEM.keySet().stream().filter(id -> id.getNamespace().equals(TactCraft.ID)).sorted().forEach(items::add);
        OTHERS.forEach(name -> items.add(ResourceLocation.withDefaultNamespace(name)));
        Files.write(names, (Iterable<String>) Stream.concat(Stream.of("" + COLUMNS), items.stream().map(ResourceLocation::getPath))::iterator);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) { graphics.fill(0, 0, width, height, background); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.render(graphics, mouseX, mouseY, partial);
        float scale = 4F / (float) minecraft.getWindow().getGuiScale();
        graphics.pose().pushPose();
        graphics.pose().scale(scale, scale, scale);
        for (int i = 0; i < items.size(); i++) {
            graphics.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(items.get(i))), i % COLUMNS * STEP + MARGIN,
                    i / COLUMNS * STEP + MARGIN);
        }
        graphics.pose().popPose();
    }
}
