package tactcraft.mod.computer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import tactcraft.emulator.FloppyType;
import tactcraft.mod.software.Firm;

/** A floppy. Software comes on those of 360 KB. */
public final class FloppyItem extends Item {
    private final FloppyType type;
    private final String image;
    private final Firm firm;
    private final String role;

    /** A blank floppy. */
    public FloppyItem(FloppyType type) { this(type, null, null, null); }

    /**
     * A write-protected floppy with software.
     *
     * @param image name of the disk image in the resources
     * @param role what the firm did: "made_by" or, with other people's software, "distributed_by"
     */
    public FloppyItem(String image, Firm firm, String role) { this(FloppyType.F360K, image, firm, role); }

    private FloppyItem(FloppyType type, String image, Firm firm, String role) {
        super(new Properties().stacksTo(1));
        this.type = type;
        this.image = image;
        this.firm = firm;
        this.role = role;
    }

    /** Resource with the content, or null if it is blank and can be written to. */
    String image() { return image == null ? null : "/tactcraft/" + image + ".img"; }

    public FloppyType type() { return type; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        if (firm != null) {
            lines.add(Component.translatable("tooltip.tactcraft." + role, firm.title()).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable(image != null ? "tooltip.tactcraft.floppy_protected" : "tooltip.tactcraft." + (type == FloppyType.F360K ? "floppy" : "floppy_" + type.name().substring(1).toLowerCase(java.util.Locale.ROOT)))
                .withStyle(ChatFormatting.GRAY));
    }
}
