package tactcraft.mod.test;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.software.Product;
import tactcraft.mod.software.Programmer;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class SoftwareTests {
    private static long count(Villager villager, Predicate<MerchantOffer> what) {
        return villager.getOffers().stream().filter(what).count();
    }

    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void villagerBecomesAProgrammer(GameTestHelper test) {
        test.setBlock(new BlockPos(1, 1, 1), Registry.SOFTWARE_COUNTER.get());
        test.setDayTime(3000);
        Villager villager = test.spawn(EntityType.VILLAGER, new BlockPos(3, 1, 3));
        test.succeedWhen(() -> test.assertTrue(villager.getVillagerData().getProfession() == Registry.PROGRAMMER.get(),
                "no job yet"));
    }

    @GameTest(template = "empty")
    public static void programmerSellsSoftware(GameTestHelper test) {
        Villager villager = test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(3, 1, 3));
        villager.setVillagerData(villager.getVillagerData().setProfession(Registry.PROGRAMMER.get()));
        Programmer.update(villager);
        Programmer.update(villager);
        test.assertTrue(count(villager, o -> o.getResult().is(Registry.FLOPPY_FREEDOS.get())) == 1, "FreeDOS, once");
        test.assertTrue(count(villager, o -> o.getResult().is(Registry.FLOPPY_BLANK.get())) == 1, "blank floppies");
        test.assertTrue(count(villager, o -> o.getBaseCostA().is(Items.PAPER)) == 1, "buys paper");
        var firm = Programmer.firm(villager);
        test.assertTrue(villager.getPersistentData().getString("tactcraft:firm").equals(firm.id()), "the firm is not saved");

        // As if FreeDOS had come with an update of the mod.
        villager.getOffers().removeIf(o -> o.getResult().is(Registry.FLOPPY_FREEDOS.get()));
        villager.setVillagerData(villager.getVillagerData().setLevel(5));
        Programmer.update(villager);
        for (Product product : Product.ALL) {
            boolean mine = product.firm() == null || product.firm() == firm;
            test.assertTrue(count(villager, o -> o.getResult().is(product.item().get())) == (mine ? 1 : 0), "wrong goods");
        }
        for (Product product : Product.ALL) {  // the floppy has what it promises
            if (!(product.item().get() instanceof tactcraft.mod.computer.FloppyItem floppy)) {
                continue;  // cartridges have their own tests
            }
            try (var image = Registry.class.getResourceAsStream(floppy.image())) {
                test.assertTrue(image != null && image.readAllBytes().length == floppy.type().geometry().totalBytes(), floppy + ": wrong image");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        var old = net.minecraft.world.item.ItemStack.parseOptional(test.getLevel().registryAccess(), oldVikna());
        test.assertTrue(old.is(Registry.FLOPPY_OTAMAN.get()), "the old Vikna for an XT became " + old);

        Villager farmer = test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(1, 1, 3));
        farmer.setVillagerData(farmer.getVillagerData().setProfession(VillagerProfession.FARMER));
        Programmer.update(farmer);
        test.assertTrue(count(farmer, o -> o.getResult().is(Registry.FLOPPY_FREEDOS.get())) == 0, "farmers know no DOS");
        test.assertTrue(BuiltInRegistries.VILLAGER_PROFESSION.containsKey(TactCraft.id("programmer")), "registered");
        test.succeed();
    }

    private static net.minecraft.nbt.CompoundTag oldVikna() {
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("id", "tactcraft:floppy_360k_vikna");
        tag.putInt("count", 1);
        return tag;
    }

    @GameTest(template = "empty")
    public static void softwareHasNoRecipe(GameTestHelper test) {
        var recipes = test.getLevel().getRecipeManager();
        test.assertTrue(recipes.byKey(TactCraft.id("floppy_360k_freedos")).isEmpty(), "only sold");
        test.assertTrue(recipes.byKey(TactCraft.id("floppy_360k_blank")).isPresent()
                && recipes.byKey(TactCraft.id("software_counter")).isPresent(), "still crafted");
        test.succeed();
    }
}
