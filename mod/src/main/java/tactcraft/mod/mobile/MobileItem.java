package tactcraft.mod.mobile;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.client.ClientAccess;
import tactcraft.mod.walkie.Rechargeable;

/** A mobile telephone or a pager. {@link Mobiles} does the rest. */
public class MobileItem extends Item implements Rechargeable {
    /** Power on the air is that of the antenna; GSM sends only an eighth of the time. */
    public enum Model {
        // The nickel-cadmium batteries are about those of the Talkman, DynaTAC, Cityman, MicroTAC, Nokia 1011 and International 3200.
        BAG(false, 6, 3, 10, 2.5, 1.2), BRICK(false, 1, 1, 6, 0.5, 0.4), COMPACT(false, 1, 0, 6, 0.8, 0.35), FLIP(false, 0.6, -1, 5, 0.5, 0.25),
        CANDYBAR(true, 2, 0, 5, 0.9, 0.2), GSM_BRICK(true, 5, 1, 6, 1.8, 0.3), PAGER(null, 0, -6, 1, 0.7, 0.02);

        /** Null: understands every network. */
        final Boolean gsm;
        final double watts, gain, ampHours, standbyWatts;
        final int cells;

        Model(Boolean gsm, double watts, double gain, int cells, double ampHours, double standbyWatts) {
            this.gsm = gsm;
            this.watts = watts;
            this.gain = gain;
            this.cells = cells;
            this.ampHours = ampHours;
            this.standbyWatts = standbyWatts;
        }

        public boolean isGsm() { return gsm != null && gsm; }

        public boolean canCall() { return watts > 0; }

        double talkWatts() { return 1 + watts * 2.2 / (isGsm() ? 8 : 1); }
    }

    private final Model model;

    public MobileItem(Model model) {
        super(new Properties().stacksTo(1));
        this.model = model;
    }

    public Model model() { return model; }

    @Override
    public int cells() { return model.cells; }

    @Override
    public double ampHours() { return model.ampHours; }

    public static Memory memory(ItemStack stack) { return stack.getOrDefault(Registry.MEMORY.get(), Memory.NEW); }

    static void remember(ItemStack stack, Memory memory) { stack.set(Registry.MEMORY.get(), memory); }

    /** Whether the home register can give this item a number. */
    static boolean takesNumber(ItemStack stack) {
        return stack.is(Registry.SIM_CARD.get()) || stack.getItem() instanceof MobileItem item && !item.model.isGsm();
    }

    /** Swaps the SIM card with the one in the other hand. */
    static void swapCard(Player player, InteractionHand hand) {
        InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack stack = player.getItemInHand(hand), card = player.getItemInHand(other);
        Subscription inside = stack.get(Registry.SUBSCRIPTION.get()), next = card.is(Registry.SIM_CARD.get()) ? card.get(Registry.SUBSCRIPTION.get()) : null;
        if (card.is(Registry.SIM_CARD.get()) && next == null) {
            Cables.say(player, "sim_blank");
            return;
        }
        if (inside == null && next == null) {
            Cables.say(player, "sim_missing");
            return;
        }
        if (next == null) {
            stack.remove(Registry.SUBSCRIPTION.get());
        } else {
            stack.set(Registry.SUBSCRIPTION.get(), next);
            card.shrink(1);
        }
        if (inside != null) {
            ItemStack out = Registry.SIM_CARD.toStack();
            out.set(Registry.SUBSCRIPTION.get(), inside);
            player.getInventory().placeItemBackInInventory(out);
        }
        Cables.click(player.level(), player.blockPosition(), next == null ? 0.9F : 1.3F);
        Cables.say(player, next == null ? "sim_out" : "sim_in");
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive() && model.isGsm()) {
            if (!level.isClientSide) {
                swapCard(player, hand);
            }
        } else if (level.isClientSide) {
            ClientAccess.openMobile(hand == InteractionHand.OFF_HAND);
        }
        return InteractionResultHolder.success(stack);
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack old, ItemStack now, boolean slotChanged) {
        return slotChanged || !ItemStack.isSameItem(old, now);
    }

    static void describeNumber(ItemStack stack, List<Component> lines, String without) {
        Subscription subscription = stack.get(Registry.SUBSCRIPTION.get());
        lines.add((subscription == null ? Component.translatable(without) : Component.translatable("tooltip.tactcraft.mobile_number", subscription.number()))
                .withStyle(ChatFormatting.GRAY));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.tactcraft.mobile_" + (model.gsm == null ? "pager" : model.gsm ? "gsm" : "1g")).withStyle(ChatFormatting.GRAY));
        describeNumber(stack, lines, model.isGsm() ? "tooltip.tactcraft.mobile_no_sim" : "tooltip.tactcraft.mobile_no_number");
        lines.add(Component.translatable("tooltip.tactcraft.walkie_battery", Rechargeable.percent(stack)).withStyle(ChatFormatting.GRAY));
        if (model.isGsm()) {
            lines.add(Component.translatable("tooltip.tactcraft.mobile_sim").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    @Override
    public boolean isBarVisible(ItemStack stack) { return Rechargeable.percent(stack) < 100; }

    @Override
    public int getBarWidth(ItemStack stack) { return (int) Math.round(13 * share(stack)); }

    @Override
    public int getBarColor(ItemStack stack) { return Rechargeable.barColor(stack); }

    /** A SIM card; without a number it is blank. */
    public static final class SimCardItem extends Item {
        public SimCardItem() { super(new Properties()); }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            describeNumber(stack, lines, "tooltip.tactcraft.sim_blank");
        }
    }
}
