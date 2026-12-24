package tactcraft.mod.computer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** A component that goes inside a case. */
public final class PartItem extends Item {
    private final Connector connector;

    public PartItem(Connector connector) {
        super(connector == Connector.BAY_MFM ? new Properties().stacksTo(1) : new Properties().stacksTo(16));
        this.connector = connector;
    }

    public Connector connector() { return connector; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.tactcraft.connector", Component.translatable(connector.translationKey()))
                .withStyle(ChatFormatting.GRAY));
    }
}
