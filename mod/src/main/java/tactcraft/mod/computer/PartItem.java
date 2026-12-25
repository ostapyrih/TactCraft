package tactcraft.mod.computer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** A component that goes inside a case. */
public final class PartItem extends Item {
    private final Connector connector;
    private final PowerUse use;
    private final double supplies;

    /** @param supplies what a power supply can give, W; 0 for other parts */
    public PartItem(Connector connector, PowerUse use, double supplies) {
        super(connector.kind == Connector.Kind.HARD_DISK || connector == Connector.UPS ? new Properties().stacksTo(1) : new Properties().stacksTo(16));
        this.connector = connector;
        this.use = use;
        this.supplies = supplies;
    }

    public Connector connector() { return connector; }

    public PowerUse use() { return use; }

    public double supplies() { return supplies; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.tactcraft.connector", Component.translatable(connector.translationKey()))
                .withStyle(ChatFormatting.GRAY));
        if (connector == Connector.UPS) {
            lines.add(Component.translatable("tooltip.tactcraft.charge", Battery.percent(stack)).withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(power().withStyle(ChatFormatting.GRAY));
        }
    }

    private MutableComponent power() {
        if (supplies > 0) {
            return Component.translatable("tooltip.tactcraft.gives", format(supplies));
        }
        String range = use.idle() == use.busy() ? format(use.idle()) : format(use.idle()) + "\u2013" + format(use.busy());
        return use.start() > use.busy()
                ? Component.translatable("tooltip.tactcraft.takes_start", range, format(use.start()))
                : Component.translatable("tooltip.tactcraft.takes", range);
    }

    private static String format(double watts) {
        return watts == Math.rint(watts) ? Long.toString((long) watts) : Double.toString(watts);
    }
}
