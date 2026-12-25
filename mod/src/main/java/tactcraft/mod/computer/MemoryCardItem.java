package tactcraft.mod.computer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import tactcraft.emulator.DiskGeometry;

/** Memory that keeps files without a computer. For the slot of a palmtop, or the reader of a desktop computer. */
public final class MemoryCardItem extends Item {
    private final DiskGeometry geometry;

    public MemoryCardItem(DiskGeometry geometry) {
        super(new Properties().stacksTo(1));
        this.geometry = geometry;
    }

    public DiskGeometry geometry() { return geometry; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.tactcraft.memory_card").withStyle(ChatFormatting.GRAY));
    }
}
