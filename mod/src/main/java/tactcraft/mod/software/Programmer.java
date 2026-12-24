package tactcraft.mod.software;

import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import net.neoforged.neoforge.event.village.WandererTradesEvent;
import tactcraft.mod.Registry;

/** The villager who sells software. Each one stands for a firm, which is drawn anew until somebody trades with them. */
public final class Programmer {
    private static final String FIRM = "tactcraft:firm";
    private static final int USES = 12;

    private Programmer() { }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Programmer::trades);
        NeoForge.EVENT_BUS.addListener((WandererTradesEvent event) ->
                event.getGenericTrades().add((trader, random) -> sale(Registry.FLOPPY_FREEDOS.toStack(), 8, 1)));
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract event) -> {
            if (!event.getLevel().isClientSide && event.getTarget() instanceof Villager villager) {
                update(villager);
            }
        });
    }

    /** What all programmers trade, two for each level. Software is added by {@link #update}. */
    private static void trades(VillagerTradesEvent event) {
        if (event.getType() != Registry.PROGRAMMER.get()) {
            return;
        }
        var trades = event.getTrades();
        trades.get(1).add((trader, random) -> {
            trader.getPersistentData().remove(FIRM);  // a new job
            return new VillagerTrades.EmeraldForItems(Items.PAPER, 24, 16, 2).getOffer(trader, random);
        });
        trades.get(1).add((trader, random) -> sale(Registry.FLOPPY_BLANK.toStack(), 1, 1));
        trades.get(2).add(new VillagerTrades.EmeraldForItems(Items.REDSTONE, 12, USES, 10));
        trades.get(3).add(new VillagerTrades.EmeraldForItems(Items.COPPER_INGOT, 10, USES, 20));
        trades.get(4).add(new VillagerTrades.EmeraldForItems(Items.QUARTZ, 12, USES, 30));
        trades.get(5).add(new VillagerTrades.EmeraldForItems(Items.DIAMOND, 1, USES, 30));
    }

    private static MerchantOffer sale(ItemStack stack, int emeralds, int level) {
        return new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), stack, USES, level * 5, 0.05F);
    }

    /** Adds the software that a programmer should have but does not offer yet, also after an update of the mod. */
    public static void update(Villager villager) {
        if (villager.getVillagerData().getProfession() != Registry.PROGRAMMER.get() || villager.isBaby()) {
            return;
        }
        MerchantOffers offers = villager.getOffers();
        Firm firm = firm(villager);
        for (Product product : Product.ALL) {
            boolean offered = offers.stream().anyMatch(offer -> offer.getResult().is(product.item().get()));
            if (!offered && product.level() <= villager.getVillagerData().getLevel()
                    && (product.firm() == null || product.firm() == firm)) {
                offers.add(sale(new ItemStack(product.item().get()), product.emeralds(), product.level()));
            }
        }
    }

    /** The firm of a programmer. */
    public static Firm firm(Villager villager) {
        CompoundTag data = villager.getPersistentData();
        Firm firm = Firm.byId(data.getString(FIRM));
        if (firm == null) {
            List<Firm> firms = Product.firms();
            // One who was cured has forgotten the firm, but not the goods.
            Optional<Firm> known = Product.ALL.stream().filter(product -> product.firm() != null && villager.getOffers().stream()
                    .anyMatch(offer -> offer.getResult().is(product.item().get()))).map(Product::firm).findFirst();
            firm = known.orElseGet(() -> firms.get(villager.getRandom().nextInt(firms.size())));
            data.putString(FIRM, firm.id());
        }
        return firm;
    }
}
