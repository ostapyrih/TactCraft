package tactcraft.mod.test;

import java.util.List;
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
    private static Step whenShown(String text, Runnable action) {
        return new Step(5, () -> {
            if (ClientDemo.shows(Minecraft.getInstance(), CASE, text)) {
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

    private static Vec3 at(BlockPos pos, Vec3 inside) { return Vec3.atLowerCornerOf(pos).add(inside); }

    /** Turns to a hole of the dial. */
    private static void key(char name) {
        server((level, player) -> look(level, player, CALL, at(DIAL, PhoneKeys.middle(PhoneBlock.Kind.ROTARY, Direction.NORTH, name))));
    }

    /** Does the next thing. Returns how many ticks to wait. */
    static int next(String show) {
        List<Step> steps = show.equals("steps_phones") ? PHONES : STEPS;
        if (step == 0) {
            Minecraft.getInstance().options.fov().set(45);
        }
        return step < steps.size() ? run(steps.get(step++)) : 1000;
    }

    private static int run(Step now) {
        now.action.run();
        return now.pause;
    }

    private static Vec3 back(ServerLevel level, int slot) { return CaseBack.socket(level.getBlockState(CASE), slot - 7).add(0, CASE.getY(), 0); }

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
