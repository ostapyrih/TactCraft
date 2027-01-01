package tactcraft.mod.test;

import com.ostapyrih.voltcraft.api.device.PlugType;
import com.ostapyrih.voltcraft.api.grid.ElectricalGrid;
import com.ostapyrih.voltcraft.block.VoltcraftBlocks;
import com.ostapyrih.voltcraft.block.cable.ConductorType;
import com.ostapyrih.voltcraft.block.creative.CreativeGeneratorBlock;
import com.ostapyrih.voltcraft.block.entity.creative.CreativeGeneratorBlockEntity;
import com.ostapyrih.voltcraft.block.entity.generation.ThreePhaseGeneratorBlockEntity;
import com.ostapyrih.voltcraft.block.wiring.FixtureBlock;
import com.ostapyrih.voltcraft.block.wiring.OutletBank;
import com.ostapyrih.voltcraft.block.wiring.Plugs;
import com.ostapyrih.voltcraft.block.wiring.WiringBlockEntity;
import com.ostapyrih.voltcraft.item.CordItem;
import com.ostapyrih.voltcraft.simulation.grid.GridManager;
import com.ostapyrih.voltcraft.simulation.wire.OutletHost;
import com.ostapyrih.voltcraft.simulation.wire.WireColor;
import com.ostapyrih.voltcraft.simulation.wire.WireEnd;
import com.ostapyrih.voltcraft.simulation.wire.WireRun;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.neoforged.fml.ModList;

/** A 230 V outlet for the tests. Does nothing without VoltCraft. */
final class TestPower {
    private TestPower() { }

    static boolean exists() { return ModList.get().isLoaded("voltcraft"); }

    /** Puts a socket behind a computer and plugs in the computer and the monitor on it. */
    static void connect(Level level, BlockPos computer, Direction facing) {
        if (exists()) {
            Outlet.connect(level, computer, facing);
            plugIn(level, computer, facing, 0, computer);
            plugIn(level, computer, facing, 1, computer.above());
        }
    }

    /** Puts all cells into a device that runs on them, for example "zinc_carbon". */
    static ItemStack cells(ItemStack device, String kind, double charge) {
        if (exists()) {
            Outlet.cells(device, kind, charge);
        }
        return device;
    }

    /** Another socket, where it would be for a computer at the given place. */
    static void connect(Level level, BlockPos place, Direction facing, BlockPos device) {
        if (exists()) {
            Outlet.connect(level, place, facing);
            plugIn(level, place, facing, 0, device);
        }
    }

    /** With an adapter that the device may not be made for. */
    static void connectAdapter(Level level, BlockPos place, Direction facing, BlockPos device, int volts) {
        Outlet.connect(level, place, facing);
        Outlet.adapter((ServerLevel) level, Outlet.socket(level, place, facing), 0, volts);
        plugIn(level, place, facing, 0, device);
    }

    /** Without the socket nothing of it stays. */
    static void unplugAll(Level level, BlockPos place, Direction facing) {
        level.setBlockAndUpdate(socketOf(place, facing), Blocks.AIR.defaultBlockState());
    }

    static void setVolts(Level level, BlockPos computer, Direction facing, double volts) {
        Outlet.generator(level, computer, facing).setVoltage(volts);
    }

    /** What an instrument of VoltCraft shows on a device, NaN when nothing. */
    static double temperature(Level level, BlockPos device) { return Outlet.temperature(level, device); }

    static void plugIn(Level level, BlockPos computer, Direction facing, int outlet, BlockPos device) {
        Outlet.plugIn(level, computer, facing, outlet, device);
    }

    /** A generator with three phases. The first device gets the red plug, the others common ones. */
    static void connectTower(Level level, BlockPos generator, BlockPos tower, BlockPos... others) {
        if (exists()) {
            Outlet.connectTower(level, generator, tower, others);
        }
    }

    static void unplug(Level level, BlockPos computer, Direction facing, int outlet) {
        Outlet.unplug(level, computer, facing, outlet);
    }

