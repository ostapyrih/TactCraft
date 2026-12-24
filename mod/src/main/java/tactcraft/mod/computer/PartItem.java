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
    private final double watts;

    /** @param watts what the part takes from the power supply, or what a power supply can give */
    public PartItem(Connector connector, double watts) {
        super(connector == Connector.BAY_MFM ? new Properties().stacksTo(1) : new Properties().stacksTo(16));
        this.connector = connector;
        this.watts = watts;
    }

    public Connector connector() { return connector; }

    public double watts() { return watts; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.tactcraft.connector", Component.translatable(connector.translationKey()))
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(connector == Connector.PSU_XT ? "tooltip.tactcraft.gives" : "tooltip.tactcraft.takes",
                Math.round(watts)).withStyle(ChatFormatting.GRAY));
    }
}
