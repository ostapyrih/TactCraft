package tactcraft.mod.block;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.mod.Registry;
import tactcraft.mod.computer.HardwareCheck;
import tactcraft.mod.ethernet.NetworkCabling;
import tactcraft.mod.printer.PrinterBlockEntity;
import tactcraft.mod.radio.RadioDeviceBlockEntity;

/** What players do with the cables between a computer and its devices. Everything here runs on the server. */
public final class Cables {
    /** Extra reach for using a computer, since its monitor and keyboard can stand this far away. */
    public static final double REACH = 5;

    /** Where the cable or plug in a player's hand is already connected. Forgotten on logout. */
    private static final Map<Player, Held> HELD = new WeakHashMap<>();

    /** @param port the one that was pointed at, or -1 */
    private record Held(GlobalPos at, int port) {
        ResourceKey<Level> dimension() { return at.dimension(); }

        BlockPos pos() { return at.pos(); }
    }

    private Cables() { }

    public static void say(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.tactcraft." + key), true);
    }

    public static void click(Level level, BlockPos pos, float pitch) {
        level.playSound(null, pos, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.4F, pitch);
    }

    /** The device at the other end of the cable in a player's hand, or null. */
    public static BlockEntity held(Player player) {
        Held held = HELD.get(player);
        return held != null && held.dimension() == player.level().dimension() && player.level().isLoaded(held.pos())
                ? player.level().getBlockEntity(held.pos()) : null;
    }

    private static void hold(Player player, BlockPos pos) { hold(player, pos, -1); }

    /** Where the player started something, also when that place is not loaded any more; null when they did not. */
    public static BlockPos heldPos(Player player) {
        Held held = HELD.get(player);
        return held != null && held.dimension() == player.level().dimension() ? held.pos() : null;
    }

    /** The port there that was pointed at, or -1. */
    public static int heldPort(Player player) { return HELD.containsKey(player) ? HELD.get(player).port : -1; }

    public static void release(Player player) { HELD.remove(player); }

    public static void hold(Player player, BlockPos pos, int port) {
        HELD.put(player, new Held(GlobalPos.of(player.level().dimension(), pos.immutable()), port));
    }

    /** Whether somebody points at the port of a card where this plug does not fit. Other places mean "find the right one". */
    static boolean isWrongPort(BlockEntity clicked, int port, CaseBack.Card... fits) {
        if (port == CaseBack.KEYBOARD) {
            return true;
        }
        CaseBack.Card card = port >= 0 && clicked instanceof PcCaseBlockEntity computer ? computer.card(port) : CaseBack.Card.NONE;
        return card.port() > 0 && !java.util.List.of(fits).contains(card);
    }

    /** Returns what is in the way, or null when the cable is in. */
    private static String connect(PeripheralBlockEntity device, PcCaseBlockEntity computer) {
        if (!device.reaches(computer.getBlockPos())) {
            return "cable_short";
        }
        BlockPos other = computer.device(device.port());
        if (other != null && !other.equals(device.getBlockPos())) {
            return "port_taken";
        }
        device.connect(computer.getBlockPos());
        click(device.getLevel(), computer.getBlockPos(), 1.2F);
        return null;
    }

    // ---- Video cable: an item with two loose ends ----

    /**
     * A click with a video cable on a monitor or a case. The second click connects them and uses up the cable.
     *
     * @param port the part of the back of a case that was clicked, or -1
     */
    static void useVideoCable(Player player, ItemStack cable, BlockEntity clicked, int port) {
        if (isWrongPort(clicked, port, CaseBack.Card.MDA, CaseBack.Card.CGA)) {
            say(player, "wrong_port");
            return;
        }
        if (clicked instanceof MonitorBlockEntity monitor && monitor.computerPos() != null) {
            say(player, "monitor_connected");
            return;
        }
        if (clicked instanceof PcCaseBlockEntity computer && !HardwareCheck.hasVideoCard(computer.parts())) {
            say(player, "no_video_port");
            return;
        }
        BlockEntity first = held(player);
        MonitorBlockEntity monitor = clicked instanceof MonitorBlockEntity m ? m : first instanceof MonitorBlockEntity m ? m : null;
        PcCaseBlockEntity computer = clicked instanceof PcCaseBlockEntity c ? c : first instanceof PcCaseBlockEntity c ? c : null;
        if (monitor == null || computer == null || monitor.computerPos() != null) {
            hold(player, clicked.getBlockPos());
            click(player.level(), clicked.getBlockPos(), 1);
            say(player, clicked instanceof MonitorBlockEntity ? "cable_to_computer" : "cable_to_monitor");
            return;
        }
        String problem = connect(monitor, computer);
        if (problem == null) {
            HELD.remove(player);
            cable.consume(1, player);
        }
        say(player, problem == null ? "connected" : problem);
    }