    /** A battery block of 48 V behind a battery cabinet that faces north. */
    static void connectBattery(Level level, BlockPos cabinet) { Outlet.connectBattery(level, cabinet); }

    /** Whether players craft the cords, as since VoltCraft 0.8. */
    static boolean hasCords() { return exists() && Outlet.hasCords(); }

    static ItemStack cord(boolean earthed) { return Outlet.cord(earthed); }

    /** What is plugged in, or null. */
    static BlockPos plugged(Level level, BlockPos computer, Direction facing, int outlet) {
        return Outlet.socket(level, computer, facing).outletBank().plug(outlet);
    }

    static BlockPos socketOf(BlockPos computer, Direction facing) { return Outlet.at(computer, facing, 1, 1); }

    /** Apart, so that VoltCraft classes load only when they exist. */
    private static final class Outlet {
        private static BlockPos at(BlockPos computer, Direction facing, int side, int back) {
            return computer.relative(facing.getClockWise(), side).relative(facing.getOpposite(), back);
        }

        static CreativeGeneratorBlockEntity generator(Level level, BlockPos computer, Direction facing) {
            return (CreativeGeneratorBlockEntity) level.getBlockEntity(at(computer, facing, 1, 2));
        }

        static double temperature(Level level, BlockPos device) {
            return ElectricalGrid.temperature((ServerLevel) level, device).orElse(Double.NaN);
        }

        static OutletHost socket(Level level, BlockPos computer, Direction facing) {
            return (OutletHost) level.getBlockEntity(socketOf(computer, facing));
        }

        /** A generator behind a double socket on the floor. The wires go round both sides of the socket. */
        static void connect(Level level, BlockPos computer, Direction facing) {
            Direction side = facing.getClockWise(), back = facing.getOpposite();
            for (int x = 0; x <= 2; x++) {
                for (int z = 1; z <= 2; z++) {
                    BlockPos floor = at(computer, facing, x, z).below();
                    if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) {
                        level.setBlockAndUpdate(floor, Blocks.SMOOTH_STONE.defaultBlockState());
                    }
                }
            }
            level.setBlockAndUpdate(at(computer, facing, 1, 2), VoltcraftBlocks.CREATIVE_GENERATOR.defaultBlockState()
                    .setValue(CreativeGeneratorBlock.FACING, side));  // neutral at its front, live at its back
            level.setBlockAndUpdate(socketOf(computer, facing), VoltcraftBlocks.SOCKET_DOUBLE.defaultBlockState()
                    .setValue(FixtureBlock.FACING, Direction.UP));
            for (boolean live : new boolean[] {true, false}) {
                WireColor color = live ? WireColor.BROWN : WireColor.BLUE;
                Direction inwards = live ? side : side.getOpposite();
                for (int z = 1; z <= 2; z++) {
                    BlockPos pos = at(computer, facing, live ? 0 : 2, z);
                    level.setBlockAndUpdate(pos, VoltcraftBlocks.WIRING.defaultBlockState());
                    ((WiringBlockEntity) level.getBlockEntity(pos)).put(new WireRun(ConductorType.INSULATED_COPPER, color,
                            Direction.DOWN, new WireEnd(inwards, WireEnd.Reach.BLOCK),
                            new WireEnd(z == 1 ? back : facing, WireEnd.Reach.FLAT)));
                }
            }
            CreativeGeneratorBlockEntity generator = generator(level, computer, facing);
            generator.setVoltage(230);
            generator.setFrequency(50);
            generator.setEnabled(true);
        }

        static void adapter(ServerLevel level, OutletHost socket, int outlet, int volts) {
            String problem = Plugs.putAdapter(level, socket, outlet, com.ostapyrih.voltcraft.device.PowerAdapter.Kind.valueOf("DC_" + volts));
            if (problem != null) {
                throw new IllegalStateException("The adapter does not go in: " + problem);
            }
        }

