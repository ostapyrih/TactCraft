package tactcraft.mod.test;

import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.Registry;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.MonitorBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.client.ClientAccess;
import tactcraft.mod.telephone.ExchangeSockets;
import tactcraft.mod.telephone.LineDevice;
import tactcraft.mod.telephone.Lines;
import tactcraft.mod.telephone.PhoneBlock;
import tactcraft.mod.telephone.PhoneKeys;

/** Builds the first computer as a player does, click by click, for the pictures of the wiki. */
final class StepsDemo {
    private static final BlockPos CASE = new BlockPos(0, -60, 0), MONITOR = CASE.above(), COUNTER = new BlockPos(20, -60, 0);
    /** The front of the parts, in blocks from the corner of the case. */
    private static final Vec3 DRIVE = new Vec3(5 / 16.0, -60 + 2.6 / 16, 0), LEVER = new Vec3(7.3 / 16, -60 + 1.55 / 16, 0),
            SWITCH = new Vec3(14.7 / 16, -60 + 1.65 / 16, 0), SCREEN = new Vec3(0.5, -59.4, 0.1), FRONT = new Vec3(0.55, -59.8, 0);
    private static final Vec3 BEFORE = new Vec3(1.3, -58.9, -1.7), NEAR = new Vec3(0.8, -59.3, -1.1), BEHIND = new Vec3(-0.9, -58.7, 3.1);
    private static int step;

    private StepsDemo() { }

    private record Step(int pause, Runnable action) { }

    /** Not before this text is on the screen of the computer. */
    private static Step whenShown(String text, Runnable action) { return whenShown(CASE, text, action); }

    private static Step whenShown(BlockPos pos, String text, Runnable action) {
        return new Step(5, () -> {
            if (ClientDemo.shows(Minecraft.getInstance(), pos, text)) {
                action.run();
            } else {
                step--;
            }
        });
    }