    /** The plugs of a video cable are screwed on, so it takes a screwdriver. */
    static void unscrew(Player player, MonitorBlockEntity monitor) {
        if (monitor.computerPos() != null) {
            monitor.connect(null);
            click(player.level(), monitor.getBlockPos(), 0.8F);
            player.getInventory().placeItemBackInInventory(Registry.VIDEO_CABLE.toStack());
        }
    }

    public static void drop(Level level, BlockPos pos, DeferredItem<Item> cable) {
        Block.popResource(level, pos, cable.toStack());
    }

    // ---- Serial cable: from a computer to another one or to a modem ----

    /** Fifteen metres in reality. */
    private static final int SERIAL_LENGTH = 12;

    /** The port that was pointed at if it takes this cable, or else the first free one, or -1. */
    private static int choose(SerialPeer peer, int port) {
        boolean pointed = port >= 0 && port < CaseBack.CARDS && peer.number(port) > 0;
        return !pointed ? peer.free() : peer.cable(port) == null ? port : -1;
    }

    /** Whether this cable makes sense between the two. One of them has to be a computer. */
    private static boolean fits(ItemStack cable, SerialPeer a, SerialPeer b) {
        if (a.cableItem() != null && b.cableItem() != null) {
            return false;
        }
        return cable.is(a.cableItem() != null ? a.cableItem() : b.cableItem() != null ? b.cableItem() : Registry.SERIAL_CABLE);
    }

    /** @param port the part of the back of a case that was clicked, or -1 */
    public static void useSerialCable(Player player, ItemStack cable, BlockEntity clicked, int port) {
        SerialPeer peer = SerialPeer.of(clicked), first = SerialPeer.of(held(player));
        int from = first == null ? -1 : choose(first, HELD.get(player).port), to = choose(peer, port);
        if (isWrongPort(clicked, port, CaseBack.Card.SERIAL)) {
            say(player, "wrong_port");
        } else if (!peer.hasPorts()) {
            say(player, "no_serial_port");
        } else if (to < 0) {
            say(player, "port_taken");
        } else if (first == null || first == peer || from < 0
                || !fits(cable, first, peer)) {
            hold(player, clicked.getBlockPos(), to);
            click(player.level(), clicked.getBlockPos(), 1);
            say(player, peer instanceof SerialPorts ? "cable_to_other" : "cable_to_computer");
        } else if (!first.position().closerThan(peer.position(), SERIAL_LENGTH + 0.5)) {
            say(player, "cable_short");
        } else {
            SerialPeer.connect(first, from, peer, to);
            HELD.remove(player);
            cable.consume(1, player);
            click(player.level(), clicked.getBlockPos(), 1.2F);
            boolean two = first instanceof SerialPorts && peer instanceof SerialPorts;
            player.displayClientMessage(two ? Component.translatable("message.tactcraft.serial_connected", first.number(from), peer.number(to))
                    : Component.translatable("message.tactcraft.device_connected", Math.max(first.number(from), peer.number(to))), true);
        }
    }

    // ---- Parallel cable: from a computer to a printer ----

    private static final int PARALLEL_LENGTH = 4;

    /** @param port the part of the back of a case that was clicked, or -1 */
    public static void useParallelCable(Player player, ItemStack cable, BlockEntity clicked, int port) {
        if (isWrongPort(clicked, port, CaseBack.Card.PARALLEL)) {
            say(player, "wrong_port");
            return;
        }
        BlockEntity first = held(player);
        PrinterBlockEntity printer = clicked instanceof PrinterBlockEntity p ? p : first instanceof PrinterBlockEntity p ? p : null;
        PcCaseBlockEntity computer = clicked instanceof PcCaseBlockEntity c ? c : first instanceof PcCaseBlockEntity c ? c : null;
        if (clicked instanceof PcCaseBlockEntity c && !c.parallel().hasPorts()) {
            say(player, "no_parallel_port");
            return;
        }
        int pointed = clicked == computer ? port : heldPort(player), at = -1;
        if (computer != null) {
            boolean exact = pointed >= 0 && computer.parallel().number(pointed) > 0;
            at = !exact ? computer.parallel().free() : computer.parallel().cable(pointed) == null ? pointed : -1;
        }
        if (clicked instanceof PrinterBlockEntity p && p.computerPos() != null || clicked == computer && at < 0) {
            say(player, "port_taken");
        } else if (printer == null || computer == null || at < 0 || printer.computerPos() != null) {
            hold(player, clicked.getBlockPos(), clicked == computer ? at : -1);
            click(player.level(), clicked.getBlockPos(), 1);
            say(player, clicked == computer ? "cable_to_printer" : "cable_to_computer");
        } else if (!printer.getBlockPos().closerThan(computer.getBlockPos(), PARALLEL_LENGTH + 0.5)) {
            say(player, "cable_short");
        } else {
            computer.parallel().connect(printer, at);
            HELD.remove(player);
            cable.consume(1, player);
            click(player.level(), clicked.getBlockPos(), 1.2F);
            player.displayClientMessage(Component.translatable("message.tactcraft.printer_connected", computer.parallel().number(at)), true);
        }
    }

    // ---- Coaxial cable: from a radio to its antenna ----

