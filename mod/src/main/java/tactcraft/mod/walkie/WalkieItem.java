package tactcraft.mod.walkie;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import tactcraft.mod.Registry;
import tactcraft.mod.client.ClientAccess;

/** A walkie-talkie. Holding the use key talks, sneaking and using opens its settings. {@link Walkies} does the rest. */
public final class WalkieItem extends Item {
    /** Six nickel-cadmium cells and more, Wh. */
    static final double CAPACITY = 7;
    private static final int LONGEST = 72_000;

    private final Band band;

    public WalkieItem(Band band) {
        super(new Properties().stacksTo(1));
        this.band = band;
    }

    public Band band() { return band; }

    public WalkieSettings settings(ItemStack stack) {
        WalkieSettings settings = stack.get(Registry.WALKIE.get());
        return settings == null ? WalkieSettings.usual(band) : settings.within(band);
    }

    public static double charge(ItemStack stack) {
        return Math.clamp(stack.getOrDefault(Registry.UPS_CHARGE.get(), CAPACITY), 0, CAPACITY);
    }

    static void setCharge(ItemStack stack, double wattHours) {
        stack.set(Registry.UPS_CHARGE.get(), Math.clamp(wattHours, 0, CAPACITY));
    }

    public static int percent(ItemStack stack) { return (int) Math.ceil(100 * charge(stack) / CAPACITY); }

    public String frequency(ItemStack stack) { return frequency(band, settings(stack)); }

    public static String frequency(Band band, WalkieSettings settings) {
        String mhz = String.format(Locale.ROOT, "%.3f MHz", band.mhz(settings.channel()));
        return band == Band.CB ? "CH " + (settings.channel() + 1) + "  " + mhz : settings.shift() ? mhz + " R" : mhz;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive()) {
            if (level.isClientSide) {
                ClientAccess.openWalkie(hand == InteractionHand.OFF_HAND);
            }
            return InteractionResultHolder.success(stack);
        }
        if (!settings(stack).on() || charge(stack) <= 0) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable(
                        settings(stack).on() ? "message.tactcraft.walkie_empty" : "message.tactcraft.walkie_off"), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) { return LONGEST; }

    /** The battery drains while the set is held; that should not look like taking another one. */
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack old, ItemStack now, boolean slotChanged) {
        return slotChanged || !ItemStack.isSameItem(old, now);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal(frequency(stack)).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.tactcraft.walkie_battery", percent(stack)).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.tactcraft.walkie_use").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) { return percent(stack) < 100; }

    @Override
    public int getBarWidth(ItemStack stack) { return (int) Math.round(13 * charge(stack) / CAPACITY); }

    @Override
    public int getBarColor(ItemStack stack) { return charge(stack) > CAPACITY / 5 ? 0x5DB85D : 0xE84C3C; }
}