        /** Its plus is at the back, towards the cabinet. The minus goes round it and over the cabinet. */
        static void connectBattery(Level level, BlockPos cabinet) {
            level.setBlockAndUpdate(cabinet.south(2), VoltcraftBlocks.BATTERY_BLOCK_LIFEPO4.defaultBlockState()
                    .setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
            BlockPos up = cabinet.above(), side = up.east();
            for (BlockPos pos : new BlockPos[] {cabinet.south(), up, side, side.south(), side.south(2), side.south(3), side.south(3).below(),
                    cabinet.south(3)}) {
                level.setBlockAndUpdate(pos, VoltcraftBlocks.CABLE_STEEL_FENCE.defaultBlockState());
            }
        }

        static void plugIn(Level level, BlockPos computer, Direction facing, int outlet, BlockPos device) {
            String problem = plugIn((ServerLevel) level, socket(level, computer, facing), outlet, device);
            if (problem != null) {
                throw new IllegalStateException("The plug does not go in: " + problem);
            }
        }

        static void connectTower(Level level, BlockPos pos, BlockPos tower, BlockPos... others) {
            level.setBlockAndUpdate(pos, VoltcraftBlocks.GENERATOR_THREE_PHASE.defaultBlockState());
            ThreePhaseGeneratorBlockEntity generator = (ThreePhaseGeneratorBlockEntity) level.getBlockEntity(pos);
            generator.addFuel(100_000);
            generator.engine().start();
            for (int i = 0; i <= others.length; i++) {
                String problem = plugIn((ServerLevel) level, generator, i == 0 ? 1 : 2 * i - 2, i == 0 ? tower : others[i - 1]);
                if (problem != null) {
                    throw new IllegalStateException("The plug does not go into the generator: " + problem);
                }
            }
        }

        /** With the cord made for the device, and with the adapter it needs. */
        private static String plugIn(ServerLevel level, OutletHost socket, int outlet, BlockPos device) {
            PlugType plug = OutletBank.plugType(level, device);
            if (plug == PlugType.DC && socket.outletBank().adapter(outlet) == null) {
                var input = (com.ostapyrih.voltcraft.device.DeviceAdapter) com.ostapyrih.voltcraft.simulation.grid.GridDevices.of(level.getBlockEntity(device));
                adapter(level, socket, outlet, java.util.stream.IntStream.of(9, 12, 16, 18, 21, 24).filter(input::acceptsVolts).findFirst().orElseThrow());
            }
            return Plugs.plugIn(level, socket, outlet, device, plug);
        }

        static void cells(ItemStack device, String kind, double charge) {
            java.util.List<ItemStack> cells = new java.util.ArrayList<>();
            for (int i = 0; i < com.ostapyrih.voltcraft.item.tool.BatteryBay.spec(device).cells(); i++) {
                ItemStack cell = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("voltcraft:battery_cell_" + kind)));
                if (!com.ostapyrih.voltcraft.item.tool.BatteryBay.accepts(com.ostapyrih.voltcraft.item.tool.BatteryBay.spec(device), cell, cells)) {
                    throw new IllegalStateException(kind + " does not fit");
                }
                com.ostapyrih.voltcraft.item.battery.BatteryCellItem.setCharge(cell, charge);
                cells.add(cell);
            }
            com.ostapyrih.voltcraft.item.tool.BatteryBay.setCells(device, cells);
        }

        static boolean hasCords() { return BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("voltcraft:cord_schuko")); }

        static ItemStack cord(boolean earthed) { return new ItemStack(CordItem.of(earthed ? PlugType.SCHUKO : PlugType.EURO)); }

        /** Clicking the plug pulls it out, but needs a player; a missing device has the same effect. */
        static void unplug(Level level, BlockPos computer, Direction facing, int outlet) {
            BlockPos pos = socketOf(computer, facing);
            var socket = level.getBlockEntity(pos);
            var tag = socket.saveWithoutMetadata(level.registryAccess());
            tag.remove("plug" + outlet);
            socket.loadWithComponents(tag, level.registryAccess());
            GridManager.get((ServerLevel) level).markTopologyDirty();
        }
    }
}