    /** A click with the cable on a radio or an antenna. */
    public static void useCoax(Player player, ItemStack cable, BlockPos clicked) {
        Level level = player.level();
        Held held = HELD.get(player);
        BlockPos first = held != null && held.dimension() == level.dimension() && level.isLoaded(held.pos()) ? held.pos() : null;
        boolean toAntenna = level.getBlockState(clicked).getBlock() instanceof AntennaBlock;
        BlockPos antenna = toAntenna ? clicked : first, radio = toAntenna ? first : clicked;
        if (antenna == null || radio == null || !(level.getBlockState(antenna).getBlock() instanceof AntennaBlock)
                || !(level.getBlockEntity(radio) instanceof RadioDeviceBlockEntity device)
                || !device.takes(((AntennaBlock) level.getBlockState(antenna).getBlock()).kind())) {
            hold(player, clicked);
            click(level, clicked, 1);
            say(player, toAntenna ? "cable_to_radio" : "cable_to_antenna");
        } else if (device.freeSocket() < 0 || RadioDeviceBlockEntity.isTaken(level, antenna)) {
            say(player, "port_taken");
        } else if (!radio.closerThan(antenna, RadioDeviceBlockEntity.COAX_LENGTH + 0.5)) {
            say(player, "cable_short");
        } else {
            int socket = device.freeSocket();
            device.connectAntenna(socket, antenna);
            HELD.remove(player);
            cable.consume(1, player);
            click(level, clicked, 1.2F);
            say(player, device.connectedMessage(socket));
        }
    }

    /** A screwdriver on a radio takes off its cables, one by one. */
    public static void unscrew(Player player, RadioDeviceBlockEntity device) {
        DeferredItem<Item> cable = device.pullCable();
        if (cable != null) {
            click(player.level(), device.getBlockPos(), 0.8F);
            player.getInventory().placeItemBackInInventory(cable.toStack());
        }
    }

    /** A screwdriver at a port of the case. Returns false when there is nothing to take off. */
    static boolean unscrew(Player player, PcCaseBlockEntity computer, int port) {
        if (port < 0 || port >= CaseBack.CARDS) {
            return false;
        }
        BlockPos monitor = port == computer.videoCard() ? computer.device(PeripheralBlockEntity.Port.VIDEO) : null;
        if (monitor != null) {
            unscrew(player, (MonitorBlockEntity) player.level().getBlockEntity(monitor));
            return true;
        }
        if (computer.parallel().cable(port) != null) {
            computer.parallel().disconnect(port);
            click(player.level(), computer.getBlockPos(), 0.8F);
            player.getInventory().placeItemBackInInventory(Registry.PARALLEL_CABLE.toStack());
            return true;
        }
        return unscrewSerial(player, computer, port) || NetworkCabling.unscrew(player, computer, port);
    }

    /** Takes a cable out of a COM port. Returns false when there is none. */
    public static boolean unscrewSerial(Player player, ComputerHost computer, int port) {
        if (computer.serial().cable(port) == null) {
            return false;
        }
        DeferredItem<Item> cable = computer.serial().cableItem(port);
        computer.serial().disconnect(port);
        click(player.level(), computer.getBlockPos(), 0.8F);
        player.getInventory().placeItemBackInInventory(cable.toStack());
        return true;
    }

    // ---- Keyboard: its cord cannot be taken off ----

    /** Plugs a new keyboard into the nearest computer that has none. */
    static void plugIntoNearest(KeyboardBlockEntity keyboard, Player player) {
        PcCaseBlockEntity nearest = null;
        BlockPos at = keyboard.getBlockPos();
        int range = keyboard.cableLength();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-range, -range, -range), at.offset(range, range, range))) {
            if (keyboard.reaches(pos) && (nearest == null || at.distSqr(pos) < at.distSqr(nearest.getBlockPos()))
                    && keyboard.getLevel().getBlockState(pos).getBlock() instanceof PcCaseBlock
                    && keyboard.getLevel().getBlockEntity(pos) instanceof PcCaseBlockEntity computer
                    && computer.device(keyboard.port()) == null) {
                nearest = computer;
            }
        }
        if (nearest != null) {
            connect(keyboard, nearest);
        } else {
            takePlug(player, keyboard);
        }
    }

    static void takePlug(Player player, KeyboardBlockEntity keyboard) {
        keyboard.connect(null);
        hold(player, keyboard.getBlockPos());
        click(player.level(), keyboard.getBlockPos(), 0.8F);
        say(player, "keyboard_plug");
    }

    /** Puts the plug of a keyboard that the player holds into a computer. Returns false when they hold none. */
    static boolean plugIn(Player player, PcCaseBlockEntity computer) {
        if (!(held(player) instanceof KeyboardBlockEntity keyboard) || keyboard.computerPos() != null) {
            return false;
        }
        String problem = connect(keyboard, computer);
        if (problem == null) {
            HELD.remove(player);
        }
        say(player, problem == null ? "connected" : problem);
        return true;
    }
}
