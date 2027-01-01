package tactcraft.mod;

import tactcraft.mod.console.CartridgeItem;
import tactcraft.mod.console.ConsoleBlock;
import tactcraft.mod.console.ConsoleBlockEntity;
import tactcraft.mod.archive.ArchiveBlock;
import tactcraft.mod.archive.ArchiveBlockEntity;
import tactcraft.mod.block.ServerRackBlockEntity;
import tactcraft.mod.block.ServerRackBlock;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.BlockPos;
import com.google.common.collect.ImmutableSet;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import com.mojang.serialization.Codec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import tactcraft.emulator.DiskGeometry;
import tactcraft.emulator.FloppyType;
import tactcraft.emulator.VideoCard;
import tactcraft.mod.block.AntennaBlock;
import tactcraft.mod.block.KeyboardBlock;
import tactcraft.mod.block.KeyboardBlockEntity;
import tactcraft.mod.block.KvmBlock;
import tactcraft.mod.block.KvmBlockEntity;
import tactcraft.mod.block.MastBlock;
import tactcraft.mod.block.MonitorBlock;
import tactcraft.mod.block.MonitorBlockEntity;
import tactcraft.mod.block.MouseBlock;
import tactcraft.mod.block.MouseBlockEntity;
import tactcraft.mod.block.SerialMouseBlockEntity;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.RadioModemBlock;
import tactcraft.mod.block.RadioModemBlockEntity;
import tactcraft.mod.block.SoftwareCounterBlock;
import tactcraft.mod.block.TerminalBlock;
import tactcraft.mod.block.TerminalBlockEntity;
import tactcraft.mod.computer.CaseMenu;
import tactcraft.mod.computer.CaseType;
import tactcraft.mod.computer.Connector;
import tactcraft.mod.computer.FloppyItem;
import tactcraft.mod.computer.MemoryCardItem;
import tactcraft.mod.computer.PartItem;
import tactcraft.mod.mobile.DishBlock;
import tactcraft.mod.mobile.DishBlockEntity;
import tactcraft.mod.mobile.MastLightBlock;
import tactcraft.mod.mobile.Memory;
import tactcraft.mod.mobile.MobileItem;
import tactcraft.mod.mobile.RackBlock;
import tactcraft.mod.mobile.RegisterBlockEntity;
import tactcraft.mod.mobile.Subscription;
import tactcraft.mod.mobile.SwitchBlockEntity;
import tactcraft.mod.mobile.TowerBlock;
import tactcraft.mod.mobile.TowerBlockEntity;
import tactcraft.mod.computer.PowerUse;
import tactcraft.mod.palmtop.PalmtopBlock;
import tactcraft.mod.palmtop.PalmtopBlockEntity;
import tactcraft.mod.palmtop.PalmtopItem;
import tactcraft.mod.palmtop.PortableDriveBlock;
import tactcraft.mod.palmtop.PortableDriveBlockEntity;
import tactcraft.mod.palmtop.PortableDriveItem;
import tactcraft.mod.power.BatteryCabinetBlock;
import tactcraft.mod.power.BatteryCabinetBlockEntity;
import tactcraft.mod.pocket.LinkCableItem;
import tactcraft.mod.pocket.PocketCartridgeItem;
import tactcraft.mod.pocket.PocketItem;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.printer.PrinterBlock;
import tactcraft.mod.printer.PrinterBlockEntity;
import tactcraft.mod.printer.PrintoutItem;
import tactcraft.mod.software.CraftableSoftware;
import tactcraft.mod.software.Firm;
import tactcraft.mod.sound.SpeakersBlock;
import tactcraft.mod.sound.SpeakersBlockEntity;
import tactcraft.mod.telephone.ExchangeBatteryItem;
import tactcraft.mod.radio.AnalyzerBlock;
import tactcraft.mod.radio.AnalyzerBlockEntity;
import tactcraft.mod.radio.BaseStationBlock;
import tactcraft.mod.radio.BaseStationBlockEntity;
import tactcraft.mod.radio.JammerBlockEntity;
import tactcraft.mod.radio.RepeaterBlockEntity;
import tactcraft.mod.radio.SwitchedRadioBlock;
import tactcraft.mod.telephone.ExchangeBlock;
import tactcraft.mod.tv.TvBlock;
import tactcraft.mod.tv.TvBlockEntity;
import tactcraft.mod.tv.TvRemoteItem;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.ChargerBlock;
import tactcraft.mod.walkie.ChargerBlockEntity;
import tactcraft.mod.walkie.WalkieItem;
import tactcraft.mod.walkie.WalkieSettings;
import tactcraft.mod.telephone.ExchangeBlockEntity;
import tactcraft.mod.telephone.PhoneBlock;
import tactcraft.mod.telephone.PhoneBlockEntity;
import tactcraft.mod.ethernet.HubBlock;
import tactcraft.mod.ethernet.HubBlockEntity;
import tactcraft.mod.telephone.PhoneModemBlock;
import tactcraft.mod.telephone.PhoneModemBlockEntity;
import tactcraft.mod.telephone.PoleBlock;
import tactcraft.mod.telephone.WirePointBlock;
import tactcraft.mod.telephone.WirePointBlockEntity;

/** Everything the mod adds to the game's registries. */
public final class Registry {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, TactCraft.ID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(TactCraft.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(TactCraft.ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, TactCraft.ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, TactCraft.ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, TactCraft.ID);
    private static final DeferredRegister<PoiType> SITES = DeferredRegister.create(Registries.POINT_OF_INTEREST_TYPE, TactCraft.ID);
    private static final DeferredRegister<VillagerProfession> PROFESSIONS =
            DeferredRegister.create(Registries.VILLAGER_PROFESSION, TactCraft.ID);
    private static final DeferredRegister<MapCodec<? extends ICondition>> CONDITIONS =
            DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, TactCraft.ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, TactCraft.ID);

