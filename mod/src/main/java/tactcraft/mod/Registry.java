package tactcraft.mod;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import tactcraft.emulator.VideoCard;
import tactcraft.mod.block.KeyboardBlock;
import tactcraft.mod.block.MonitorBlock;
import tactcraft.mod.block.MonitorBlockEntity;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.CaseMenu;
import tactcraft.mod.computer.Connector;
import tactcraft.mod.computer.FloppyItem;
import tactcraft.mod.computer.PartItem;

/** Everything the mod adds to the game's registries. */
public final class Registry {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(TactCraft.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(TactCraft.ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, TactCraft.ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, TactCraft.ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, TactCraft.ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, TactCraft.ID);

    /** Names the image file that belongs to a disk item. Absent until the disk is first used. */
    public static final Supplier<DataComponentType<UUID>> DISK_ID = COMPONENTS.registerComponentType("disk_id",
            b -> b.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));

    public static final DeferredBlock<PcCaseBlock> PC_CASE_XT = block("pc_case_xt",
            () -> new PcCaseBlock(plastic().dynamicShape()));
    public static final DeferredBlock<MonitorBlock> MONITOR_MONO =
            block("monitor_mono", () -> new MonitorBlock(plastic(), VideoCard.MDA));
    public static final DeferredBlock<MonitorBlock> MONITOR_COLOR =
            block("monitor_color", () -> new MonitorBlock(plastic(), VideoCard.CGA));
    public static final DeferredBlock<KeyboardBlock> KEYBOARD_XT = block("keyboard_xt",
            () -> new KeyboardBlock(plastic()));

    // Watts are typical for parts of 1983. Two floppy drives just fit a 63 W supply; a hard disk needs 130 W.
    public static final DeferredItem<PartItem> MOTHERBOARD_XT = part("motherboard_xt", Connector.BOARD_XT, 15);
    public static final DeferredItem<PartItem> CPU_8086 = part("cpu_8086", Connector.CPU_DIP40, 2);
    public static final DeferredItem<PartItem> BIOS_CHIP = part("bios_chip", Connector.BIOS_DIP28, 1);
    public static final DeferredItem<PartItem> RAM_64K = part("ram_64k", Connector.RAM_DIP, 2);
    public static final DeferredItem<PartItem> RAM_256K = part("ram_256k", Connector.RAM_DIP, 3);
    public static final DeferredItem<PartItem> CARD_MDA = part("card_mda", Connector.ISA_8, 6);
    public static final DeferredItem<PartItem> CARD_CGA = part("card_cga", Connector.ISA_8, 6);
    public static final DeferredItem<PartItem> CARD_FLOPPY_XT = part("card_floppy_xt", Connector.ISA_8, 5);
    public static final DeferredItem<PartItem> CARD_MFM_XT = part("card_mfm_xt", Connector.ISA_8, 9);
    public static final DeferredItem<PartItem> FLOPPY_DRIVE_360K = part("floppy_drive_360k", Connector.BAY_FLOPPY_525, 12);
    public static final DeferredItem<PartItem> HARD_DRIVE_20MB = part("hard_drive_mfm_20mb", Connector.BAY_MFM, 15);
    public static final DeferredItem<PartItem> PSU_XT_63W = part("psu_xt_63w", Connector.PSU_XT, 63);
    public static final DeferredItem<PartItem> PSU_XT_130W = part("psu_xt_130w", Connector.PSU_XT, 130);
    public static final DeferredItem<FloppyItem> FLOPPY_BLANK =
            ITEMS.register("floppy_360k_blank", () -> new FloppyItem(false));
    public static final DeferredItem<FloppyItem> FLOPPY_FREEDOS =
            ITEMS.register("floppy_360k_freedos", () -> new FloppyItem(true));
    public static final DeferredItem<Item> SCREWDRIVER =
            ITEMS.registerSimpleItem("screwdriver", new Item.Properties().stacksTo(1));

    public static final Supplier<BlockEntityType<PcCaseBlockEntity>> PC_CASE_ENTITY = BLOCK_ENTITIES.register(
            "pc_case", () -> BlockEntityType.Builder.of(PcCaseBlockEntity::new, PC_CASE_XT.get()).build(null));
    public static final Supplier<BlockEntityType<MonitorBlockEntity>> MONITOR_ENTITY = BLOCK_ENTITIES.register(
            "monitor", () -> BlockEntityType.Builder.of(MonitorBlockEntity::new, MONITOR_MONO.get(), MONITOR_COLOR.get())
                    .build(null));

    public static final Supplier<MenuType<CaseMenu>> CASE_MENU =
            MENUS.register("pc_case", () -> IMenuTypeExtension.create(CaseMenu::new));

    static {
        TABS.register("main", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.tactcraft"))
                .icon(() -> MONITOR_MONO.asItem().getDefaultInstance())
                .displayItems((parameters, output) -> ITEMS.getEntries().forEach(item -> output.accept(item.get())))
                .build());
    }

    private Registry() { }

    static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        MENUS.register(bus);
        TABS.register(bus);
    }

    private static BlockBehaviour.Properties plastic() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(1.0F).sound(SoundType.METAL).noOcclusion();
    }

    private static <B extends Block> DeferredBlock<B> block(String name, Supplier<B> factory) {
        DeferredBlock<B> block = BLOCKS.register(name, factory);
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    private static DeferredItem<PartItem> part(String name, Connector connector, double watts) {
        return ITEMS.register(name, () -> new PartItem(connector, watts));
    }
}
