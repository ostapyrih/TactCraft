package tactcraft.mod.computer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import tactcraft.emulator.DiskGeometry;
import tactcraft.mod.software.Firm;

/** Memory that keeps files without a computer. For the slot of a palmtop, or the reader of a desktop computer. */
public final class MemoryCardItem extends Item {
    private final DiskGeometry geometry;
    private final String image;
    private final Firm firm;
    private final String firmText;

    /** An empty one. */
    public MemoryCardItem(DiskGeometry geometry) { this(geometry, null, null, null); }

    /**
     * A write-protected card with software.
     *
     * @param image name of the disk image in the resources
     * @param firmText what the firm did: "made_by" or "distributed_by"
     */
    public MemoryCardItem(DiskGeometry geometry, String image, Firm firm, String firmText) {
        super(new Properties().stacksTo(1));
        this.geometry = geometry;
        this.image = image;
        this.firm = firm;
        this.firmText = firmText;
    }

    /** Resource with the content, or null if it can be written to. */
    public String image() { return image == null ? null : "/tactcraft/" + image + ".img"; }

    public DiskGeometry geometry() { return geometry; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        if (firm != null) {
            lines.add(Component.translatable("tooltip.tactcraft." + firmText, firm.title()).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("tooltip.tactcraft.memory_card").withStyle(ChatFormatting.GRAY));
        if (image != null) {
            lines.add(Component.translatable("tooltip.tactcraft.floppy_protected").withStyle(ChatFormatting.GRAY));
        }
    }
}