    /** Names the image file that belongs to a disk item. Absent until the disk is first used. */
    public static final Supplier<DataComponentType<UUID>> DISK_ID = COMPONENTS.registerComponentType("disk_id",
            b -> b.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));

    /** The name of the file on a cartridge. */
    public static final Supplier<DataComponentType<String>> CARTRIDGE_FILE = COMPONENTS.registerComponentType("cartridge_file",
            b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));

    /** The game that a player has written on a chip or a cartridge. */
    public static final Supplier<DataComponentType<tactcraft.mod.console.WrittenGame>> GAME = COMPONENTS.registerComponentType("game",
            b -> b.persistent(tactcraft.mod.console.WrittenGame.CODEC).networkSynchronized(tactcraft.mod.console.WrittenGame.STREAM_CODEC));

    /** What is left in the battery of a UPS or an exchange, Wh. */
    public static final Supplier<DataComponentType<Double>> UPS_CHARGE = COMPONENTS.registerComponentType("ups_charge",
            b -> b.persistent(Codec.DOUBLE).networkSynchronized(ByteBufCodecs.DOUBLE));

    /** How a walkie-talkie is set. */
    public static final Supplier<DataComponentType<WalkieSettings>> WALKIE = COMPONENTS.registerComponentType("walkie",
            b -> b.persistent(WalkieSettings.CODEC).networkSynchronized(WalkieSettings.STREAM_CODEC));

    /** Who a SIM card or a mobile telephone is for the network. */
    public static final Supplier<DataComponentType<Subscription>> SUBSCRIPTION = COMPONENTS.registerComponentType("subscription",
            b -> b.persistent(Subscription.CODEC).networkSynchronized(Subscription.STREAM_CODEC));

    /** Messages and names in a mobile telephone. */
    public static final Supplier<DataComponentType<Memory>> MEMORY = COMPONENTS.registerComponentType("mobile_memory",
            b -> b.persistent(Memory.CODEC).networkSynchronized(Memory.STREAM_CODEC));

    /** What a printout says, sheet by sheet. */
    public static final Supplier<DataComponentType<List<String>>> PRINTED_PAGES = COMPONENTS.registerComponentType("printed_pages",
            b -> b.persistent(Codec.STRING.listOf()).networkSynchronized(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list())));

    /** The names of the pictures on them, or nothing for sheets without. */
    public static final Supplier<DataComponentType<List<String>>> PRINTED_PICTURES = COMPONENTS.registerComponentType("printed_pictures",
            b -> b.persistent(Codec.STRING.listOf()).networkSynchronized(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list())));

    /** On a printed label, and on a cartridge with one. */
    public static final Supplier<DataComponentType<tactcraft.mod.printer.Sticker>> STICKER = COMPONENTS.registerComponentType("sticker",
            b -> b.persistent(tactcraft.mod.printer.Sticker.CODEC).networkSynchronized(tactcraft.mod.printer.Sticker.STREAM_CODEC));

    public static final DeferredBlock<PcCaseBlock> PC_CASE_XT = block("pc_case_xt",
            () -> new PcCaseBlock(plastic().dynamicShape(), CaseType.XT));
    /** For a 286. */
    public static final DeferredBlock<PcCaseBlock> PC_CASE_AT = block("pc_case_at",
            () -> new PcCaseBlock(plastic().dynamicShape(), CaseType.AT));
    /** For a 386. */
    public static final DeferredBlock<PcCaseBlock> PC_CASE_TOWER = block("pc_case_tower",
            () -> new PcCaseBlock(plastic().dynamicShape(), CaseType.TOWER));
    /** For a 386 that serves others. */
    public static final DeferredBlock<PcCaseBlock> SERVER_TOWER = block("server_tower",
            () -> new PcCaseBlock(plastic().dynamicShape(), CaseType.SERVER));
    public static final DeferredBlock<MonitorBlock> MONITOR_MONO =
            block("monitor_mono", () -> new MonitorBlock(plastic(), VideoCard.MDA));
    public static final DeferredBlock<MonitorBlock> MONITOR_COLOR =
            block("monitor_color", () -> new MonitorBlock(plastic(), VideoCard.CGA));
    public static final DeferredBlock<KeyboardBlock> KEYBOARD_XT = block("keyboard_xt",
            () -> new KeyboardBlock(plastic(), KeyboardBlock.Kind.XT));
    public static final DeferredBlock<KeyboardBlock> KEYBOARD_AT = block("keyboard_at",
            () -> new KeyboardBlock(plastic(), KeyboardBlock.Kind.AT));
    public static final DeferredBlock<KeyboardBlock> KEYBOARD_PS2 = block("keyboard_ps2",
            () -> new KeyboardBlock(plastic(), KeyboardBlock.Kind.PS2));
    public static final DeferredBlock<MonitorBlock> MONITOR_EGA =
            block("monitor_ega", () -> new MonitorBlock(plastic(), VideoCard.EGA));
    public static final DeferredBlock<MonitorBlock> MONITOR_VGA =
            block("monitor_vga", () -> new MonitorBlock(plastic(), VideoCard.VGA));
    public static final DeferredBlock<TvBlock> TV_WOODEN = block("tv_wooden",
            () -> new TvBlock(plastic().mapColor(MapColor.WOOD).sound(SoundType.WOOD), TvBlock.Model.WOODEN));
    public static final DeferredBlock<TvBlock> TV_COLOR = block("tv_color", () -> new TvBlock(plastic().mapColor(MapColor.COLOR_BLACK), TvBlock.Model.COLOUR));
    /** The 8-bit game console. */
    public static final DeferredBlock<ConsoleBlock> CONSOLE = block("console_8bit", () -> new ConsoleBlock(plastic().dynamicShape()));
    public static final DeferredBlock<SpeakersBlock> SPEAKERS = block("speakers", () -> new SpeakersBlock(plastic()));
    public static final DeferredBlock<MouseBlock> MOUSE_PS2 = block("mouse_ps2", () -> new MouseBlock(plastic(), false));
    public static final DeferredBlock<MouseBlock> MOUSE_SERIAL = BLOCKS.register("mouse_serial", () -> new MouseBlock(plastic(), true));
    public static final DeferredItem<Item> MOUSE_SERIAL_ITEM = ITEMS.register("mouse_serial",
            () -> new BlockItem(MOUSE_SERIAL.get(), new Item.Properties()));

    public static final DeferredBlock<tactcraft.mod.console.ProgrammerBlock> CHIP_PROGRAMMER = block("mcu_programmer", () -> new tactcraft.mod.console.ProgrammerBlock(plastic()));
    public static final DeferredBlock<tactcraft.mod.console.EraserBlock> ERASER = block("uv_eraser", () -> new tactcraft.mod.console.EraserBlock(plastic()));
    public static final DeferredBlock<HubBlock> NETWORK_HUB = block("network_hub", () -> new HubBlock(HubBlock.Kind.HUB, plastic()));
    public static final DeferredBlock<HubBlock> NETWORK_SWITCH = block("network_switch", () -> new HubBlock(HubBlock.Kind.SWITCH, plastic()));
    public static final DeferredBlock<KvmBlock> KVM = block("kvm_switch", () -> new KvmBlock(metal()));
    /** Holds four servers, a hub and a switch box. */
    public static final DeferredBlock<ServerRackBlock> SERVER_RACK = block("server_rack", () -> new ServerRackBlock(metal()));
    public static final DeferredBlock<TerminalBlock> TERMINAL = block("serial_terminal", () -> new TerminalBlock(plastic()));
    public static final DeferredBlock<ArchiveBlock> ENDER_ARCHIVE = block("ender_archive", () -> new ArchiveBlock(plastic()));
    public static final DeferredBlock<PhoneModemBlock> PHONE_MODEM = block("phone_modem", () -> new PhoneModemBlock(plastic()));
    public static final DeferredBlock<RadioModemBlock> RADIO_MODEM = block("radio_modem", () -> new RadioModemBlock(plastic()));
    public static final DeferredBlock<AntennaBlock> ANTENNA_WHIP =
            block("antenna_whip", () -> new AntennaBlock(metal(), AntennaBlock.Kind.WHIP));
    public static final DeferredBlock<AntennaBlock> ANTENNA_YAGI =
            block("antenna_yagi", () -> new AntennaBlock(metal(), AntennaBlock.Kind.BEAM));
    public static final DeferredBlock<AntennaBlock> ANTENNA_WIRE =
            block("antenna_wire", () -> new AntennaBlock(metal(), AntennaBlock.Kind.WIRE));
    public static final DeferredBlock<BaseStationBlock> BASE_STATION = block("radio_base_station", () -> new BaseStationBlock(metal()));
    public static final DeferredBlock<SwitchedRadioBlock> REPEATER =
            block("repeater", () -> new SwitchedRadioBlock(metal(), SwitchedRadioBlock.Kind.REPEATER));
    public static final DeferredBlock<SwitchedRadioBlock> JAMMER =
            block("jammer", () -> new SwitchedRadioBlock(metal(), SwitchedRadioBlock.Kind.JAMMER));
    public static final DeferredBlock<AnalyzerBlock> ANALYZER = block("spectrum_analyzer", () -> new AnalyzerBlock(metal()));
    public static final DeferredBlock<MastBlock> MAST_SECTION = block("mast_section", () -> new MastBlock(metal()));

    /** The cabinet of a tower of a mobile network. */
    public static final DeferredBlock<TowerBlock> BTS_CABINET = block("bts_cabinet", () -> new TowerBlock(metal()));
    public static final DeferredBlock<AntennaBlock> CELL_ANTENNA_OMNI =
            block("cell_antenna_omni", () -> new AntennaBlock(metal(), AntennaBlock.Kind.CELL_OMNI));
    public static final DeferredBlock<AntennaBlock> CELL_ANTENNA_SECTOR =
            block("cell_antenna_sector", () -> new AntennaBlock(metal(), AntennaBlock.Kind.CELL_SECTOR));
    public static final DeferredBlock<MastLightBlock> MAST_LIGHT = block("mast_light", () -> new MastLightBlock(metal().lightLevel(state -> 6)));
    public static final DeferredBlock<RackBlock> MSC_RACK = block("msc_rack", () -> new RackBlock(metal(), RackBlock.Kind.SWITCH));
    public static final DeferredBlock<RackBlock> HLR_RACK = block("hlr_rack", () -> new RackBlock(metal(), RackBlock.Kind.REGISTER));
    public static final DeferredBlock<DishBlock> MICROWAVE_DISH = block("microwave_dish", () -> new DishBlock(metal()));

    /** 48 V for the equipment beside it. */
    public static final DeferredBlock<BatteryCabinetBlock> BATTERY_CABINET = block("battery_cabinet", () -> new BatteryCabinetBlock(metal()));

    public static final DeferredBlock<ExchangeBlock> PHONE_EXCHANGE = block("phone_exchange", () -> new ExchangeBlock(metal()));
    public static final DeferredBlock<PhoneBlock> PHONE_ROTARY = block("phone_rotary", () -> new PhoneBlock(plastic(), PhoneBlock.Kind.ROTARY));
    public static final DeferredBlock<PhoneBlock> PHONE_DESK = block("phone_desk", () -> new PhoneBlock(plastic(), PhoneBlock.Kind.DESK));
    public static final DeferredBlock<PhoneBlock> PHONE_WALL = block("phone_wall", () -> new PhoneBlock(plastic(), PhoneBlock.Kind.WALL));
    public static final DeferredBlock<PoleBlock> PHONE_POLE = block("phone_pole", () -> new PoleBlock(wood()));
    public static final DeferredBlock<WirePointBlock> PHONE_POLE_TOP =
            block("phone_pole_top", () -> new WirePointBlock(wood(), WirePointBlock.Kind.POLE));
    public static final DeferredBlock<WirePointBlock> PHONE_JUNCTION_BOX =
            block("phone_junction_box", () -> new WirePointBlock(plastic(), WirePointBlock.Kind.JUNCTION));
    public static final DeferredBlock<WirePointBlock> PHONE_DISTRIBUTION_BOX =
            block("phone_distribution_box", () -> new WirePointBlock(metal(), WirePointBlock.Kind.DISTRIBUTION));
    public static final DeferredBlock<PhoneBlock> PAYPHONE = block("payphone", () -> new PhoneBlock(metal(), PhoneBlock.Kind.PAY));
    public static final DeferredBlock<PrinterBlock> PRINTER = block("printer_dot_matrix", () -> new PrinterBlock(plastic()));
    /** The cradle for radios, and later for telephones. */
    public static final DeferredBlock<ChargerBlock> CHARGER = block("phone_charger", () -> new ChargerBlock(plastic()));

    /** Its item is not like those of other blocks: it has a battery. */
    public static final DeferredBlock<PalmtopBlock> PALMTOP = BLOCKS.register("palmtop_dos", () -> new PalmtopBlock(plastic().noLootTable()));

    public static final DeferredBlock<PortableDriveBlock> PORTABLE_DRIVE =
            BLOCKS.register("portable_floppy_drive", () -> new PortableDriveBlock(plastic().noLootTable()));

    /** The job site of programmers. */
    public static final DeferredBlock<SoftwareCounterBlock> SOFTWARE_COUNTER = block("software_counter",
            () -> new SoftwareCounterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.5F).sound(SoundType.WOOD)
                    .noOcclusion()));

    // Watts are typical for parts of 1983. Two floppy drives just fit a 63 W supply; a hard disk needs 130 W.
    // What a part really takes depends on its work: see CaseInventory.load.
    public static final DeferredItem<PartItem> MOTHERBOARD_XT = part("motherboard_xt", Connector.BOARD_XT, PowerUse.constant(15));
    public static final DeferredItem<PartItem> CPU_8086 = part("cpu_8086", Connector.CPU_DIP40, PowerUse.between(1.5, 2));
    public static final DeferredItem<PartItem> BIOS_CHIP = part("bios_chip", Connector.BIOS_DIP28, PowerUse.constant(1));
    public static final DeferredItem<PartItem> RAM_64K = part("ram_64k", Connector.RAM_DIP, PowerUse.between(1.5, 2));
    public static final DeferredItem<PartItem> RAM_256K = part("ram_256k", Connector.RAM_DIP, PowerUse.between(2, 3));
    public static final DeferredItem<PartItem> CARD_MDA = part("card_mda", Connector.ISA_8, PowerUse.constant(6));
    public static final DeferredItem<PartItem> CARD_CGA = part("card_cga", Connector.ISA_8, PowerUse.constant(6));
    /** Music from an FM synthesizer and recordings, as a Sound Blaster of 1989. */
    public static final DeferredItem<PartItem> CARD_SOUND = part("card_sound", Connector.ISA_8, PowerUse.constant(6));
    /** One RS-232 port, DB-25 at the back. */
    public static final DeferredItem<PartItem> CARD_SERIAL = part("card_serial", Connector.ISA_8, PowerUse.constant(4));
    /** One printer port, DB-25 with holes at the back. */
    public static final DeferredItem<PartItem> CARD_PARALLEL = part("card_parallel", Connector.ISA_8, PowerUse.constant(3));
    /** Ethernet, BNC at the back. */
    public static final DeferredItem<PartItem> CARD_NE1000 = part("card_ne1000", Connector.ISA_8, PowerUse.constant(5));
    /** A slot for memory cards at the back. */
    public static final DeferredItem<PartItem> CARD_MEMORY_READER = part("card_memory_reader", Connector.ISA_8, PowerUse.constant(2));
    public static final DeferredItem<PartItem> CARD_FLOPPY_XT = part("card_floppy_xt", Connector.ISA_8, PowerUse.constant(5));
    public static final DeferredItem<PartItem> CARD_MFM_XT = part("card_mfm_xt", Connector.ISA_8, PowerUse.constant(9));
    public static final DeferredItem<PartItem> FLOPPY_DRIVE_360K = part("floppy_drive_360k", Connector.BAY_FLOPPY_525, PowerUse.between(3, 12));
    public static final DeferredItem<PartItem> HARD_DRIVE_20MB = part("hard_drive_mfm_20mb", Connector.BAY_MFM, new PowerUse(12, 15, 30));
    public static final DeferredItem<PartItem> PSU_XT_63W = supply("psu_xt_63w", Connector.PSU_XT, 63);
    public static final DeferredItem<PartItem> PSU_XT_130W = supply("psu_xt_130w", Connector.PSU_XT, 130);

    // The 286 of 1984 to 1989.
    public static final DeferredItem<PartItem> MOTHERBOARD_286 = part("motherboard_286", Connector.BOARD_AT, PowerUse.constant(25));
    public static final DeferredItem<PartItem> CPU_286 = part("cpu_286", Connector.CPU_PGA68, PowerUse.between(2, 3));
    public static final DeferredItem<PartItem> RAM_SIPP_256K = part("ram_sipp_256k", Connector.RAM_SIPP, PowerUse.between(1.5, 2.5));
    public static final DeferredItem<PartItem> RAM_SIPP_1MB = part("ram_sipp_1mb", Connector.RAM_SIPP, PowerUse.between(2, 3.5));
    public static final DeferredItem<PartItem> CARD_EGA = part("card_ega", Connector.ISA_16, PowerUse.constant(9));
    /** Floppies and MFM hard disks on one card. */
    public static final DeferredItem<PartItem> CARD_DISK_AT = part("card_disk_at", Connector.ISA_16, PowerUse.constant(10));
    /** One RS-232 port, DE-9 at the back. */
    public static final DeferredItem<PartItem> CARD_SERIAL_AT = part("card_serial_at", Connector.ISA_16, PowerUse.constant(2));
    public static final DeferredItem<PartItem> FLOPPY_DRIVE_1200K = part("floppy_drive_1200k", Connector.BAY_FLOPPY_AT, PowerUse.between(3, 10));
    public static final DeferredItem<PartItem> FLOPPY_DRIVE_720K = part("floppy_drive_720k", Connector.BAY_FLOPPY_AT, PowerUse.between(1, 4));
    public static final DeferredItem<PartItem> HARD_DRIVE_40MB = part("hard_drive_mfm_40mb", Connector.BAY_MFM, new PowerUse(10, 13, 28));
    public static final DeferredItem<PartItem> PSU_AT_200W = supply("psu_at_200w", Connector.PSU_AT, 200);

    // The 386 of 1986 to 1993.
    public static final DeferredItem<PartItem> MOTHERBOARD_386 = part("motherboard_386", Connector.BOARD_386, PowerUse.constant(20));
    public static final DeferredItem<PartItem> CPU_386 = part("cpu_386", Connector.CPU_PGA132, PowerUse.between(1.5, 3));
    public static final DeferredItem<PartItem> RAM_SIMM_1MB = part("ram_simm_1mb", Connector.RAM_SIMM, PowerUse.between(1.5, 3));
    public static final DeferredItem<PartItem> RAM_SIMM_4MB = part("ram_simm_4mb", Connector.RAM_SIMM, PowerUse.between(2, 4.5));
    public static final DeferredItem<PartItem> CARD_VGA = part("card_vga", Connector.ISA_16, PowerUse.constant(7));
    /** Floppies and IDE hard disks on one card. */
    public static final DeferredItem<PartItem> CARD_IDE = part("card_ide", Connector.ISA_16, PowerUse.constant(4));
    /** Ethernet for a 16-bit slot, BNC and RJ-45 at the back. */
    public static final DeferredItem<PartItem> CARD_NE2000 = part("card_ne2000", Connector.ISA_16, PowerUse.constant(4));
    /** Ethernet over radio at 915 MHz. */
    public static final DeferredItem<PartItem> CARD_WAVELAN = part("card_wavelan", Connector.ISA_16, PowerUse.constant(7));
    public static final DeferredItem<PartItem> FLOPPY_DRIVE_1440K = part("floppy_drive_1440k", Connector.BAY_FLOPPY_HD, PowerUse.between(0.5, 3));
    public static final DeferredItem<PartItem> HARD_DRIVE_100MB = part("hard_drive_ide_100mb", Connector.BAY_IDE, new PowerUse(4, 6, 15));
    public static final DeferredItem<PartItem> PSU_AT_250W = supply("psu_at_250w", Connector.PSU_AT, 250);
    /** Up to two SCSI disks and the floppy drives, as an Adaptec AHA-1542. */
    public static final DeferredItem<PartItem> CARD_SCSI = part("card_scsi", Connector.ISA_16, PowerUse.constant(8));
    /** Four COM ports with RJ-45 at the back, as a DigiBoard PC/4. */
    public static final DeferredItem<PartItem> CARD_MULTI_SERIAL = part("card_multi_serial", Connector.ISA_8, PowerUse.constant(5));
    public static final DeferredItem<PartItem> HARD_DRIVE_300MB = part("hard_drive_scsi_300mb", Connector.BAY_SCSI, new PowerUse(12, 17, 35));
    /** A streamer for cassettes of 150 MB, as a Tandberg TDC 3600. */
    public static final DeferredItem<PartItem> TAPE_DRIVE = part("tape_drive_scsi", Connector.BAY_TAPE, PowerUse.constant(10));
    public static final DeferredItem<Item> TAPE_CASSETTE = ITEMS.registerItem("tape_cassette", Item::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<PartItem> PSU_SERVER = supply("psu_server", Connector.PSU_SERVER, 300);

    public static final DeferredItem<FloppyItem> FLOPPY_BLANK_1200K = ITEMS.register("floppy_1200k_blank", () -> new FloppyItem(FloppyType.F1200K));
    public static final DeferredItem<FloppyItem> FLOPPY_BLANK_720K = ITEMS.register("floppy_720k_blank", () -> new FloppyItem(FloppyType.F720K));
    public static final DeferredItem<FloppyItem> FLOPPY_BLANK_1440K = ITEMS.register("floppy_1440k_blank", () -> new FloppyItem(FloppyType.F1440K));
    public static final DeferredItem<PartItem> CASE_FAN = part("case_fan", Connector.FAN, PowerUse.constant(2));
    public static final DeferredItem<PartItem> UPS = part("ups", Connector.UPS, PowerUse.constant(0));
    public static final DeferredItem<FloppyItem> FLOPPY_BLANK =
            ITEMS.register("floppy_360k_blank", () -> new FloppyItem(FloppyType.F360K));
    public static final DeferredItem<FloppyItem> FLOPPY_FREEDOS =
            ITEMS.register("floppy_360k_freedos", () -> new FloppyItem(FloppyType.F360K, "freedos/fdsetup", Firm.MIDSOFT, "distributed_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_PBX =
            ITEMS.register("floppy_360k_pbx", () -> new FloppyItem(FloppyType.F360K, "software/pbx", Firm.DZVIN, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_COMM =
            ITEMS.register("floppy_360k_comm", () -> new FloppyItem(FloppyType.F360K, "software/comm", Firm.HAYLOFT, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_BBS =
            ITEMS.register("floppy_360k_bbs", () -> new FloppyItem(FloppyType.F360K, "software/bbs", Firm.HAYLOFT, "made_by"));
    /** An assembler, an editor and examples. */
    public static final DeferredItem<FloppyItem> FLOPPY_DEV =
            ITEMS.register("floppy_360k_dev", () -> new FloppyItem(FloppyType.F360K, "software/dev", Firm.BORSHLAND, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_OFFICE =
            ITEMS.register("floppy_360k_office", () -> new FloppyItem(FloppyType.F360K, "software/office", Firm.MIDSOFT, "made_by"));
    /** The graphical shell. It opens programs from the other floppies and has none of its own. */
    public static final DeferredItem<FloppyItem> FLOPPY_VIKNA2 =
            ITEMS.register("floppy_1200k_vikna2", () -> new FloppyItem(FloppyType.F1200K, "software/vikna2", Firm.MIDSOFT, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_VIKNA3 =
            ITEMS.register("floppy_1440k_vikna3", () -> new FloppyItem(FloppyType.F1440K, "software/vikna3", Firm.MIDSOFT, "made_by"));
    /** Programs with windows, for Vikna only. */
    public static final DeferredItem<FloppyItem> FLOPPY_FUN =
            ITEMS.register("floppy_1200k_fun", () -> new FloppyItem(FloppyType.F1200K, "software/fun", Firm.MIDSOFT, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_FUN_720K =
            ITEMS.register("floppy_720k_fun", () -> new FloppyItem(FloppyType.F720K, "software/fun_720", Firm.MIDSOFT, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_WORKGROUPS =
            ITEMS.register("floppy_1200k_workgroups", () -> new FloppyItem(FloppyType.F1200K, "software/workgroups", Firm.MIDSOFT, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_WORKGROUPS_720K =
            ITEMS.register("floppy_720k_workgroups", () -> new FloppyItem(FloppyType.F720K, "software/workgroups_720", Firm.MIDSOFT, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_OTAMAN =
            ITEMS.register("floppy_360k_otaman", () -> new FloppyItem(FloppyType.F360K, "software/otaman", Firm.OTAMAN, "made_by"));
    /** A packet driver, TCP/IP programs and the gateway. */
    public static final DeferredItem<FloppyItem> FLOPPY_NET =
            ITEMS.register("floppy_360k_net", () -> new FloppyItem(FloppyType.F360K, "software/net", Firm.HAYLOFT, "made_by"));
    /** The system of a server, for a 386. */
    public static final DeferredItem<FloppyItem> FLOPPY_NOVAK =
            ITEMS.register("floppy_720k_novak", () -> new FloppyItem(FloppyType.F720K, "software/novak", Firm.NOVAK, "made_by"));
    /** Drive F: for the computers at that server. */
    public static final DeferredItem<FloppyItem> FLOPPY_NOVAKDOS =
            ITEMS.register("floppy_360k_novakdos", () -> new FloppyItem(FloppyType.F360K, "software/novakdos", Firm.NOVAK, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_NOVAKDOS_720K =
            ITEMS.register("floppy_720k_novakdos", () -> new FloppyItem(FloppyType.F720K, "software/novakdos_720", Firm.NOVAK, "made_by"));
    /** Runs the switching centre of a mobile network. */
    public static final DeferredItem<FloppyItem> FLOPPY_OPERATOR =
            ITEMS.register("floppy_360k_operator", () -> new FloppyItem(FloppyType.F360K, "software/operator", Firm.SOTA, "made_by"));

    // The same software on 3.5" floppies, for a 286 or 386 with such a drive.
    public static final DeferredItem<FloppyItem> FLOPPY_FREEDOS_720K =
            ITEMS.register("floppy_720k_freedos", () -> new FloppyItem(FloppyType.F720K, "freedos/fdsetup_720", Firm.MIDSOFT, "distributed_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_PBX_720K =
            ITEMS.register("floppy_720k_pbx", () -> new FloppyItem(FloppyType.F720K, "software/pbx_720", Firm.DZVIN, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_COMM_720K =
            ITEMS.register("floppy_720k_comm", () -> new FloppyItem(FloppyType.F720K, "software/comm_720", Firm.HAYLOFT, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_BBS_720K =
            ITEMS.register("floppy_720k_bbs", () -> new FloppyItem(FloppyType.F720K, "software/bbs_720", Firm.HAYLOFT, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_DEV_720K =
            ITEMS.register("floppy_720k_dev", () -> new FloppyItem(FloppyType.F720K, "software/dev_720", Firm.BORSHLAND, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_OFFICE_720K =
            ITEMS.register("floppy_720k_office", () -> new FloppyItem(FloppyType.F720K, "software/office_720", Firm.MIDSOFT, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_NET_720K =
            ITEMS.register("floppy_720k_net", () -> new FloppyItem(FloppyType.F720K, "software/net_720", Firm.HAYLOFT, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_OPERATOR_720K =
            ITEMS.register("floppy_720k_operator", () -> new FloppyItem(FloppyType.F720K, "software/operator_720", Firm.SOTA, "made_by"));
    /** Drivers for memory cards and for drives at the other end of a serial cable. */
    public static final DeferredItem<FloppyItem> FLOPPY_DRIVES =
            ITEMS.register("floppy_360k_drives", () -> new FloppyItem(FloppyType.F360K, "software/drives", Firm.HAYLOFT, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_DRIVES_720K =
            ITEMS.register("floppy_720k_drives", () -> new FloppyItem(FloppyType.F720K, "software/drives_720", Firm.HAYLOFT, "made_by"));
    /** The player for music and recordings. */
    public static final DeferredItem<FloppyItem> FLOPPY_GAMEDEV =
            ITEMS.register("floppy_360k_gamedev", () -> new FloppyItem(FloppyType.F360K, "software/gamedev", Firm.PIXELON, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_GAMEDEV_720K =
            ITEMS.register("floppy_720k_gamedev", () -> new FloppyItem(FloppyType.F720K, "software/gamedev_720", Firm.PIXELON, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_SOUND =
            ITEMS.register("floppy_360k_sound", () -> new FloppyItem(FloppyType.F360K, "software/sound", Firm.BLINCHYK, "made_by"));
    public static final DeferredItem<FloppyItem> FLOPPY_SOUND_720K =
            ITEMS.register("floppy_720k_sound", () -> new FloppyItem(FloppyType.F720K, "software/sound_720", Firm.BLINCHYK, "made_by"));
    public static final DeferredItem<PalmtopItem> PALMTOP_ITEM = ITEMS.register("palmtop_dos", MainsPower::palmtop);
    public static final DeferredItem<PortableDriveItem> PORTABLE_DRIVE_ITEM = ITEMS.register("portable_floppy_drive", MainsPower::portableDrive);
    public static final DeferredItem<MemoryCardItem> MEMORY_CARD_512K = ITEMS.register("memory_card_512k", () -> new MemoryCardItem(DiskGeometry.CARD_512K));
    public static final DeferredItem<MemoryCardItem> MEMORY_CARD_1MB = ITEMS.register("memory_card_1mb", () -> new MemoryCardItem(DiskGeometry.CARD_1MB));
    /** To install the system of a palmtop again. */
    public static final DeferredItem<MemoryCardItem> MEMORY_CARD_FREEDOS = ITEMS.register("memory_card_freedos",
            () -> new MemoryCardItem(DiskGeometry.CARD_512K, "freedos/fdcard", Firm.MIDSOFT, "distributed_by"));
    /** Windows for a palmtop that has none yet. */
    public static final DeferredItem<MemoryCardItem> MEMORY_CARD_POCKET =
            ITEMS.register("memory_card_pocket", () -> new MemoryCardItem(DiskGeometry.CARD_512K, "software/pocket", Firm.MIDSOFT, "made_by"));
    public static final DeferredItem<WalkieItem> WALKIE_CB = ITEMS.register("walkie_cb", () -> MainsPower.walkie(Band.CB));
    public static final DeferredItem<WalkieItem> WALKIE_VHF = ITEMS.register("walkie_vhf", () -> MainsPower.walkie(Band.VHF));
    public static final DeferredItem<WalkieItem> WALKIE_UHF = ITEMS.register("walkie_uhf", () -> MainsPower.walkie(Band.UHF));
    public static final DeferredItem<MobileItem> PHONE_BAG = mobile("phone_bag", MobileItem.Model.BAG);
    public static final DeferredItem<MobileItem> PHONE_BRICK = mobile("phone_brick", MobileItem.Model.BRICK);
    public static final DeferredItem<MobileItem> PHONE_COMPACT = mobile("phone_compact", MobileItem.Model.COMPACT);
    public static final DeferredItem<MobileItem> PHONE_FLIP = mobile("phone_flip", MobileItem.Model.FLIP);
    public static final DeferredItem<MobileItem> PHONE_GSM_CANDYBAR = mobile("phone_gsm_candybar", MobileItem.Model.CANDYBAR);
    public static final DeferredItem<MobileItem> PHONE_GSM_BRICK = mobile("phone_gsm_brick", MobileItem.Model.GSM_BRICK);
    public static final DeferredItem<MobileItem> PAGER = mobile("pager", MobileItem.Model.PAGER);
    public static final DeferredItem<MobileItem.SimCardItem> SIM_CARD = ITEMS.register("sim_card", MobileItem.SimCardItem::new);
    /** Eight channels for a tower. */
    public static final DeferredItem<Item> BTS_CARRIER_MODULE = ITEMS.registerSimpleItem("bts_carrier_module");
    /** For the nine-pin DE-9 port that MDA, CGA and EGA cards share. */
    public static final DeferredItem<TvRemoteItem> TV_REMOTE = ITEMS.register("tv_remote", MainsPower::tvRemote);
    /** Yellow, white and red, for the sockets of a television. */
    public static final DeferredItem<Item> AV_CABLE = ITEMS.registerSimpleItem("av_cable");
    /** 3.5 mm at both ends, from a sound card to speakers. */
    public static final DeferredItem<Item> TV_ANTENNA_CABLE = ITEMS.registerSimpleItem("tv_antenna_cable");
    public static final DeferredItem<Item> CONSOLE_GAMEPAD = ITEMS.registerSimpleItem("console_gamepad");
    public static final DeferredItem<CartridgeItem> CARTRIDGE_SNAKE = ITEMS.register("cartridge_snake", () -> new CartridgeItem("snake"));
    public static final DeferredItem<CartridgeItem> CARTRIDGE_TENNIS = ITEMS.register("cartridge_tennis", () -> new CartridgeItem("tennis"));
    public static final DeferredItem<CartridgeItem> CARTRIDGE_BRICKS = ITEMS.register("cartridge_bricks", () -> new CartridgeItem("bricks"));
    public static final DeferredItem<Item> CARTRIDGE_BLANK = ITEMS.registerSimpleItem("cartridge_blank");
    /** Its memory is filled over a cable, to try a game out. */
    public static final DeferredItem<CartridgeItem> CARTRIDGE_DEV = ITEMS.register("cartridge_dev", () -> new CartridgeItem(CartridgeItem.DEV));
    public static final DeferredItem<Item> EPROM_BLANK = ITEMS.registerSimpleItem("eprom_blank");
    public static final DeferredItem<tactcraft.mod.console.ChipItem> EPROM_WRITTEN = ITEMS.register("eprom_written", tactcraft.mod.console.ChipItem::new);
    /** With the game of a player, or a file of the owner of the server: see {@link tactcraft.mod.console.Cartridges}. */
    public static final DeferredItem<CartridgeItem> CARTRIDGE_WRITTEN = ITEMS.register("cartridge_written", () -> new CartridgeItem(null));
    public static final DeferredItem<PocketItem> POCKET = ITEMS.register("console_handheld", () -> MainsPower.pocket(false));
    public static final DeferredItem<PocketItem> POCKET_COLOUR = ITEMS.register("console_handheld_color", () -> MainsPower.pocket(true));
    /** Between two pocket consoles. */
    public static final DeferredItem<LinkCableItem> LINK_CABLE = ITEMS.register("link_cable", LinkCableItem::new);
    public static final DeferredItem<PocketCartridgeItem> POCKET_CARTRIDGE_SNAKE =
            ITEMS.register("pocket_cartridge_snake", () -> new PocketCartridgeItem("pocket_snake"));
    public static final DeferredItem<PocketCartridgeItem> POCKET_CARTRIDGE_TENNIS =
            ITEMS.register("pocket_cartridge_tennis", () -> new PocketCartridgeItem("pocket_tennis"));
    public static final DeferredItem<PocketCartridgeItem> POCKET_CARTRIDGE_MINES =
            ITEMS.register("pocket_cartridge_mines", () -> new PocketCartridgeItem("pocket_mines"));
    public static final DeferredItem<Item> POCKET_CARTRIDGE_BLANK = ITEMS.registerSimpleItem("pocket_cartridge_blank");
    public static final DeferredItem<PocketCartridgeItem> POCKET_CARTRIDGE_WRITTEN =
            ITEMS.register("pocket_cartridge_written", () -> new PocketCartridgeItem(null));
    public static final DeferredItem<Item> AUDIO_CABLE = ITEMS.registerSimpleItem("audio_cable");
    /** 3.5 mm to white and red, from a sound card to a television. */
    public static final DeferredItem<Item> AUDIO_RCA_CABLE = ITEMS.registerSimpleItem("audio_rca_cable");
    public static final DeferredItem<Item> VIDEO_CABLE = ITEMS.registerSimpleItem("video_cable");
    /** Fifteen pins. */
    public static final DeferredItem<Item> VGA_CABLE = ITEMS.registerSimpleItem("vga_cable");
    /** From a switch box to a computer: VGA and two round plugs at each end. */
    public static final DeferredItem<Item> KVM_CABLE = ITEMS.registerSimpleItem("kvm_cable");
    /** Between the COM ports with nine pins and plugs with twenty-five, either way. */
    public static final DeferredItem<Item> ADAPTER = ITEMS.registerSimpleItem("adapter_db25_de9");
    /** A short cable that turns the RJ-45 of a card with four COM ports into DB-25. */
    public static final DeferredItem<Item> SERIAL_RJ45_CABLE = ITEMS.registerSimpleItem("serial_rj45_cable");
    /** RS-232. Its plugs suit whatever they are put into, so nobody has to tell straight cables from crossed ones. */
    public static final DeferredItem<Item> SERIAL_CABLE = ITEMS.registerSimpleItem("serial_cable");
    /** From the cradle for mobile telephones to a serial port. */
    public static final DeferredItem<Item> PHONE_DATA_CABLE = ITEMS.registerSimpleItem("phone_data_cable");
    /** DB-25 to Centronics. */
    public static final DeferredItem<Item> PARALLEL_CABLE = ITEMS.registerSimpleItem("parallel_cable");
    public static final DeferredItem<Item> PRINTER_PAPER = ITEMS.registerSimpleItem("printer_paper");
    /** Magenta, cyan, yellow and black one above the other. */
    public static final DeferredItem<Item> PRINTER_RIBBON_COLOUR = ITEMS.registerSimpleItem("printer_ribbon_color");
    public static final DeferredItem<Item> LABEL_BLANK = ITEMS.registerSimpleItem("label_blank");
    public static final DeferredItem<tactcraft.mod.printer.StickerItem> LABEL_PRINTED = ITEMS.register("label_printed", tactcraft.mod.printer.StickerItem::new);
    public static final DeferredItem<PrintoutItem> PRINTOUT = ITEMS.register("printout", PrintoutItem::new);
    /** From a radio set to its antenna. */
    public static final DeferredItem<Item> COAX_CABLE = ITEMS.registerSimpleItem("coax_cable");
    /** Twisted pair with RJ-45 plugs, between a network card and a hub. */
    public static final DeferredItem<Item> NETWORK_UTP_CABLE = ITEMS.registerSimpleItem("network_utp_cable");
    /** Between the T-pieces of network cards. */
    public static final DeferredItem<Item> NETWORK_COAX_CABLE = ITEMS.registerSimpleItem("network_coax_cable");
    public static final DeferredItem<Item> BNC_TEE = ITEMS.registerSimpleItem("bnc_tee");
    public static final DeferredItem<Item> BNC_TERMINATOR = ITEMS.registerSimpleItem("bnc_terminator");
    /** From a telephone to its exchange. */
    public static final DeferredItem<Item> PHONE_CABLE = ITEMS.registerSimpleItem("phone_cable");
    /** Twelve lines in one, from an exchange to a distribution box. */
    public static final DeferredItem<Item> PHONE_CABLE_MULTI = ITEMS.registerSimpleItem("phone_cable_multi");
    /** Between two exchanges. */
    public static final DeferredItem<Item> TRUNK_CABLE = ITEMS.registerSimpleItem("trunk_cable");
    public static final DeferredItem<ExchangeBatteryItem> EXCHANGE_BATTERY = ITEMS.register("exchange_battery", ExchangeBatteryItem::new);
    public static final DeferredItem<Item> SCREWDRIVER =
            ITEMS.register("screwdriver", () -> new Item(new Item.Properties().stacksTo(1)) {
                /** Blocks notice when its owner sneaks. */
                @Override
                public boolean doesSneakBypassUse(ItemStack stack, LevelReader level, BlockPos pos, Player player) { return true; }
            });

    public static final Supplier<BlockEntityType<PcCaseBlockEntity>> PC_CASE_ENTITY = BLOCK_ENTITIES.register(
            "pc_case", () -> BlockEntityType.Builder.of(PcCaseBlockEntity::new, PC_CASE_XT.get(), PC_CASE_AT.get(), PC_CASE_TOWER.get(), SERVER_TOWER.get()).build(null));
    public static final Supplier<BlockEntityType<TvBlockEntity>> TV_ENTITY = BLOCK_ENTITIES.register(
            "television", () -> BlockEntityType.Builder.of(TvBlockEntity::new, TV_WOODEN.get(), TV_COLOR.get()).build(null));
    public static final Supplier<BlockEntityType<ConsoleBlockEntity>> CONSOLE_ENTITY = BLOCK_ENTITIES.register(
            "console_8bit", () -> BlockEntityType.Builder.of(ConsoleBlockEntity::new, CONSOLE.get()).build(null));
    public static final Supplier<BlockEntityType<SpeakersBlockEntity>> SPEAKERS_ENTITY = BLOCK_ENTITIES.register(
            "speakers", () -> BlockEntityType.Builder.of(SpeakersBlockEntity::new, SPEAKERS.get()).build(null));
    public static final Supplier<BlockEntityType<MonitorBlockEntity>> MONITOR_ENTITY = BLOCK_ENTITIES.register(
            "monitor", () -> BlockEntityType.Builder.of(MonitorBlockEntity::new, MONITOR_MONO.get(), MONITOR_COLOR.get(), MONITOR_EGA.get(), MONITOR_VGA.get())
                    .build(null));

    public static final Supplier<BlockEntityType<KeyboardBlockEntity>> KEYBOARD_ENTITY = BLOCK_ENTITIES.register(
            "keyboard", () -> BlockEntityType.Builder.of(KeyboardBlockEntity::new, KEYBOARD_XT.get(), KEYBOARD_AT.get(), KEYBOARD_PS2.get()).build(null));
    public static final Supplier<BlockEntityType<MouseBlockEntity>> MOUSE_ENTITY = BLOCK_ENTITIES.register(
            "mouse_ps2", () -> BlockEntityType.Builder.of(MouseBlockEntity::new, MOUSE_PS2.get()).build(null));
    public static final Supplier<BlockEntityType<SerialMouseBlockEntity>> SERIAL_MOUSE_ENTITY = BLOCK_ENTITIES.register(
            "mouse_serial", () -> BlockEntityType.Builder.of(SerialMouseBlockEntity::new, MOUSE_SERIAL.get()).build(null));

    public static final Supplier<BlockEntityType<HubBlockEntity>> HUB_ENTITY = BLOCK_ENTITIES.register(
            "network_hub", () -> BlockEntityType.Builder.of(HubBlockEntity::new, NETWORK_HUB.get(), NETWORK_SWITCH.get()).build(null));
    public static final Supplier<BlockEntityType<KvmBlockEntity>> KVM_ENTITY = BLOCK_ENTITIES.register(
            "kvm_switch", () -> BlockEntityType.Builder.of(KvmBlockEntity::new, KVM.get()).build(null));
    public static final Supplier<BlockEntityType<ServerRackBlockEntity>> SERVER_RACK_ENTITY = BLOCK_ENTITIES.register(
            "server_rack", () -> BlockEntityType.Builder.of(ServerRackBlockEntity::new, SERVER_RACK.get()).build(null));
    public static final Supplier<BlockEntityType<TerminalBlockEntity>> TERMINAL_ENTITY = BLOCK_ENTITIES.register(
            "serial_terminal", () -> BlockEntityType.Builder.of(TerminalBlockEntity::new, TERMINAL.get()).build(null));
    public static final Supplier<BlockEntityType<ArchiveBlockEntity>> ENDER_ARCHIVE_ENTITY = BLOCK_ENTITIES.register(
            "ender_archive", () -> BlockEntityType.Builder.of(ArchiveBlockEntity::new, ENDER_ARCHIVE.get()).build(null));
    public static final Supplier<BlockEntityType<PhoneModemBlockEntity>> PHONE_MODEM_ENTITY = BLOCK_ENTITIES.register(
            "phone_modem", () -> BlockEntityType.Builder.of(PhoneModemBlockEntity::new, PHONE_MODEM.get()).build(null));
    public static final Supplier<BlockEntityType<RadioModemBlockEntity>> RADIO_MODEM_ENTITY = BLOCK_ENTITIES.register(
            "radio_modem", () -> BlockEntityType.Builder.of(RadioModemBlockEntity::new, RADIO_MODEM.get()).build(null));

    public static final Supplier<BlockEntityType<ExchangeBlockEntity>> EXCHANGE_ENTITY = BLOCK_ENTITIES.register(
            "phone_exchange", () -> BlockEntityType.Builder.of(ExchangeBlockEntity::new, PHONE_EXCHANGE.get()).build(null));
    public static final Supplier<BlockEntityType<PhoneBlockEntity>> PHONE_ENTITY = BLOCK_ENTITIES.register(
            "phone", () -> BlockEntityType.Builder.of(PhoneBlockEntity::new, PHONE_ROTARY.get(), PHONE_DESK.get(), PHONE_WALL.get(), PAYPHONE.get()).build(null));
    public static final Supplier<BlockEntityType<WirePointBlockEntity>> WIRE_POINT_ENTITY = BLOCK_ENTITIES.register(
            "wire_point", () -> BlockEntityType.Builder.of(WirePointBlockEntity::new, PHONE_POLE_TOP.get(), PHONE_JUNCTION_BOX.get(),
                    PHONE_DISTRIBUTION_BOX.get()).build(null));
    public static final Supplier<BlockEntityType<PrinterBlockEntity>> PRINTER_ENTITY = BLOCK_ENTITIES.register(
            "printer", () -> BlockEntityType.Builder.of(PrinterBlockEntity::new, PRINTER.get()).build(null));

    public static final Supplier<BlockEntityType<BaseStationBlockEntity>> BASE_STATION_ENTITY = BLOCK_ENTITIES.register(
            "radio_base_station", () -> BlockEntityType.Builder.of(BaseStationBlockEntity::new, BASE_STATION.get()).build(null));
    public static final Supplier<BlockEntityType<RepeaterBlockEntity>> REPEATER_ENTITY = BLOCK_ENTITIES.register(
            "repeater", () -> BlockEntityType.Builder.of(RepeaterBlockEntity::new, REPEATER.get()).build(null));
    public static final Supplier<BlockEntityType<JammerBlockEntity>> JAMMER_ENTITY = BLOCK_ENTITIES.register(
            "jammer", () -> BlockEntityType.Builder.of(JammerBlockEntity::new, JAMMER.get()).build(null));
    public static final Supplier<BlockEntityType<AnalyzerBlockEntity>> ANALYZER_ENTITY = BLOCK_ENTITIES.register(
            "spectrum_analyzer", () -> BlockEntityType.Builder.of(AnalyzerBlockEntity::new, ANALYZER.get()).build(null));
    public static final Supplier<BlockEntityType<ChargerBlockEntity>> CHARGER_ENTITY = BLOCK_ENTITIES.register(
            "phone_charger", () -> BlockEntityType.Builder.of(ChargerBlockEntity::new, CHARGER.get()).build(null));

    public static final Supplier<BlockEntityType<TowerBlockEntity>> TOWER_ENTITY = BLOCK_ENTITIES.register(
            "bts_cabinet", () -> BlockEntityType.Builder.of(TowerBlockEntity::new, BTS_CABINET.get()).build(null));
    public static final Supplier<BlockEntityType<SwitchBlockEntity>> MOBILE_SWITCH_ENTITY = BLOCK_ENTITIES.register(
            "msc_rack", () -> BlockEntityType.Builder.of(SwitchBlockEntity::new, MSC_RACK.get()).build(null));
    public static final Supplier<BlockEntityType<RegisterBlockEntity>> HOME_REGISTER_ENTITY = BLOCK_ENTITIES.register(
            "hlr_rack", () -> BlockEntityType.Builder.of(RegisterBlockEntity::new, HLR_RACK.get()).build(null));
    public static final Supplier<BlockEntityType<DishBlockEntity>> DISH_ENTITY = BLOCK_ENTITIES.register(
            "microwave_dish", () -> BlockEntityType.Builder.of(DishBlockEntity::new, MICROWAVE_DISH.get()).build(null));

    public static final Supplier<BlockEntityType<PalmtopBlockEntity>> PALMTOP_ENTITY = BLOCK_ENTITIES.register(
            "palmtop_dos", () -> BlockEntityType.Builder.of(PalmtopBlockEntity::new, PALMTOP.get()).build(null));
    public static final Supplier<BlockEntityType<PortableDriveBlockEntity>> PORTABLE_DRIVE_ENTITY = BLOCK_ENTITIES.register(
            "portable_floppy_drive", () -> BlockEntityType.Builder.of(PortableDriveBlockEntity::new, PORTABLE_DRIVE.get()).build(null));
    public static final Supplier<BlockEntityType<BatteryCabinetBlockEntity>> BATTERY_CABINET_ENTITY = BLOCK_ENTITIES.register(
            "battery_cabinet", () -> BlockEntityType.Builder.of(BatteryCabinetBlockEntity::new, BATTERY_CABINET.get()).build(null));

    public static final Supplier<BlockEntityType<tactcraft.mod.console.ProgrammerBlockEntity>> PROGRAMMER_ENTITY = BLOCK_ENTITIES.register(
            "mcu_programmer", () -> BlockEntityType.Builder.of(tactcraft.mod.console.ProgrammerBlockEntity::new, CHIP_PROGRAMMER.get()).build(null));
    public static final Supplier<BlockEntityType<tactcraft.mod.console.EraserBlockEntity>> ERASER_ENTITY = BLOCK_ENTITIES.register(
            "uv_eraser", () -> BlockEntityType.Builder.of(tactcraft.mod.console.EraserBlockEntity::new, ERASER.get()).build(null));

    private static final DeferredRegister<net.minecraft.world.item.crafting.RecipeSerializer<?>> RECIPES = DeferredRegister.create(Registries.RECIPE_SERIALIZER, TactCraft.ID);
    public static final Supplier<net.minecraft.world.item.crafting.RecipeSerializer<tactcraft.mod.console.CartridgeRecipe>> CARTRIDGE_RECIPE = RECIPES.register(
            "cartridge", () -> new net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer<>(tactcraft.mod.console.CartridgeRecipe::new));
    public static final Supplier<net.minecraft.world.item.crafting.RecipeSerializer<tactcraft.mod.printer.StickerRecipe>> STICKER_RECIPE = RECIPES.register(
            "sticker", () -> new net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer<>(tactcraft.mod.printer.StickerRecipe::new));
    public static final Supplier<tactcraft.mod.pocket.ColourRecipe.Serializer> COLOUR_RECIPE = RECIPES.register("pocket_color", tactcraft.mod.pocket.ColourRecipe.Serializer::new);

    public static final Supplier<MenuType<CaseMenu>> CASE_MENU =
            MENUS.register("pc_case", () -> IMenuTypeExtension.create(CaseMenu::new));

    static {
        TABS.register("main", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.tactcraft"))
                .icon(() -> MONITOR_MONO.asItem().getDefaultInstance())
                .displayItems((parameters, output) -> ITEMS.getEntries().stream().filter(item -> item != PRINTOUT && item != LABEL_PRINTED && item != CARTRIDGE_WRITTEN
                        && item != POCKET_CARTRIDGE_WRITTEN && item != EPROM_WRITTEN)
                        .forEach(item -> output.accept(item.get())))
                .build());
    }

    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_POWER_SWITCH = sound("power_switch");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_BEEP = sound("beep");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_MONITOR_ON = sound("monitor_on");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_KEY = sound("key");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FLOPPY_INSERT = sound("floppy_insert");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FLOPPY_EJECT = sound("floppy_eject");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_UPS_BEEP = sound("ups_beep");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_POWER_FAIL = sound("power_fail");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_PHONE_RING = sound("phone_ring");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_PHONE_RING_END = sound("phone_ring_end");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_PHONE_HOOK_UP = sound("phone_hook_up");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_PHONE_HOOK_DOWN = sound("phone_hook_down");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_PHONE_DIAL = sound("phone_dial");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_PHONE_PULSE = sound("phone_pulse");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_MODEM_RELAY = sound("modem_relay");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_PRINTER_HEAD = sound("printer_head");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_PRINTER_RETURN = sound("printer_return");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_PRINTER_FEED = sound("printer_feed");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_MOBILE_RING = sound("mobile_ring");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_MOBILE_RING_GSM = sound("mobile_ring_gsm");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_MOBILE_NO_NETWORK = sound("mobile_no_network");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_MOBILE_SMS = sound("mobile_sms");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_MOBILE_KEY = sound("mobile_key");
    /** The speaker of a telephone modem; the client makes it. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_MODEM = sound("modem");
    /** The loudspeaker of a walkie-talkie; the client makes it. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_WALKIE = sound("walkie");
    /** What the handset at one's ear plays; the client makes it. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_HANDSET = sound("handset");
    /** Everything a running computer does; the client mixes it. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_COMPUTER = sound("computer");

    public static final DeferredHolder<PoiType, PoiType> SOFTWARE_COUNTER_SITE = SITES.register("software_counter",
            () -> new PoiType(Set.copyOf(SOFTWARE_COUNTER.get().getStateDefinition().getPossibleStates()), 1, 1));
    public static final DeferredHolder<VillagerProfession, VillagerProfession> PROGRAMMER = PROFESSIONS.register("programmer",
            () -> new VillagerProfession(TactCraft.ID + ":programmer", site -> site.is(SOFTWARE_COUNTER_SITE.getKey()),
                    site -> site.is(SOFTWARE_COUNTER_SITE.getKey()), ImmutableSet.of(), ImmutableSet.of(), SOUND_KEY.get()));

    static {
        CONDITIONS.register("craftable_software", () -> CraftableSoftware.CODEC);
    }

    private Registry() { }

    /** All mobile telephones and the pager. */
    public static List<MobileItem> mobiles() {
        return List.of(PHONE_BAG.get(), PHONE_BRICK.get(), PHONE_COMPACT.get(), PHONE_FLIP.get(), PHONE_GSM_CANDYBAR.get(), PHONE_GSM_BRICK.get(), PAGER.get());
    }

    static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        BLOCKS.register(bus);
        // Older versions had a Vikna for an XT, which now has a shell of its own.
        ITEMS.addAlias(TactCraft.id("floppy_360k_vikna"), TactCraft.id("floppy_360k_otaman"));
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        RECIPES.register(bus);
        MENUS.register(bus);
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) -> event.registerBlockEntity(
                net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, PROGRAMMER_ENTITY.get(), (programmer, side) -> programmer.hopperSide()));
        TABS.register(bus);
        SOUNDS.register(bus);
        SITES.register(bus);
        PROFESSIONS.register(bus);
        CONDITIONS.register(bus);
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(TactCraft.id(name)));
    }

    private static BlockBehaviour.Properties wood() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5F).sound(SoundType.WOOD).noOcclusion().ignitedByLava();
    }

    private static BlockBehaviour.Properties plastic() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(1.0F).sound(SoundType.METAL).noOcclusion();
    }

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5F).sound(SoundType.METAL).noOcclusion();
    }

    private static <B extends Block> DeferredBlock<B> block(String name, Supplier<B> factory) {
        DeferredBlock<B> block = BLOCKS.register(name, factory);
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    private static DeferredItem<MobileItem> mobile(String name, MobileItem.Model model) { return ITEMS.register(name, () -> MainsPower.mobile(model)); }

    private static DeferredItem<PartItem> part(String name, Connector connector, PowerUse use) {
        return ITEMS.register(name, () -> new PartItem(connector, use, 0));
    }

    private static DeferredItem<PartItem> supply(String name, Connector connector, double watts) {
        return ITEMS.register(name, () -> new PartItem(connector, PowerUse.constant(0), watts));
    }
}
