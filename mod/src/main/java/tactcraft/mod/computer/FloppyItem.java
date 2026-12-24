package tactcraft.mod.computer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import tactcraft.emulator.FloppyType;

/** A 5.25" 360 KB floppy. */
public final class FloppyItem extends Item {
    private final boolean installer;

    /** @param installer whether this is the write-protected FreeDOS installer rather than a blank floppy */
    public FloppyItem(boolean installer) {
        super(new Properties().stacksTo(1));
        this.installer = installer;
    }

    public boolean isInstaller() { return installer; }

    public FloppyType type() { return FloppyType.F360K; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(installer ? "tooltip.tactcraft.floppy_protected" : "tooltip.tactcraft.floppy")
                .withStyle(ChatFormatting.GRAY));
    }
}