    private static final List<Step> STEPS = List.of(
            new Step(40, () -> server((level, player) -> {
                level.setDayTime(6000);
                level.setBlockAndUpdate(CASE, Registry.PC_CASE_XT.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
                hold(player, Registry.SCREWDRIVER.toStack());
                look(level, player, BEFORE, FRONT);
            })),
            new Step(60, () -> { }),
            new Step(10, () -> shoot("case")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> {
                PcCaseBlockEntity computer = computer(level);
                TestComputer.put(computer, 0, Registry.MOTHERBOARD_XT);
                TestComputer.put(computer, 1, Registry.CPU_8086);
                TestComputer.put(computer, 2, Registry.BIOS_CHIP);
                TestComputer.put(computer, 3, Registry.RAM_256K);
                TestComputer.put(computer, 4, Registry.RAM_256K);
                TestComputer.put(computer, 8, Registry.CARD_FLOPPY_XT);
                TestComputer.put(computer, 9, Registry.CARD_MFM_XT);
                TestComputer.put(computer, tactcraft.mod.computer.CaseInventory.FIRST_DRIVE, Registry.FLOPPY_DRIVE_360K);
                TestComputer.put(computer, 14, Registry.HARD_DRIVE_20MB);
                TestComputer.put(computer, 15, Registry.PSU_XT_130W);
                player.containerMenu.setCarried(Registry.CARD_MDA.toStack());
            })),
            new Step(10, () -> moveMouse(455, 262)),
            new Step(10, () -> shoot("parts")),
            new Step(20, () -> {
                Minecraft.getInstance().player.closeContainer();
                server((level, player) -> {
                    player.containerMenu.setCarried(ItemStack.EMPTY);
                    player.getInventory().clearContent();
                    PcCaseBlockEntity computer = computer(level);
                    TestComputer.put(computer, 7, Registry.CARD_MDA);
                    level.setBlockAndUpdate(MONITOR, Registry.MONITOR_MONO.get().defaultBlockState()
                            .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH).setValue(MonitorBlock.ON_CASE, true));
                    // Placed by hand, so that it waits for its cable
                    level.getBlockState(MONITOR).getBlock().setPlacedBy(level, MONITOR, level.getBlockState(MONITOR), player, ItemStack.EMPTY);
                    level.setBlockAndUpdate(CASE.north(), Registry.KEYBOARD_XT.get().defaultBlockState()
                            .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
                    // The outlet, with nothing in it yet
                    TestPower.connect(level, CASE, Direction.NORTH);
                    TestPower.unplug(level, CASE, Direction.NORTH, 0);
                    TestPower.unplug(level, CASE, Direction.NORTH, 1);
                    hold(player, Registry.VIDEO_CABLE.toStack());
                    look(level, player, BEHIND, new Vec3(0.5, -59.35, 0.85));
                });
            }),
            new Step(60, () -> { }),
            new Step(8, StepsDemo::click),
            new Step(5, () -> shoot("cable_monitor")),
            new Step(30, () -> server((level, player) -> look(level, player, BEHIND, back(level, 7)))),
            new Step(20, () -> shoot("cable_case")),
            new Step(30, StepsDemo::click),
            new Step(60, () -> server((level, player) -> {
                hold(player, TestPower.cord(true));
                look(level, player, BEHIND, new Vec3(0.75, -59.85, 0.95));
            })),
            new Step(8, StepsDemo::click),
            new Step(5, () -> shoot("cord_case")),
            new Step(30, () -> server((level, player) -> look(level, player, BEHIND, outlet(-0.22)))),
            new Step(8, () -> shoot("cord_socket")),
            new Step(30, StepsDemo::click),
            new Step(60, () -> server((level, player) -> {
                hold(player, TestPower.cord(true));
                look(level, player, BEHIND, new Vec3(0.5, -59.35, 0.85));
            })),
            new Step(20, StepsDemo::click),
            new Step(30, () -> server((level, player) -> look(level, player, BEHIND, outlet(0.22)))),
            new Step(40, StepsDemo::click),
            new Step(40, () -> server((level, player) -> {
                hold(player, ItemStack.EMPTY);
                look(level, player, BEHIND.add(0.3, 0, 0.3), new Vec3(0.3, -59.7, 0.9));
            })),
            new Step(5, () -> shoot("back")),
            new Step(40, () -> server((level, player) -> {
                for (int x = -3; x <= 3; x++) {
                    level.setBlockAndUpdate(COUNTER.offset(x, 0, 2), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
                }
                level.setBlockAndUpdate(COUNTER, Registry.SOFTWARE_COUNTER.get().defaultBlockState());
                Villager villager = EntityType.VILLAGER.create(level);
                villager.setPos(COUNTER.getX() + 1.6, -60, 0.6);
                villager.setNoAi(true);
                villager.setYRot(180);
                villager.setYHeadRot(180);
                villager.setVillagerData(villager.getVillagerData().setProfession(Registry.PROGRAMMER.get()));
                level.addFreshEntity(villager);
                player.getInventory().add(new ItemStack(Items.EMERALD, 6));
                look(level, player, new Vec3(COUNTER.getX() + 1, -58.6, -2.2), new Vec3(COUNTER.getX() + 1, -59.1, 0.6));
            })),
            new Step(20, () -> Minecraft.getInstance().getToasts().clear()),
            new Step(5, () -> shoot("programmer")),
            new Step(30, () -> server((level, player) ->
                    player.interactOn(level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(COUNTER).inflate(4)).getFirst(), InteractionHand.MAIN_HAND))),
            new Step(5, () -> Minecraft.getInstance().getToasts().clear()),
            new Step(5, () -> shoot("trade")),
            new Step(60, () -> {
                Minecraft.getInstance().player.closeContainer();
                server((level, player) -> {
                    player.getInventory().clearContent();
                    hold(player, Registry.FLOPPY_FREEDOS.toStack());
                    look(level, player, NEAR, DRIVE);
                });
            }),
            new Step(5, () -> shoot("floppy")),
            new Step(30, StepsDemo::click),
            new Step(30, () -> server((level, player) -> {
                hold(player, ItemStack.EMPTY);
                look(level, player, NEAR, SWITCH);
            })),
            new Step(5, () -> shoot("power")),
            new Step(500, StepsDemo::click),
            new Step(30, () -> server((level, player) -> look(level, player, new Vec3(0.9, -58.9, -2.1), SCREEN))),
            new Step(5, () -> shoot("on")),
            new Step(30, () -> server((level, player) -> look(level, player, NEAR, LEVER))),
            new Step(5, () -> shoot("lever")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> look(level, player, NEAR, DRIVE))),
            new Step(5, () -> shoot("take")),
            new Step(20, () -> Minecraft.getInstance().stop()));

    private static final BlockPos EXCHANGE = CASE.west(2), DIAL = CASE.offset(-4, 1, 0), BUTTONS = DIAL.west(), FAR = CASE.east(7);
    /** Where one stands behind the computer, in front of the exchange and before the telephones. */
    private static final Vec3 BACK = new Vec3(-0.5, -58.5, 3.4), WIRING = new Vec3(-2.3, -58.0, -2.7), CALL = new Vec3(-3.4, -58.0, -1.1);

    private static final List<Step> PHONES = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                PcCaseBlockEntity computer = PhoneTests.computer(player, CASE, Registry.FLOPPY_PBX);
                level.setBlockAndUpdate(EXCHANGE, Registry.PHONE_EXCHANGE.get().defaultBlockState());
                TestPower.connect(level, CASE.west(5), Direction.NORTH, EXCHANGE);
                for (BlockPos pos : List.of(DIAL, BUTTONS)) {
                    level.setBlockAndUpdate(pos.below(), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState());
                    level.setBlockAndUpdate(pos, (pos == DIAL ? Registry.PHONE_ROTARY : Registry.PHONE_DESK).get().defaultBlockState());
                }
                hold(player, Registry.SERIAL_CABLE.toStack());
                look(level, player, BACK, back(level, 10));
            })),
            new Step(40, () -> server((level, player) -> computer(level).togglePower(player))),
            new Step(5, () -> shoot("phone_com_computer")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> look(level, player, BACK, at(EXCHANGE, ExchangeSockets.serial(Direction.NORTH))))),
            new Step(5, () -> shoot("phone_com_exchange")),
            new Step(20, StepsDemo::click),
            new Step(30, () -> server((level, player) -> {
                hold(player, Registry.PHONE_CABLE.toStack());
                look(level, player, WIRING, at(DIAL, new Vec3(0.5, 0.2, 0.3)));
            })),
            new Step(8, StepsDemo::click),
            new Step(5, () -> shoot("phone_cable")),
            new Step(20, () -> server((level, player) -> look(level, player, WIRING, at(EXCHANGE, ExchangeSockets.socket(Direction.NORTH, 0))))),
            new Step(5, () -> shoot("phone_socket")),
            new Step(20, StepsDemo::click),
            new Step(10, () -> server((level, player) -> {
                hold(player, ItemStack.EMPTY);
                Lines.connect((LineDevice) level.getBlockEntity(BUTTONS), (tactcraft.mod.telephone.ExchangeBlockEntity) level.getBlockEntity(EXCHANGE), 1);
            })),
            whenShown("Press any key", () -> server((level, player) -> ComputerTests.type(computer(level), 0x01, 0x81))),
            whenShown("A:\\>", () -> server((level, player) -> PhoneTests.startSecondDrive(computer(level), "pbx"))),
            whenShown("The exchange is ready", () -> server((level, player) -> look(level, player, CALL, at(DIAL, new Vec3(0.5, 0.2, 0.3))))),
            new Step(20, () -> { }),
            new Step(30, StepsDemo::click),
            new Step(20, () -> key('1')),
            new Step(5, () -> shoot("phone_dial")),
            new Step(60, StepsDemo::click),
            new Step(20, () -> key('0')),
            new Step(80, StepsDemo::click),
            new Step(20, () -> key('2')),
            new Step(80, StepsDemo::click),
            new Step(30, () -> ClientAccess.openTerminal(CASE)),
            new Step(5, () -> shoot("phone_pbx")),
            new Step(60, () -> {
                Minecraft.getInstance().setScreen(null);
                server((level, player) -> {
                    ClientDemo.buildLine(level);
                    hold(player, Registry.PHONE_CABLE.toStack());
                    look(level, player, at(FAR, new Vec3(0.9, 5.6, 1.6)), at(FAR, new Vec3(3.5, 4.75, 4.5)));
                });
            }),
            new Step(8, StepsDemo::click),
            new Step(5, () -> shoot("phone_pole")),
            new Step(40, () -> server((level, player) -> {
                hold(player, ItemStack.EMPTY);
                look(level, player, at(FAR, new Vec3(2, 2.3, 14.4)), at(FAR, new Vec3(2, 1.4, 17.8)));
            })),
            new Step(5, () -> shoot("phone_boxes")),
            new Step(40, () -> server((level, player) -> {
                hold(player, Registry.TRUNK_CABLE.toStack());
                look(level, player, at(FAR, new Vec3(1.6, 1.5, 3.3)), at(FAR, new Vec3(1.1, 0.3, 0.95)));
            })),
            new Step(5, () -> shoot("phone_trunk")),
            new Step(20, () -> Minecraft.getInstance().stop()));

    private static final BlockPos STATION = new BlockPos(0, -59, 2), REPEATER = STATION.west(3), MAST = STATION.offset(-1, 1, 6),
            RECEIVER = MAST.west(2), TRANSMITTER = MAST.west(3);
    private static final Vec3 BY_STATION = new Vec3(-0.4, -57.3, 5.4), BY_REPEATER = new Vec3(-3.9, -57.4, 5.0);

    /** Points at something, and shows it. */
    private static Step aim(java.util.function.Function<ServerLevel, Vec3> eye, java.util.function.Function<ServerLevel, Vec3> target) {
        return new Step(20, () -> server((level, player) -> look(level, player, eye.apply(level), target.apply(level))));
    }

    private static Step aim(Vec3 eye, java.util.function.Function<ServerLevel, Vec3> target) { return aim(level -> eye, target); }

    private static Step take(java.util.function.Supplier<ItemStack> stack) { return new Step(8, () -> server((level, player) -> hold(player, stack.get()))); }

    private static Step photo(String name) { return new Step(5, () -> shoot(name)); }

    private static Step press() { return new Step(12, StepsDemo::click); }

    private static ItemStack walkie(boolean shift) {
        ItemStack stack = Registry.WALKIE_VHF.toStack();
        stack.set(Registry.WALKIE.get(), new tactcraft.mod.walkie.WalkieSettings(true, 60, 7, 0));
        if (shift) {
            var usual = tactcraft.mod.walkie.WalkieSettings.usual(tactcraft.mod.walkie.Band.VHF);
            stack.set(Registry.WALKIE.get(), new tactcraft.mod.walkie.WalkieSettings(true, tactcraft.mod.walkie.Band.VHF.channelAt(145.6), 7, usual.squelch(), true));
        }
        return stack;
    }

    private static Vec3 socket(ServerLevel level, BlockPos radio, int socket) {
        return at(radio, ((tactcraft.mod.radio.RadioDeviceBlockEntity) level.getBlockEntity(radio)).sockets().get(socket).scale(1 / 16.0));
    }

    private static Vec3 antenna(BlockPos pos) { return at(pos, new Vec3(0.5, 0.12, 0.6)); }

    private static final List<Step> RADIO = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                for (BlockPos pos : List.of(MAST, RECEIVER, TRANSMITTER)) {
                    level.setBlockAndUpdate(pos.below(2), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
                    level.setBlockAndUpdate(pos.below(), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
                    level.setBlockAndUpdate(pos, Registry.ANTENNA_WHIP.get().defaultBlockState());
                }
                for (BlockPos pos : List.of(STATION, REPEATER)) {
                    level.setBlockAndUpdate(pos.below(), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState());
                    level.setBlockAndUpdate(pos, (pos == STATION ? Registry.BASE_STATION : Registry.REPEATER).get().defaultBlockState());
                    TestPower.connect(level, pos.below(), Direction.NORTH, pos);
                }
                BlockPos charger = STATION.offset(3, 0, 0);
                level.setBlockAndUpdate(charger.below(), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState());
                level.setBlockAndUpdate(charger, Registry.CHARGER.get().defaultBlockState());
                ((tactcraft.mod.radio.TunableRadio) level.getBlockEntity(STATION)).tune(tactcraft.mod.walkie.Band.VHF,
                        new tactcraft.mod.walkie.WalkieSettings(true, 60, 7, 0));
                hold(player, walkie(false));
                look(level, player, new Vec3(3.6, -57.7, 0.2), at(charger, new Vec3(0.5, 0.3, 0.5)));
            })),
            new Step(20, () -> ClientAccess.openWalkie(false)),
            new Step(10, () -> moveMouse(438, 470)),
            photo("radio_panel"),
            new Step(10, () -> Minecraft.getInstance().setScreen(null)),
            aim(new Vec3(4.5, -57.8, -1.5), level -> new Vec3(1, -58.6, 2.5)),
            new Step(20, () -> Minecraft.getInstance().options.keyUse.setDown(true)),
            photo("radio_talk"),
            new Step(10, () -> Minecraft.getInstance().options.keyUse.setDown(false)),
            aim(new Vec3(3.6, -57.7, 0.2), level -> at(STATION.offset(3, 0, 0), new Vec3(0.5, 0.3, 0.5))),
            press(),
            photo("radio_charger"),
            take(Registry.COAX_CABLE::toStack),
            aim(BY_STATION, level -> socket(level, STATION, 0)),
            press(),
            photo("radio_coax_station"),
            aim(new Vec3(-1.9, -56.9, 5.7), level -> antenna(MAST)),
            photo("radio_coax_antenna"),
            press(),
            take(() -> ItemStack.EMPTY),
            aim(new Vec3(0.2, -57.8, 0.4), level -> at(STATION, new Vec3(5 / 16.0, 3.4 / 16, 0.09))),
            photo("radio_display"),
            aim(new Vec3(0.2, -57.8, 0.4), level -> at(STATION, new Vec3(10 / 16.0, 0.05, 0.09))),
            new Step(20, () -> Minecraft.getInstance().options.keyUse.setDown(true)),
            photo("radio_station_talk"),
            new Step(10, () -> Minecraft.getInstance().options.keyUse.setDown(false)),
            take(Registry.COAX_CABLE::toStack),
            aim(BY_REPEATER, level -> socket(level, REPEATER, 0)),
            press(),
            aim(new Vec3(-3.9, -56.9, 5.7), level -> antenna(RECEIVER)),
            press(),
            aim(BY_REPEATER, level -> socket(level, REPEATER, 1)),
            press(),
            aim(new Vec3(-4.6, -56.9, 5.7), level -> antenna(TRANSMITTER)),
            press(),
            take(() -> ItemStack.EMPTY),
            aim(new Vec3(-4.4, -57.0, 5.6), level -> at(REPEATER, new Vec3(0.3, 0.5, 1.0))),
            photo("radio_repeater_back"),
            aim(new Vec3(-2.9, -57.9, 0.6), level -> at(REPEATER, new Vec3(10.3 / 16, 9.4 / 16, 0.07))),
            photo("radio_repeater_lamp"),
            aim(new Vec3(-2.9, -57.9, 0.6), level -> at(REPEATER, new Vec3(0.5, 0.3, 0.07))),
            press(),
            photo("radio_repeater_tells"),
            take(() -> walkie(true)),
            new Step(20, () -> ClientAccess.openWalkie(false)),
            new Step(10, () -> moveMouse(468, 470)),
            photo("radio_shift"),
            new Step(20, () -> Minecraft.getInstance().stop()));

    private static final BlockPos SECOND = CASE.east(3), AT = CASE.east(8), TOWER = CASE.east(14), HUB = CASE.offset(10, 0, 3);
    private static final Vec3 BEHIND_FIRST = new Vec3(-0.6, -58.8, 2.7), BEHIND_SECOND = new Vec3(2.4, -58.8, 2.7), BY_HUB = new Vec3(10.4, -58.6, 5.6);

    private static final List<Step> NETWORK = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                for (BlockPos pos : List.of(CASE, SECOND)) {
                    PcCaseBlockEntity computer = PhoneTests.computer(player, pos, Registry.FLOPPY_NET);
                    computer.parts().setStackInSlot(tactcraft.mod.computer.CaseInventory.FIRST_FLOPPY + 1, NetworkTests.copy());
                    TestComputer.put(computer, 11, Registry.CARD_NE1000);
                }
                for (BlockPos pos : List.of(AT, TOWER)) {
                    TestComputer.put(TestComputer.build(level, pos, Direction.NORTH, pos == AT ? tactcraft.mod.computer.CaseType.AT
                            : tactcraft.mod.computer.CaseType.TOWER), 10, Registry.CARD_NE2000);
                }
                level.setBlockAndUpdate(HUB, Registry.NETWORK_HUB.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
                TestPower.connect(level, HUB.offset(3, 0, 1), Direction.SOUTH, HUB);
            })),
            new Step(5, () -> server((level, player) -> {
                ((PcCaseBlockEntity) level.getBlockEntity(CASE)).togglePower(player);
                ((PcCaseBlockEntity) level.getBlockEntity(SECOND)).togglePower(player);
            })),
            take(Registry.BNC_TEE::toStack),
            aim(BEHIND_FIRST, level -> back(level, 11)),
            photo("net_tee"),
            press(),
            aim(BEHIND_SECOND, level -> back(level, SECOND, 11)),
            press(),
            take(Registry.NETWORK_COAX_CABLE::toStack),
            aim(BEHIND_FIRST, level -> back(level, 11)),
            press(),
            photo("net_cable_first"),
            aim(BEHIND_SECOND, level -> back(level, SECOND, 11)),
            photo("net_cable_second"),
            press(),
            take(Registry.BNC_TERMINATOR::toStack),
            press(),
            photo("net_terminator"),
            aim(BEHIND_FIRST, level -> back(level, 11)),
            press(),
            take(() -> ItemStack.EMPTY),
            new Step(40, () -> { }),
            press(),
            photo("net_works"),
            take(Registry.NETWORK_UTP_CABLE::toStack),
            aim(new Vec3(7.3, -58.7, 2.9), level -> back(level, AT, 10)),
            press(),
            photo("net_utp_card"),
            aim(BY_HUB, level -> at(HUB, tactcraft.mod.ethernet.HubBlock.socket(level.getBlockState(HUB), 0))),
            photo("net_utp_hub"),
            press(),
            aim(new Vec3(14.2, -58.7, 3.4), level -> back(level, TOWER, 10)),
            press(),
            aim(BY_HUB, level -> at(HUB, tactcraft.mod.ethernet.HubBlock.socket(level.getBlockState(HUB), 1))),
            press(),
            take(() -> ItemStack.EMPTY),
            new Step(40, () -> { }),
            press(),
            photo("net_hub_works"),
            whenShown("Press any key", () -> { }),
            whenShown(SECOND, "Press any key", () -> server((level, player) -> {
                for (BlockPos pos : List.of(CASE, SECOND)) {
                    ComputerTests.type((PcCaseBlockEntity) level.getBlockEntity(pos), 0x01, 0x81);
                }
            })),
            whenShown("A:\\>", () -> { }),
            whenShown(SECOND, "A:\\>", () -> server((level, player) -> {
                for (BlockPos pos : List.of(CASE, SECOND)) {
                    PcCaseBlockEntity computer = (PcCaseBlockEntity) level.getBlockEntity(pos);
                    PhoneTests.startSecondDrive(computer, "");
                    ComputerTests.type(computer, pos == CASE ? "net 5\r" : "net 6\r");
                }
            })),
            whenShown("FTPALL", () -> { }),
            whenShown(SECOND, "FTPALL", () -> { }),
            new Step(100, () -> server((level, player) -> {
                ComputerTests.type((PcCaseBlockEntity) level.getBlockEntity(CASE), "cls\rshare\r");
                ComputerTests.type((PcCaseBlockEntity) level.getBlockEntity(SECOND), "cls\r");
            })),
            whenShown("end the server", () -> server((level, player) ->
                    ComputerTests.type((PcCaseBlockEntity) level.getBlockEntity(SECOND), "net test 5\r"))),
            new Step(400, () -> ClientAccess.openTerminal(SECOND)),
            photo("net_test"),
            new Step(20, () -> Minecraft.getInstance().stop()));

    private static final BlockPos SET = CASE.west(2), OLD = CASE.west(4);

    private static final List<Step> TV = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                PcCaseBlockEntity computer = TestComputer.build(level, CASE, Direction.NORTH, true);
                level.removeBlock(MONITOR, false);
                level.setBlockAndUpdate(SET, Registry.TV_COLOR.get().defaultBlockState());
                level.setBlockAndUpdate(OLD, Registry.TV_WOODEN.get().defaultBlockState());
                TestPower.connect(level, OLD, Direction.NORTH, OLD);
                TestPower.plugIn(level, OLD, Direction.NORTH, 1, SET);
                hold(player, Registry.AV_CABLE.toStack());
                look(level, player, BACK, at(SET, new Vec3(0.5, 0.2, 0.95)));
            })),
            new Step(40, () -> server((level, player) -> computer(level).togglePower(player))),
            new Step(5, () -> shoot("tv_cable_set")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> look(level, player, BACK, back(level, 7)))),
            new Step(5, () -> shoot("tv_cable_case")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> {
                hold(player, ItemStack.EMPTY);
                look(level, player, new Vec3(-0.4, -58.7, 3.0), at(SET, new Vec3(1.3, 0.2, 0.95)));
            })),
            new Step(5, () -> shoot("tv_back")),
            new Step(20, () -> server((level, player) -> look(level, player, at(SET, new Vec3(0.7, 0.9, -0.9)), at(SET, new Vec3(13 / 16.0, 2.2 / 16, 0.05))))),
            new Step(5, () -> shoot("tv_power")),
            new Step(60, StepsDemo::click),
            new Step(5, () -> shoot("tv_snow")),
            new Step(20, () -> server((level, player) -> look(level, player, at(SET, new Vec3(0.7, 0.9, -0.9)), at(SET, new Vec3(4 / 16.0, 2.2 / 16, 0.05))))),
            new Step(8, StepsDemo::click),
            new Step(5, () -> shoot("tv_input")),
            whenShown("Hard disk", () -> server((level, player) -> {
                ((tactcraft.mod.tv.TvBlockEntity) level.getBlockEntity(OLD)).press(tactcraft.mod.tv.TvKey.POWER, player);
                look(level, player, at(SET, new Vec3(0.2, 1.5, -2.6)), at(SET, new Vec3(0.1, 0.45, 0)));
            })),
            new Step(40, () -> { }),
            new Step(5, () -> shoot("tv_both")),
            new Step(20, () -> server((level, player) -> {
                hold(player, TestPower.cells(Registry.TV_REMOTE.toStack(), "alkaline_aaa", 1));
                look(level, player, at(SET, new Vec3(0.3, 0.9, -1.7)), at(SET, new Vec3(0.3, 0.5, 0)));
            })),
            new Step(20, () -> {
                ClientAccess.openTvRemote(false);
                moveMouse(1165, 562);
            }),
            new Step(10, () -> server((level, player) ->
                    ((tactcraft.mod.tv.TvRemoteItem) player.getMainHandItem().getItem()).press(player, player.getMainHandItem(), tactcraft.mod.tv.TvKey.VOLUME_UP))),
            new Step(5, () -> shoot("tv_remote")),
            new Step(20, () -> ClientAccess.openTerminal(CASE)),
            new Step(5, () -> shoot("tv_terminal")),
            new Step(20, () -> Minecraft.getInstance().stop()));

    /** Consoles: 1 is at a wooden set, 2 at a colour set. */
    private static final BlockPos GAME = CASE, GAME_SET = CASE.west(2);

    private static tactcraft.mod.console.ConsoleBlockEntity console(net.minecraft.server.level.ServerLevel level) {
        return (tactcraft.mod.console.ConsoleBlockEntity) level.getBlockEntity(GAME);
    }

    /** Presses buttons of a gamepad for so many ticks. */
    private static Step pad(int gamepad, int ticks, int buttons) {
        return new Step(ticks, () -> server((level, player) -> {
            var uuid = console(level).hand(gamepad);
            if (uuid == null) {
                throw new IllegalStateException("nobody has gamepad " + gamepad);
            }
            console(level).press(player, (byte) buttons, true);
        }));
    }

    private static final List<Step> CONSOLE = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                level.setBlockAndUpdate(GAME, Registry.CONSOLE.get().defaultBlockState());
                level.setBlockAndUpdate(GAME_SET, Registry.TV_WOODEN.get().defaultBlockState());
                TestPower.connect(level, GAME_SET.west(2), Direction.NORTH, GAME_SET);
                TestPower.plugIn(level, GAME_SET.west(2), Direction.NORTH, 1, GAME);
                hold(player, Registry.TV_ANTENNA_CABLE.toStack());
                look(level, player, BACK, at(GAME_SET, new Vec3(0.5, 0.31, 0.95)));
            })),
            new Step(40, () -> { }),
            new Step(5, () -> shoot("console_cable_set")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> look(level, player, BACK, at(GAME, new Vec3(4.5 / 16, 2.0 / 16, 13 / 16.0))))),
            new Step(5, () -> shoot("console_cable")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> {
                hold(player, ItemStack.EMPTY);
                look(level, player, new Vec3(-0.4, -58.7, 3.0), at(GAME_SET, new Vec3(1.3, 0.2, 0.95)));
            })),
            new Step(5, () -> shoot("console_back")),
            new Step(20, () -> server((level, player) -> {
                hold(player, Registry.CONSOLE_GAMEPAD.toStack(2));
                look(level, player, at(GAME, new Vec3(0.9, 1.1, -1.1)), at(GAME, new Vec3(0.5, 0.2, 0.4)));
            })),
            new Step(10, StepsDemo::click),
            new Step(5, () -> shoot("console_gamepad")),
            new Step(10, StepsDemo::click),
            new Step(10, () -> server((level, player) -> hold(player, Registry.CARTRIDGE_SNAKE.toStack()))),
            new Step(5, () -> shoot("console_cartridge")),
            new Step(20, StepsDemo::click),
            new Step(10, () -> server((level, player) -> hold(player, ItemStack.EMPTY))),
            new Step(10, () -> server((level, player) -> look(level, player, at(GAME, new Vec3(0.9, 0.9, -0.9)), at(GAME, new Vec3(12.1 / 16, 2.5 / 16, 2.6 / 16))))),
            new Step(20, () -> { }),
            new Step(5, () -> shoot("console_power")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> {
                var tv = (tactcraft.mod.tv.TvBlockEntity) level.getBlockEntity(GAME_SET);
                tv.press(tactcraft.mod.tv.TvKey.POWER, player);
                look(level, player, at(GAME_SET, new Vec3(0.6, 0.9, -1)), at(GAME_SET, new Vec3(3.3 / 16, (11 - 1.2) / 16, 1 / 16.0)));
            })),
            new Step(20, () -> { }),
            new Step(5, () -> shoot("console_channel")),
            new Step(20, StepsDemo::click),
            new Step(40, () -> server((level, player) -> look(level, player, at(GAME_SET, new Vec3(1.1, 1.3, -2.0)), at(GAME_SET, new Vec3(1.1, 0.4, 0))))),
            new Step(5, () -> shoot("console_title")),
            new Step(20, () -> server((level, player) -> console(level).play(player))),
            new Step(20, () -> { }),
            pad(0, 4, 8), pad(0, 24, 0), pad(0, 3, 16), pad(0, 9, 0),
            new Step(1, () -> heardGame()),
            new Step(5, () -> shoot("console_play")),
            new Step(1, () -> tactcraft.mod.ClientConfig.CRT.set(false)),
            new Step(5, () -> shoot("console_sharp")),
            new Step(1, () -> tactcraft.mod.ClientConfig.CRT.set(true)),
            new Step(20, () -> Minecraft.getInstance().player.closeContainer()),
            new Step(20, () -> server((level, player) -> {
                // The other way: a colour set and the cable with three plugs
                level.destroyBlock(GAME_SET, false);
                level.setBlockAndUpdate(GAME_SET, Registry.TV_COLOR.get().defaultBlockState());
                TestPower.unplug(level, GAME_SET.west(2), Direction.NORTH, 0);
                TestPower.plugIn(level, GAME_SET.west(2), Direction.NORTH, 0, GAME_SET);
                hold(player, Registry.AV_CABLE.toStack());
                tactcraft.mod.tv.AvCables.use(player, player.getMainHandItem(), console(level), -1);
                look(level, player, BACK, at(GAME_SET, new Vec3(0.5, 0.31, 0.95)));
            })),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> {
                var tv = (tactcraft.mod.tv.TvBlockEntity) level.getBlockEntity(GAME_SET);
                tv.press(tactcraft.mod.tv.TvKey.POWER, player);
                tv.press(tactcraft.mod.tv.TvKey.INPUT, player);
                console(level).reset();
                look(level, player, new Vec3(-0.4, -58.7, 3.0), at(GAME_SET, new Vec3(1.3, 0.2, 0.95)));
            })),
            new Step(5, () -> shoot("console_back_rca")),
            new Step(40, () -> server((level, player) -> {
                hold(player, ItemStack.EMPTY);
                look(level, player, at(GAME_SET, new Vec3(1.1, 1.3, -2.0)), at(GAME_SET, new Vec3(1.1, 0.4, 0)));
            })),
            new Step(5, () -> shoot("console_colour")),
            new Step(5, () -> heardGame()),
            new Step(20, () -> Minecraft.getInstance().stop()));

    /** Between the computer and the set stands the console; the programmer and the eraser are on the other side. */
    private static final BlockPos BURNER = CASE.east(4), ERASER = CASE.east(5), KIT_CONSOLE = CASE.west(2), KIT_SET = CASE.west(4);

    private static final List<Step> KIT = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                PcCaseBlockEntity pc = TestComputer.build(level, CASE, Direction.NORTH, true);
                pc.parts().setStackInSlot(9, ItemStack.EMPTY);
                pc.parts().setStackInSlot(14, ItemStack.EMPTY);
                TestComputer.put(pc, 9, Registry.CARD_PARALLEL);
                TestComputer.put(pc, 11, Registry.CARD_PARALLEL);
                TestComputer.put(pc, CaseInventory.FIRST_FLOPPY, Registry.FLOPPY_FREEDOS);
                level.setBlockAndUpdate(BURNER, Registry.CHIP_PROGRAMMER.get().defaultBlockState());
                level.setBlockAndUpdate(ERASER, Registry.ERASER.get().defaultBlockState());
                level.setBlockAndUpdate(KIT_CONSOLE, Registry.CONSOLE.get().defaultBlockState());
                level.setBlockAndUpdate(KIT_SET, Registry.TV_WOODEN.get().defaultBlockState());
                TestPower.connect(level, BURNER.east(2), Direction.NORTH, BURNER);
                TestPower.plugIn(level, BURNER.east(2), Direction.NORTH, 1, ERASER);
                TestPower.connect(level, KIT_SET.west(2), Direction.NORTH, KIT_SET);
                TestPower.plugIn(level, KIT_SET.west(2), Direction.NORTH, 1, KIT_CONSOLE);
            })),
            new Step(20, () -> server((level, player) -> {
                hold(player, Registry.CARTRIDGE_DEV.toStack());
                look(level, player, at(KIT_CONSOLE, new Vec3(0.9, 1.1, -1.1)), at(KIT_CONSOLE, new Vec3(0.5, 0.2, 0.4)));
            })),
            new Step(5, () -> shoot("kit_cartridge")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> {
                hold(player, Registry.TV_ANTENNA_CABLE.toStack());
                var console = (tactcraft.mod.console.ConsoleBlockEntity) level.getBlockEntity(KIT_CONSOLE);
                ComputerTests.click(player, KIT_SET, Direction.WEST, 0.3);
                tactcraft.mod.tv.AvCables.use(player, player.getMainHandItem(), console, -1);
                console.togglePower();
                var tv = (tactcraft.mod.tv.TvBlockEntity) level.getBlockEntity(KIT_SET);
                tv.press(tactcraft.mod.tv.TvKey.POWER, player);
                tv.press(tactcraft.mod.tv.TvKey.CHANNEL_3, player);
                hold(player, Registry.PARALLEL_CABLE.toStack(2));
                look(level, player, BACK, at(KIT_CONSOLE, new Vec3(8 / 16.0, 5 / 16.0, 9.4 / 16)));
            })),
            new Step(5, () -> shoot("kit_cable")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> look(level, player, at(CASE, new Vec3(0.1, 0.9, 2.3)), back(level, 9)))),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> look(level, player, at(BURNER, new Vec3(0.2, 0.9, 2.3)), at(BURNER, new Vec3(0.5, 0.1, 13.9 / 16))))),
            new Step(5, () -> shoot("kit_programmer_cable")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> look(level, player, at(CASE, new Vec3(0.1, 0.9, 2.3)), back(level, 11)))),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> {
                hold(player, Registry.EPROM_BLANK.toStack(16));
                computer(level).togglePower(player);
                look(level, player, at(CASE, new Vec3(-0.6, 1.4, 2.9)), at(CASE, new Vec3(-0.3, 0.2, 0.8)));
            })),
            new Step(5, () -> shoot("kit_back")),
            new Step(20, () -> server((level, player) -> look(level, player, at(BURNER, new Vec3(0.9, 0.9, -0.9)), at(BURNER, new Vec3(0.5, 0.1, 0.5))))),
            new Step(5, () -> shoot("kit_chips")),
            new Step(20, StepsDemo::click),
            whenShown("Press any key", () -> server((level, player) -> ComputerTests.type(computer(level), 0x01, 0x81))),
            whenShown("A:\\>", () -> server((level, player) -> TestComputer.put(computer(level), CaseInventory.FIRST_FLOPPY, Registry.FLOPPY_GAMEDEV))),
            new Step(20, () -> server((level, player) -> ComputerTests.type(computer(level), "try snake\r"))),
            whenShown("on the cartridge", () -> server((level, player) -> {
                hold(player, ItemStack.EMPTY);
                look(level, player, at(KIT_CONSOLE, new Vec3(0.2, 1.4, -2.6)), at(KIT_CONSOLE, new Vec3(0.2, 0.5, 0)));
                ComputerTests.type(computer(level), "burn snake 9\r");
            })),
            new Step(60, () -> { }),
            new Step(5, () -> shoot("kit_try")),
            whenShown("2 of 9", () -> server((level, player) -> look(level, player, at(BURNER, new Vec3(1.1, 0.9, -1.0)), at(BURNER, new Vec3(0.8, 0.1, 0.5))))),
            new Step(20, () -> { }),
            new Step(5, () -> shoot("kit_burn")),
            new Step(20, () -> ClientAccess.openTerminal(CASE)),
            new Step(5, () -> shoot("kit_terminal")),
            new Step(20, () -> Minecraft.getInstance().player.closeContainer()),
            new Step(20, () -> server((level, player) -> {
                ItemStack chips = Registry.EPROM_WRITTEN.toStack(3);
                chips.set(Registry.GAME.get(), new tactcraft.mod.console.WrittenGame("0".repeat(32), "OLD", false));
                hold(player, chips);
                look(level, player, at(ERASER, new Vec3(0.9, 0.9, -0.9)), at(ERASER, new Vec3(0.5, 0.1, 0.5)));
            })),
            new Step(20, StepsDemo::click),
            new Step(5, () -> shoot("kit_eraser")),
            new Step(20, StepsDemo::click),
            new Step(5, () -> shoot("kit_eraser_on")),
            new Step(20, () -> Minecraft.getInstance().stop()));

    /** The sun over a house, as it goes to the printer: one ink for each of 32 x 32 dots. */
    private static int picture(int x, int y) {
        int sun = (x - 25) * (x - 25) + (y - 6) * (y - 6);
        if (sun <= 16) {
            return 4;
        } else if (y >= 26) {
            return 6;
        } else if (x >= 6 && x < 22 && y >= 14) {
            return x >= 12 && x < 16 && y >= 19 ? 7 : x >= 17 && x < 20 && y >= 17 && y < 20 ? 4 : 5;
        } else if (y >= 6 && y < 14 && Math.abs(2 * x - 27) <= 2 * (y - 5) + 3) {
            return 1;
        }
        return x == 0 || y == 0 || x == 31 ? 2 : (x + y) % 2 == 0 ? 2 : 0;
    }

    private static void print(tactcraft.mod.printer.PrinterBlockEntity printer, int scale, String name) {
        StringBuilder out = new StringBuilder("\u001B@\u001BA\u0008");
        for (int strip = 0; strip < 4 * scale; strip++) {
            for (int ink : new int[] {1, 2, 4}) {
                out.append("\u001Br").append((char) ink).append("\u001B*\u0005").append((char) (32 * scale)).append('\0');
                for (int x = 0; x < 32 * scale; x++) {
                    int pins = 0;
                    for (int pin = 0; pin < 8; pin++) {
                        pins |= (picture(x / scale, (strip * 8 + pin) / scale) & ink) != 0 ? 0x80 >> pin : 0;
                    }
                    out.append((char) pins);
                }
                out.append('\r');
            }
            out.append('\n');
        }
        for (char c : out.append("\u001B2").append(name).append('\f').toString().toCharArray()) {
            printer.link().write(c, tactcraft.emulator.ParallelDevice.STROBE, 0);
            printer.link().write(c, 0, 0);
        }
    }

    private static final BlockPos LABELER = CASE.east(2);

    private static tactcraft.mod.printer.PrinterBlockEntity labeler(ServerLevel level) { return (tactcraft.mod.printer.PrinterBlockEntity) level.getBlockEntity(LABELER); }

    private static ItemStack withSticker(ServerPlayer player, ItemStack cartridge) {
        cartridge.set(Registry.STICKER.get(), tactcraft.mod.printer.Sticker.of(player.getInventory().items.stream()
                .filter(stack -> stack.is(Registry.LABEL_PRINTED.get())).findFirst().orElseThrow()));
        return cartridge;
    }

    private static final BlockPos NOTEBOOK = new BlockPos(0, -60, 2);

    private static final List<Step> CHARGE = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                tactcraft.mod.palmtop.PalmtopBlockEntity palmtop = MobileTests.place(level, NOTEBOOK, Registry.PALMTOP, Direction.NORTH);
                palmtop.togglePower(player);
                hold(player, ItemStack.EMPTY);
                look(level, player, at(NOTEBOOK, new Vec3(1.5, 0.35, 0.5)), at(NOTEBOOK, new Vec3(0.94, 0.04, 0.68)));
            })),
            new Step(40, () -> shoot("palmtop_open_jack")),
            new Step(20, () -> server((level, player) -> {
                TestPower.connect(level, NOTEBOOK, Direction.NORTH, NOTEBOOK);
                look(level, player, at(NOTEBOOK, new Vec3(2.1, 1.1, -0.6)), at(NOTEBOOK, new Vec3(0.9, 0.15, 0.8)));
            })),
            new Step(160, () -> shoot("palmtop_charging")),
            new Step(20, () -> server((level, player) -> look(level, player, at(NOTEBOOK, new Vec3(1.5, 0.35, 0.5)), at(NOTEBOOK, new Vec3(0.94, 0.04, 0.68))))),
            new Step(10, () -> shoot("palmtop_jack")),
            new Step(5, () -> Minecraft.getInstance().stop()));

    /** The power buttons of the modems, and the analyser used with the mouse. */
    /** Each antenna on top of a radio modem, the last one on the ground. */
    private static final List<Step> ANTENNAS = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                var kinds = List.of(Registry.ANTENNA_WHIP, Registry.ANTENNA_YAGI, Registry.ANTENNA_WIRE, Registry.CELL_ANTENNA_OMNI, Registry.CELL_ANTENNA_SECTOR);
                for (int i = 0; i <= kinds.size(); i++) {
                    BlockPos at = NOTEBOOK.east(4 - 2 * i);
                    if (i < kinds.size()) {
                        level.setBlockAndUpdate(at, Registry.RADIO_MODEM.get().defaultBlockState());
                        level.setBlockAndUpdate(at.above(), Block.updateFromNeighbourShapes(kinds.get(i).get().defaultBlockState(), level, at.above()));
                    } else {
                        level.setBlockAndUpdate(at, Registry.ANTENNA_WHIP.get().defaultBlockState());
                    }
                }
                hold(player, ItemStack.EMPTY);
                look(level, player, at(NOTEBOOK, new Vec3(-0.5, 2, -6)), at(NOTEBOOK, new Vec3(-0.5, 0.8, 0.5)));
            })),
            new Step(60, () -> shoot("antennas")),
            new Step(5, () -> server((level, player) -> look(level, player, at(NOTEBOOK.east(4), new Vec3(-0.9, 1.6, -1.6)), at(NOTEBOOK.east(4), new Vec3(-0.2, 0.9, 0.5))))),
            new Step(30, () -> shoot("antennas_near")),
            new Step(5, () -> Minecraft.getInstance().stop()));

    private static final List<Step> POWER_BUTTONS = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                level.setBlockAndUpdate(NOTEBOOK, Registry.RADIO_MODEM.get().defaultBlockState());
                level.setBlockAndUpdate(NOTEBOOK.west(), Registry.PHONE_MODEM.get().defaultBlockState());
                level.setBlockAndUpdate(NOTEBOOK.east(3), Registry.ANALYZER.get().defaultBlockState());
                TestPower.connect(level, NOTEBOOK, Direction.NORTH, NOTEBOOK);
                TestPower.plugIn(level, NOTEBOOK, Direction.NORTH, 1, NOTEBOOK.west());
                TestPower.connect(level, NOTEBOOK.east(3), Direction.NORTH, NOTEBOOK.east(3));
                hold(player, ItemStack.EMPTY);
                look(level, player, at(NOTEBOOK, new Vec3(0.1, 0.9, -0.9)), at(NOTEBOOK, new Vec3(12.6 / 16, 1.9 / 16, 2.3 / 16)));
            })),
            new Step(60, () -> shoot("modem_button")),
            new Step(10, StepsDemo::click),
            new Step(20, () -> shoot("modem_off")),
            new Step(30, () -> server((level, player) -> look(level, player, at(NOTEBOOK.east(3), new Vec3(0.5, 0.9, -1.2)), at(NOTEBOOK.east(3), new Vec3(0.5, 0.45, 0))))),
            new Step(20, StepsDemo::click),
            // The button that opened it comes up, in the middle of the screen
            new Step(20, () -> mouse(0.5, 0, false)),
            new Step(5, () -> shoot("analyzer_opened")),
            new Step(20, () -> mouse(0.3, 0, true)),
            new Step(5, () -> shoot("analyzer_chosen")),
            new Step(5, () -> Minecraft.getInstance().player.closeContainer()),
            new Step(5, () -> Minecraft.getInstance().setScreen(null)),
            new Step(20, StepsDemo::click),
            new Step(20, () -> mouse(0.5, 0, false)),
            new Step(5, () -> shoot("analyzer_again")),
            new Step(5, () -> Minecraft.getInstance().stop()));

    /** @param place across the window @param down whether the button also goes down there */
    private static void mouse(double place, int button, boolean down) {
        var screen = Minecraft.getInstance().screen;
        double x = screen.width * place, y = screen.height * 0.3;
        if (down) {
            screen.mouseClicked(x, y, button);
        }
        screen.mouseReleased(x, y, button);
    }

    /** The backs of the devices that run on an adapter. */
    private static final List<Step> ADAPTERS = adapters();

    private static List<Step> adapters() {
        List<Step> steps = new java.util.ArrayList<>();
        List<net.neoforged.neoforge.registries.DeferredBlock<?>> blocks = List.of(Registry.RADIO_MODEM, Registry.NETWORK_HUB, Registry.NETWORK_SWITCH,
                Registry.CONSOLE, Registry.SPEAKERS, Registry.ENDER_ARCHIVE);
        for (int i = 0; i < blocks.size(); i++) {
            var block = blocks.get(i);
            BlockPos pos = NOTEBOOK.east(5 * i);
            steps.add(new Step(i == 0 ? 60 : 10, () -> server((level, player) -> {
                level.setDayTime(6000);
                level.setBlockAndUpdate(pos, block.get().defaultBlockState());
                TestPower.connect(level, pos, Direction.SOUTH, pos);
                hold(player, ItemStack.EMPTY);
                double y = block == Registry.ENDER_ARCHIVE ? 0.45 : 0.12;
                look(level, player, at(pos, new Vec3(0.75, y + 0.6, 2.1)), at(pos, new Vec3(0.45, y, 0.8)));
            })));
            steps.add(new Step(50, () -> shoot("adapter_" + block.getId().getPath())));
        }
        steps.add(new Step(5, () -> Minecraft.getInstance().stop()));
        return steps;
    }

    /** A click with the real mouse on the display of the palmtop, at a character. */
    private static void tap(int column, int row) {
        var screen = Minecraft.getInstance().screen;
        int height = Math.min(screen.height - 16, (screen.width - 16 - 12 - 76) * 3 / 4), width = height * 4 / 3;
        double x = (screen.width - width - 12 - 76) / 2 + (column + 0.5) * width / 80, y = (screen.height - height) / 2 + (row + 0.5) * height / 25;
        screen.mouseClicked(x, y, 0);
        screen.mouseReleased(x, y, 0);
    }

    private static final List<Step> NOTEBOOK_WINDOWS = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                tactcraft.mod.palmtop.PalmtopBlockEntity palmtop = MobileTests.place(level, NOTEBOOK, Registry.PALMTOP, Direction.NORTH);
                palmtop.togglePower(player);
                hold(player, Registry.MEMORY_CARD_POCKET.toStack());
                ComputerTests.click(player, NOTEBOOK, Direction.UP, 0.1);
                look(level, player, at(NOTEBOOK, new Vec3(0.5, 0.75, -0.5)), at(NOTEBOOK, new Vec3(0.5, 0.25, 0.6)));
            })),
            new Step(300, () -> server((level, player) -> ComputerTests.type((tactcraft.mod.palmtop.PalmtopBlockEntity) level.getBlockEntity(NOTEBOOK), "a:\rinstall\r"))),
            new Step(260, () -> shoot("notebook")),
            new Step(5, () -> server((level, player) -> ComputerTests.type((tactcraft.mod.palmtop.PalmtopBlockEntity) level.getBlockEntity(NOTEBOOK), "c:\rvikna\r"))),
            new Step(300, () -> { }),
            new Step(20, () -> ClientAccess.openTerminal(NOTEBOOK)),
            new Step(20, () -> shoot("notebook_desktop")),
            new Step(20, () -> tap(73, 4)),
            new Step(60, () -> shoot("notebook_dates")),
            new Step(5, () -> Minecraft.getInstance().stop()));

    private static final List<Step> LABELS = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                TestComputer.build(level, CASE, Direction.NORTH, true);
                level.setBlockAndUpdate(LABELER, Registry.PRINTER.get().defaultBlockState());
                level.setBlockAndUpdate(KIT_CONSOLE, Registry.CONSOLE.get().defaultBlockState());
                TestPower.connect(level, LABELER.east(2), Direction.NORTH, LABELER);
                hold(player, Registry.PRINTER_RIBBON_COLOUR.toStack());
                look(level, player, at(LABELER, new Vec3(0.8, 1.2, -1.1)), at(LABELER, new Vec3(0.5, 0.3, 0.5)));
            })),
            new Step(5, () -> shoot("label_ribbon")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> hold(player, Registry.LABEL_BLANK.toStack(16)))),
            new Step(5, () -> shoot("label_blank")),
            new Step(30, StepsDemo::click),
            new Step(260, () -> server((level, player) -> {
                hold(player, ItemStack.EMPTY);
                print(labeler(level), 1, "Sunny house");
                print(labeler(level), 1, "Sunny house");
            })),
            new Step(20, StepsDemo::click),
            new Step(5, () -> shoot("label_sticker")),
            new Step(20, () -> server((level, player) -> {
                ItemStack large = withSticker(player, Registry.CARTRIDGE_BRICKS.toStack()), pocket = withSticker(player, Registry.POCKET_CARTRIDGE_WRITTEN.toStack());
                player.getInventory().add(large);
                player.getInventory().add(pocket);
                player.getInventory().selected = 1;
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(1));
                look(level, player, at(KIT_CONSOLE, new Vec3(0.9, 1.1, -1.1)), at(KIT_CONSOLE, new Vec3(0.5, 0.2, 0.4)));
            })),
            new Step(5, () -> shoot("label_cartridge")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> look(level, player, at(KIT_CONSOLE, new Vec3(0.7, 0.9, -0.6)), at(KIT_CONSOLE, new Vec3(0.5, 0.3, 0.5))))),
            new Step(5, () -> shoot("label_console")),
            new Step(300, () -> server((level, player) -> {
                hold(player, Registry.PRINTER_PAPER.toStack());
                player.getInventory().selected = 0;
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(0));
                player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PRINTER_PAPER.toStack());
                look(level, player, at(LABELER, new Vec3(0.8, 1.2, -1.1)), at(LABELER, new Vec3(0.5, 0.3, 0.5)));
                ComputerTests.click(player, LABELER, Direction.UP, 0.2);
                hold(player, ItemStack.EMPTY);
                print(labeler(level), 2, "A picture on paper");
            })),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> look(level, player, at(LABELER, new Vec3(0.8, 1.6, -1.1)), at(LABELER, new Vec3(0.5, 3, -3))))),
            new Step(20, () -> Minecraft.getInstance().gameMode.useItem(Minecraft.getInstance().player, InteractionHand.MAIN_HAND)),
            new Step(5, () -> shoot("label_paper")),
            new Step(20, () -> Minecraft.getInstance().stop()));

    /** Whether the sound of the game got as far as the mixer. */
    private static void heardGame() {
        try {
            var games = Class.forName("tactcraft.mod.client.ConsoleGames").getDeclaredField("GAMES");
            games.setAccessible(true);
            for (Object game : ((java.util.Map<?, ?>) games.get(null)).values()) {
                var sound = game.getClass().getDeclaredField("sound");
                sound.setAccessible(true);
                var take = sound.getType().getDeclaredMethod("take", float[].class);
                take.setAccessible(true);
                float[] heard = new float[4000];
                take.invoke(sound.get(game), (Object) heard);
                float most = 0;
                for (float sample : heard) {
                    most = Math.max(most, Math.abs(sample));
                }
                tactcraft.mod.TactCraft.LOG.info("Heard the game: {}", most);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The other player of the pictures with the cable; this side answers for their computer. */
    private static PocketTests.Client friend;

    private static void callFriend(ServerLevel level) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Friend"), false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        friend = new PocketTests.Client(player);
        ItemStack console = Registry.POCKET.toStack();
        if (TestPower.exists()) {
            TestPower.cells(console, "alkaline", 1);
        }
        console.set(net.minecraft.core.component.DataComponents.CONTAINER,
                net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(Registry.POCKET_CARTRIDGE_TENNIS.toStack())));
        player.setItemInHand(InteractionHand.OFF_HAND, console);
        player.teleportTo(level, 0.5, -60, 3.5, 180, 15);
        player.setYHeadRot(180);
        player.setYBodyRot(180);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) -> friend.receive());
    }

    /** As the right mouse button does without a block: on a player, or with what is in the hands. */
    private static void useItem() {
        Minecraft mc = Minecraft.getInstance();
        mc.gameRenderer.pick(1);
        if (mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit
                && mc.gameMode.interact(mc.player, hit.getEntity(), InteractionHand.MAIN_HAND).consumesAction()) {
            return;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            if (!mc.player.getItemInHand(hand).isEmpty() && mc.gameMode.useItem(mc.player, hand).consumesAction()) {
                return;
            }
        }
    }

    /** Holds a key of the real keyboard down for some ticks. */
    private static Step hold(int key, int ticks) {
        return new Step(ticks, () -> Minecraft.getInstance().screen.keyPressed(key, 0, 0));
    }

    private static Step release(int key, int ticks) {
        return new Step(ticks, () -> Minecraft.getInstance().screen.keyReleased(key, 0, 0));
    }

    private static final int ENTER = 257, DOWN = 264, UP = 265, KEY_X = 88;

    private static final List<Step> POCKET = List.of(
            new Step(40, () -> server((level, player) -> {
                level.setDayTime(6000);
                ItemStack console = Registry.POCKET.toStack();
                if (TestPower.exists()) {
                    TestPower.cells(console, "alkaline", 1);
                }
                hold(player, Registry.POCKET_CARTRIDGE_SNAKE.toStack());
                player.setItemInHand(InteractionHand.OFF_HAND, console);
                look(level, player, new Vec3(0.5, -58.4, 0.5), new Vec3(0.5, -59.3, 3.5));
            })),
            new Step(5, () -> shoot("pocket_cartridge")),
            new Step(20, StepsDemo::useItem),
            new Step(20, StepsDemo::useItem),
            new Step(20, () -> { }),
            new Step(5, () -> shoot("pocket_boot")),
            new Step(100, () -> { }),
            new Step(5, () -> shoot("pocket_title")),
            hold(ENTER, 5), release(ENTER, 5), hold(ENTER, 5), release(ENTER, 25), hold(DOWN, 5), release(DOWN, 12),
            new Step(1, () -> heardGame()),
            new Step(5, () -> shoot("pocket_play")),
            new Step(20, () -> Minecraft.getInstance().screen.onClose()),
            new Step(20, () -> server((level, player) -> player.getOffhandItem().use(level, player, InteractionHand.OFF_HAND))),
            new Step(5, () -> shoot("pocket_again")),
            new Step(20, () -> Minecraft.getInstance().screen.onClose()),
            new Step(20, () -> server((level, player) -> {
                ItemStack console = player.getOffhandItem();
                hold(player, Registry.POCKET_CARTRIDGE_TENNIS.toStack());
                player.setItemInHand(InteractionHand.OFF_HAND, console);
                player.getMainHandItem().use(level, player, InteractionHand.MAIN_HAND);
                hold(player, Registry.LINK_CABLE.toStack());
                player.setItemInHand(InteractionHand.OFF_HAND, console);
                callFriend(level);
                look(level, player, new Vec3(0.5, -58.4, 0.9), new Vec3(0.5, -59.2, 3.5));
            })),
            new Step(5, () -> shoot("pocket_friend")),
            new Step(20, StepsDemo::useItem),
            new Step(5, () -> shoot("pocket_cable")),
            new Step(20, () -> server((level, player) -> player.getOffhandItem().use(level, player, InteractionHand.OFF_HAND))),
            new Step(5, () -> shoot("pocket_waiting")),
            new Step(130, () -> server((level, player) -> PocketTests.play(friend.player))),
            hold(ENTER, 5), release(ENTER, 5), hold(DOWN, 4), release(DOWN, 5), hold(DOWN, 4), release(DOWN, 5),
            new Step(5, () -> shoot("pocket_menu")),
            hold(ENTER, 5), release(ENTER, 40),
            hold(UP, 12), release(UP, 5),
            new Step(5, () -> shoot("pocket_two")),
            new Step(5, () -> server((level, player) -> org.slf4j.LoggerFactory.getLogger("Heard").info("friend: {} ticks, together {}", friend.ticks,
                    tactcraft.mod.pocket.Pockets.isPlayingTogether(player)))),
            new Step(40, () -> server((level, player) -> friend.close())),
            new Step(5, () -> shoot("pocket_wait_again")));

    private static final List<Step> COLOUR = List.of(
            new Step(40, () -> server((level, player) -> {
                level.setDayTime(6000);
                ItemStack console = Registry.POCKET_COLOUR.toStack();
                if (TestPower.exists()) {
                    TestPower.cells(console, "alkaline", 1);
                }
                hold(player, Registry.POCKET_CARTRIDGE_MINES.toStack());
                player.setItemInHand(InteractionHand.OFF_HAND, console);
                look(level, player, new Vec3(0.5, -58.4, 0.9), new Vec3(0.5, -59.2, 3.5));
            })),
            new Step(20, StepsDemo::useItem),
            new Step(24, StepsDemo::useItem),
            new Step(5, () -> shoot("colour_boot")),
            new Step(100, () -> { }),
            hold(ENTER, 5), release(ENTER, 5), hold(ENTER, 5), release(ENTER, 25), hold(DOWN, 5), release(DOWN, 12), hold(KEY_X, 5), release(KEY_X, 20),
            new Step(5, () -> shoot("colour_mines")),
            new Step(20, () -> Minecraft.getInstance().screen.onClose()),
            new Step(20, () -> server((level, player) -> {
                ItemStack console = player.getOffhandItem();
                hold(player, Registry.POCKET_CARTRIDGE_TENNIS.toStack());
                player.setItemInHand(InteractionHand.OFF_HAND, console);
                player.getMainHandItem().use(level, player, InteractionHand.MAIN_HAND);
                hold(player, Registry.LINK_CABLE.toStack());
                player.setItemInHand(InteractionHand.OFF_HAND, console);
                callFriend(level);
                look(level, player, new Vec3(0.5, -58.4, 0.9), new Vec3(0.5, -59.2, 3.5));
            })),
            new Step(20, StepsDemo::useItem),
            new Step(20, () -> server((level, player) -> player.getOffhandItem().use(level, player, InteractionHand.OFF_HAND))),
            new Step(5, () -> shoot("colour_waiting")),
            new Step(130, () -> server((level, player) -> PocketTests.play(friend.player))),
            hold(ENTER, 5), release(ENTER, 5), hold(DOWN, 4), release(DOWN, 5), hold(DOWN, 4), release(DOWN, 5),
            hold(ENTER, 5), release(ENTER, 40),
            hold(UP, 12), release(UP, 5),
            new Step(5, () -> shoot("colour_two")));

    private static final BlockPos SPEAKERS = CASE.west();

    /** What the client heard, although nobody listens to its sound engine here. */
    private static void hear(String what) {
        try {
            var outputs = Class.forName("tactcraft.mod.client.CardSounds").getDeclaredField("OUTPUTS");
            outputs.setAccessible(true);
            for (Object output : ((java.util.Map<?, ?>) outputs.get(null)).values()) {
                var mixer = output.getClass().getDeclaredField("mixer");
                mixer.setAccessible(true);
                float[] heard = new float[tactcraft.mod.client.CardMixer.RATE];
                ((tactcraft.mod.client.CardMixer) mixer.get(output)).render(heard);
                double sum = 0;
                for (float sample : heard) {
                    sum += sample * sample;
                }
                tactcraft.mod.TactCraft.LOG.info("Heard {}: {}", what, Math.sqrt(sum / heard.length));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final List<Step> SOUND = List.of(
            new Step(60, () -> server((level, player) -> {
                level.setDayTime(6000);
                PcCaseBlockEntity computer = TestComputer.build(level, CASE, Direction.NORTH, true);
                TestComputer.put(computer, 10, Registry.CARD_SOUND);
                computer.parts().setStackInSlot(9, ItemStack.EMPTY);
                computer.parts().setStackInSlot(14, ItemStack.EMPTY);  // an empty disk would start the installer
                TestComputer.put(computer, tactcraft.mod.computer.CaseInventory.FIRST_DRIVE + 1, Registry.FLOPPY_DRIVE_360K);
                TestComputer.put(computer, tactcraft.mod.computer.CaseInventory.FIRST_FLOPPY, Registry.FLOPPY_FREEDOS);
                TestComputer.put(computer, tactcraft.mod.computer.CaseInventory.FIRST_FLOPPY + 1, Registry.FLOPPY_SOUND);
                level.setBlockAndUpdate(SPEAKERS, Registry.SPEAKERS.get().defaultBlockState());
                TestPower.connect(level, SPEAKERS.west(3), Direction.NORTH, SPEAKERS);
                hold(player, Registry.AUDIO_CABLE.toStack());
                look(level, player, BACK, at(SPEAKERS, new Vec3(0.2, 0.3, 0.75)));
            })),
            new Step(40, () -> server((level, player) -> computer(level).togglePower(player))),
            new Step(5, () -> shoot("sound_cable_speakers")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> look(level, player, BACK, back(level, 10)))),
            new Step(5, () -> shoot("sound_cable_case")),
            new Step(20, StepsDemo::click),
            new Step(20, () -> server((level, player) -> {
                hold(player, ItemStack.EMPTY);
                look(level, player, new Vec3(0.2, -58.7, 2.6), at(SPEAKERS, new Vec3(0.9, 0.2, 0.8)));
            })),
            new Step(5, () -> shoot("sound_back")),
            new Step(20, () -> server((level, player) -> look(level, player, at(SPEAKERS, new Vec3(0.4, 0.8, -0.9)), at(SPEAKERS, new Vec3(3.25 / 16, 1.75 / 16, 0.28))))),
            new Step(10, StepsDemo::click),
            new Step(5, () -> shoot("sound_knob")),
            new Step(10, StepsDemo::click),
            whenShown("Press any key", () -> server((level, player) -> ComputerTests.type(computer(level), 0x01, 0x81))),
            whenShown("A:\\>", () -> server((level, player) -> ComputerTests.type(computer(level), "b:\r"))),
            whenShown("B:\\>", () -> server((level, player) -> ComputerTests.type(computer(level), "play\r"))),
            whenShown("ODEJOY", () -> server((level, player) -> {
                look(level, player, at(SPEAKERS, new Vec3(0.8, 1.5, -2.4)), at(SPEAKERS, new Vec3(0.8, 0.5, 0)));
                ComputerTests.type(computer(level), 0x50, 0xD0, 0x1C, 0x9C);
            })),
            new Step(100, () -> { }),
            new Step(5, () -> shoot("sound_play")),
            new Step(5, () -> hear("music")),
            new Step(5, () -> server((level, player) -> ComputerTests.type(computer(level), 0x39, 0xB9))),
            new Step(60, () -> server((level, player) -> ComputerTests.type(computer(level), 0x48, 0xC8, 0x1C, 0x9C))),
            new Step(5, () -> hear("a recording")),
            new Step(20, () -> ClientAccess.openTerminal(CASE)),
            new Step(5, () -> shoot("sound_terminal")),
            new Step(20, () -> Minecraft.getInstance().stop()));

    private static Vec3 at(BlockPos pos, Vec3 inside) { return Vec3.atLowerCornerOf(pos).add(inside); }

    /** Turns to a hole of the dial. */
    private static void key(char name) {
        server((level, player) -> look(level, player, CALL, at(DIAL, PhoneKeys.middle(PhoneBlock.Kind.ROTARY, Direction.NORTH, name))));
    }

    /** Does the next thing. Returns how many ticks to wait. */
    static int next(String show) {
        List<Step> steps = switch (show) {
            case "steps_phones" -> PHONES;
            case "steps_radio" -> RADIO;
            case "steps_network" -> NETWORK;
            case "steps_tv" -> TV;
            case "steps_console" -> CONSOLE;
            case "steps_sound" -> SOUND;
            case "steps_kit" -> KIT;
            case "steps_pocket" -> POCKET;
            case "steps_colour" -> COLOUR;
            case "steps_labels" -> LABELS;
            case "steps_charge" -> CHARGE;
            case "steps_adapters" -> ADAPTERS;
            case "steps_buttons" -> POWER_BUTTONS;
            case "steps_antennas" -> ANTENNAS;
            case "steps_notebook" -> NOTEBOOK_WINDOWS;
            default -> STEPS;
        };
        if (step == 0) {
            Minecraft.getInstance().options.fov().set(45);
        }
        return step < steps.size() ? run(steps.get(step++)) : 1000;
    }

    private static int run(Step now) {
        now.action.run();
        return now.pause;
    }

    private static Vec3 back(ServerLevel level, int slot) { return back(level, CASE, slot); }

    private static Vec3 back(ServerLevel level, BlockPos pos, int slot) { return at(pos, CaseBack.socket(level.getBlockState(pos), slot - 7)); }

    /** The double socket lies on the floor. */
    private static Vec3 outlet(double x) { return Vec3.atBottomCenterOf(TestPower.socketOf(CASE, Direction.NORTH)).add(x, 0.05, 0); }

    private static PcCaseBlockEntity computer(ServerLevel level) { return (PcCaseBlockEntity) level.getBlockEntity(CASE); }

    private static void hold(ServerPlayer player, ItemStack stack) {
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
    }

    /** From an eye to a point. */
    private static void look(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 at) {
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        Vec3 way = at.subtract(eye);
        player.teleportTo(level, eye.x, eye.y - player.getEyeHeight(), eye.z, (float) Math.toDegrees(Math.atan2(-way.x, way.z)),
                (float) Math.toDegrees(-Math.atan2(way.y, way.horizontalDistance())));
    }

    /** The virtual display has no pointer that moves. */
    private static void moveMouse(double x, double y) {
        try {
            var move = net.minecraft.client.MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class);
            move.setAccessible(true);
            move.invoke(Minecraft.getInstance().mouseHandler, Minecraft.getInstance().getWindow().getWindow(), x, y);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void click() { ClientDemo.use(Minecraft.getInstance()); }

    private static void shoot(String name) { ClientDemo.shoot("step_" + name); }

    private static void server(java.util.function.BiConsumer<ServerLevel, ServerPlayer> action) {
        ClientDemo.server(level -> action.accept(level, level.getServer().getPlayerList().getPlayers().getFirst()));
    }
}
