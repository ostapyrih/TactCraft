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
import tactcraft.mod.ethernet.NetworkPorts;
import tactcraft.mod.radio.AntennaUser;
import tactcraft.mod.radio.RadioDeviceBlockEntity;
import tactcraft.mod.sound.AudioCables;
import tactcraft.mod.sound.SoundOutput;
import tactcraft.mod.tv.AvCables;
import tactcraft.mod.tv.TvBlockEntity;
import tactcraft.mod.tv.TvInput;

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
    public static boolean isWrongPort(BlockEntity clicked, int port, CaseBack.Card... fits) {
        if (port >= 0 && !CaseBack.isCard(CaseBack.onShelf(port))) {
            return true;
        }
        CaseBack.Card card = port >= 0 && PcCaseBlockEntity.at(clicked, port) instanceof PcCaseBlockEntity computer ? computer.card(CaseBack.onShelf(port)) : CaseBack.Card.NONE;
        return card.port() > 0 && !java.util.List.of(fits).contains(card);
    }

    /** Returns what is in the way, or null when the cable is in. */
    private static String connect(PeripheralBlockEntity device, PeripheralHost computer) {
        if (!device.reaches(computer.getBlockPos())) {
            return "cable_short";
        }
        if (!device.suits(computer)) {
            return device instanceof KeyboardBlockEntity ? "wrong_keyboard" : device instanceof MouseBlockEntity ? "no_mouse_port" : "wrong_plug";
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
        boolean vga = cable.is(Registry.VGA_CABLE.get());
        if (vga ? isWrongPort(clicked, port, CaseBack.Card.VGA) : isWrongPort(clicked, port, CaseBack.Card.MDA, CaseBack.Card.CGA, CaseBack.Card.EGA)) {
            say(player, "wrong_port");
            return;
        }
        if (clicked instanceof MonitorBlockEntity screen && !cable.is(screen.block().cable())) {
            say(player, "wrong_plug");
            return;
        }
        if (clicked instanceof PcCaseBlockEntity pcCase && pcCase.videoCard() >= 0
                && (pcCase.card(pcCase.videoCard()) == CaseBack.Card.VGA) != vga) {
            say(player, "wrong_plug");
            return;
        }
        if (clicked instanceof ServerRackBlockEntity rack && rack.kvm().isEmpty()) {
            say(player, "rack_no_kvm");
            return;
        }
        if (clicked instanceof ScreenSwitch && !vga) {
            say(player, "wrong_plug");
            return;
        }
        if (clicked instanceof MonitorBlockEntity monitor && monitor.hostPos() != null) {
            say(player, "monitor_connected");
            return;
        }
        if (clicked instanceof PcCaseBlockEntity computer && !HardwareCheck.hasVideoCard(computer.parts())) {
            say(player, "no_video_port");
            return;
        }
        BlockEntity first = held(player);
        MonitorBlockEntity monitor = clicked instanceof MonitorBlockEntity m ? m : first instanceof MonitorBlockEntity m ? m : null;
        PeripheralHost computer = clicked instanceof PeripheralHost c ? c : first instanceof PeripheralHost c ? c : null;
        if (monitor == null || computer == null || monitor.hostPos() != null) {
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

    /** A click with the cable of a switch box on one or on a case. */
    static void useKvmCable(Player player, ItemStack cable, BlockEntity clicked) {
        BlockEntity first = held(player);
        KvmBlockEntity box = clicked instanceof KvmBlockEntity k ? k : first instanceof KvmBlockEntity k ? k : null;
        PcCaseBlockEntity computer = clicked instanceof PcCaseBlockEntity c ? c : first instanceof PcCaseBlockEntity c ? c : null;
        if (clicked == computer && !KvmBlockEntity.suits(computer)) {
            say(player, "kvm_needs");
        } else if (clicked == box && box.free() < 0) {
            say(player, "port_taken");
        } else if (box == null || computer == null) {
            hold(player, clicked.getBlockPos());
            click(player.level(), clicked.getBlockPos(), 1);
            say(player, clicked == box ? "cable_to_computer" : "cable_to_kvm");
        } else if (!box.getBlockPos().closerThan(computer.getBlockPos(), KvmBlockEntity.CABLE_LENGTH + 0.5)) {
            say(player, "cable_short");
        } else if (box.free() < 0 || computer.device(PeripheralBlockEntity.Port.VIDEO) != null
                || computer.device(PeripheralBlockEntity.Port.KEYBOARD) != null || computer.device(PeripheralBlockEntity.Port.MOUSE) != null) {
            say(player, "kvm_taken");
        } else {
            int index = box.free();
            box.link(index, computer);
            HELD.remove(player);
            cable.consume(1, player);
            click(player.level(), clicked.getBlockPos(), 1.2F);
            player.displayClientMessage(Component.translatable("message.tactcraft.kvm_connected", index + 1), true);
        }
    }

    /** A screwdriver on a switch box takes off the cable of the computer that is selected, or else of the last one. */
    static void unscrew(Player player, KvmBlockEntity box) {
        int index = box.computer(box.selected()) != null ? box.selected() : KvmBlockEntity.COMPUTERS - 1;
        while (index >= 0 && box.computer(index) == null) {
            index--;
        }
        if (index >= 0) {
            unscrew(player, box, index);
        }
    }

    private static void unscrew(Player player, KvmBlockEntity box, int index) {
        box.link(index, null);
        click(player.level(), box.getBlockPos(), 0.8F);
        player.getInventory().placeItemBackInInventory(Registry.KVM_CABLE.toStack());
    }

    /** Whether somebody is near enough to use a computer. Behind a switch box that box counts. Never loads a chunk. */
    public static boolean canReach(Player player, BlockPos computer) {
        return player.canInteractWithBlock(computer, REACH) || player.level().isLoaded(computer)
                && player.level().getBlockEntity(computer) instanceof PcCaseBlockEntity c && c.kvm() != null
                && player.canInteractWithBlock(c.kvm().getBlockPos(), REACH);
    }

    /** The plugs of a video cable are screwed on, so it takes a screwdriver. */
    static void unscrew(Player player, MonitorBlockEntity monitor) {
        if (monitor.hostPos() != null) {
            monitor.connect(null);
            click(player.level(), monitor.getBlockPos(), 0.8F);
            player.getInventory().placeItemBackInInventory(monitor.block().cable().toStack());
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
        boolean pointed = CaseBack.isCard(CaseBack.onShelf(port)) && peer.number(port) > 0;
        return !pointed ? peer.free() : peer.cable(port) == null ? port : -1;
    }

    /** The ports of the computer that has this one, or null for a device. */
    private static SerialPorts ports(SerialPeer peer, int port) {
        if (peer instanceof SerialPorts ports) {
            return ports;
        }
        RackServer server = port >= 0 && peer instanceof ServerRackBlockEntity.Ports rack ? rack.server(port) : null;
        return server == null ? null : server.serial();
    }

    /**
     * Makes a port fit a plug, with an adapter from the player's inventory if it must be. Returns false when they
     * have none.
     */
    private static boolean adapt(Player player, SerialPeer peer, int port, boolean small) {
        SerialPorts ports = ports(peer, port);
        if (ports == null) {
            return true;
        }
        port = CaseBack.onShelf(port);
        SerialPorts.Adapter fitted = ports.adapter(port), needed = ports.adapterFor(port);
        if (needed == SerialPorts.Adapter.RJ45 ? !small && fitted != null : ports.isSmall(port) == small) {
            return true;
        }
        if (needed == SerialPorts.Adapter.RJ45 && small) {
            say(player, "wrong_plug");
            return false;
        }
        if (fitted != null) {  // it was what stood in the way
            ports.setAdapter(port, null);
            player.getInventory().placeItemBackInInventory(fitted.item().toStack());
            return true;
        }
        var inventory = player.getInventory();
        int slot = inventory.findSlotMatchingItem(needed.item().toStack());
        if (slot < 0 && !player.hasInfiniteMaterials()) {
            say(player, needed == SerialPorts.Adapter.RJ45 ? "need_rj45_adapter" : "need_adapter");
            return false;
        }
        if (slot >= 0) {
            inventory.getItem(slot).consume(1, player);
        }
        ports.setAdapter(port, needed);
        return true;
    }

    /** Puts an adapter on a COM port without a cable. */
    static void useAdapter(Player player, ItemStack adapter, PcCaseBlockEntity computer, int port) {
        SerialPorts serial = computer.serial();
        int at = CaseBack.isCard(port) && serial.number(port) > 0 && adapter.is(serial.adapterFor(port).item()) ? port : -1;
        if (at < 0 || serial.cable(at) != null || serial.hasAdapter(at)) {
            say(player, at < 0 ? "wrong_port" : "port_taken");
            return;
        }
        serial.setAdapter(at, serial.adapterFor(at));
        adapter.consume(1, player);
        click(player.level(), computer.getBlockPos(), 1.2F);
    }

    /** Whether this cable makes sense between the two. One of them has to be a computer, a terminal, or something that answers. */
    private static boolean fits(ItemStack cable, SerialPeer a, SerialPeer b) {
        if (a.cableItem() != null && b.cableItem() != null || a.isService() && b.isService()) {
            return false;
        }
        return cable.is(a.cableItem() != null ? a.cableItem() : b.cableItem() != null ? b.cableItem() : Registry.SERIAL_CABLE);
    }

    /** The cable of a telephone fits both sizes of a COM port. */
    private static boolean fitsAt(ItemStack cable, SerialPeer peer, int port) {
        return !cable.is(Registry.SERIAL_CABLE.get()) && !(ports(peer, port) instanceof SerialPorts ports && ports.hasSeveral(CaseBack.onShelf(port)));
    }

    /** @param port the part of the back of a case that was clicked, or -1 */
    public static void useSerialCable(Player player, ItemStack cable, BlockEntity clicked, int port) {
        SerialPeer peer = SerialPeer.of(clicked), first = SerialPeer.of(held(player));
        int from = first == null ? -1 : choose(first, HELD.get(player).port), to = choose(peer, port);
        if (isWrongPort(clicked, port, CaseBack.Card.SERIAL, CaseBack.Card.SERIAL_AT, CaseBack.Card.MULTI_SERIAL)) {
            say(player, "wrong_port");
        } else if (!peer.hasPorts()) {
            say(player, "no_serial_port");
        } else if (to < 0) {
            say(player, "port_taken");
        } else if (first == null || first == peer && CaseBack.shelfOf(from) == CaseBack.shelfOf(to) || from < 0
                || !fits(cable, first, peer)) {
            hold(player, clicked.getBlockPos(), to);
            click(player.level(), clicked.getBlockPos(), 1);
            say(player, ports(peer, to) != null ? "cable_to_other" : "cable_to_computer");
        } else if (!first.position().closerThan(peer.position(), SERIAL_LENGTH + 0.5)) {
            say(player, "cable_short");
        } else if ((fitsAt(cable, first, from) || adapt(player, first, from, false)) && (fitsAt(cable, peer, to) || adapt(player, peer, to, false))) {
            SerialPeer.connect(first, from, peer, to);
            HELD.remove(player);
            cable.consume(1, player);
            click(player.level(), clicked.getBlockPos(), 1.2F);
            int number = Math.max(first.number(from), peer.number(to));
            boolean two = ports(first, from) != null && ports(peer, to) != null;
            player.displayClientMessage(two ? Component.translatable("message.tactcraft.serial_connected", first.number(from), peer.number(to))
                    : number == 0 ? Component.translatable("message.tactcraft.connected") : Component.translatable("message.tactcraft.device_connected", number), true);
        }
    }

    // ---- Parallel cable: from a computer to a printer or to a device for games ----

    private static final int PARALLEL_LENGTH = 4;

    /** @param port the part of the back of a case that was clicked, or -1 */
    public static void useParallelCable(Player player, ItemStack cable, BlockEntity clicked, int port) {
        if (isWrongPort(clicked, port, CaseBack.Card.PARALLEL)) {
            say(player, "wrong_port");
            return;
        }
        BlockEntity first = held(player);
        ParallelPeer printer = clicked instanceof ParallelPeer p ? p : first instanceof ParallelPeer p ? p : null;
        PcCaseBlockEntity here = PcCaseBlockEntity.at(clicked, port), computer = here != null ? here : PcCaseBlockEntity.at(first, heldPort(player));
        if (here != null && !here.parallel().hasPorts()) {
            say(player, "no_parallel_port");
            return;
        }
        if (printer != null && printer.parallelSocket() == null) {
            say(player, "no_parallel_port");
            return;
        }
        int pointed = CaseBack.onShelf(here != null ? port : heldPort(player)), at = -1;
        if (computer != null) {
            boolean exact = pointed >= 0 && computer.parallel().number(pointed) > 0;
            at = !exact ? computer.parallel().free() : computer.parallel().cable(pointed) == null ? pointed : -1;
        }
        if (clicked instanceof ParallelPeer p && p.parallelEnd().computerPos() != null || here != null && at < 0) {
            say(player, "port_taken");
        } else if (printer == null || computer == null || at < 0 || printer.parallelEnd().computerPos() != null) {
            hold(player, clicked.getBlockPos(), here != null ? here.firstPort() + at : -1);
            click(player.level(), clicked.getBlockPos(), 1);
            say(player, here != null ? "cable_to_printer" : "cable_to_computer");
        } else if (!printer.getBlockPos().closerThan(computer.getBlockPos(), PARALLEL_LENGTH + 0.5)) {
            say(player, "cable_short");
        } else {
            computer.parallel().connect(printer, at);
            HELD.remove(player);
            cable.consume(1, player);
            click(player.level(), clicked.getBlockPos(), 1.2F);
            player.displayClientMessage(Component.translatable(printer.isPrinter() ? "message.tactcraft.printer_connected" : "message.tactcraft.lpt_connected", computer.parallel().number(at)), true);
        }
    }

    // ---- Coaxial cable: from a radio to its antenna ----

    /** A click with the cable on a radio or an antenna. */
    public static void useCoax(Player player, ItemStack cable, BlockPos clicked) { useCoax(player, cable, clicked, -1); }

    /** @param port the card that was pointed at, or -1 */
    static void useCoax(Player player, ItemStack cable, BlockPos clicked, int port) {
        Level level = player.level();
        Held held = HELD.get(player);
        BlockPos first = held != null && held.dimension() == level.dimension() && level.isLoaded(held.pos()) ? held.pos() : null;
        boolean toAntenna = level.getBlockState(clicked).getBlock() instanceof AntennaBlock;
        BlockPos antenna = toAntenna ? clicked : first, radio = toAntenna ? first : clicked;
        if (antenna == null || radio == null || !(level.getBlockState(antenna).getBlock() instanceof AntennaBlock)
                || !(level.getBlockEntity(radio) instanceof AntennaUser device)
                || !device.takes(((AntennaBlock) level.getBlockState(antenna).getBlock()).kind())) {
            hold(player, clicked, port);
            click(level, clicked, 1);
            say(player, toAntenna ? "cable_to_radio" : "cable_to_antenna");
            return;
        }
        int socket = antennaSocket(device, toAntenna ? held.port() : port);
        if (socket < 0 || AntennaUser.isTaken(level, antenna)) {
            say(player, "port_taken");
        } else if (!radio.closerThan(antenna, RadioDeviceBlockEntity.COAX_LENGTH + 0.5)) {
            say(player, "cable_short");
        } else {
            device.connectAntenna(socket, antenna);
            HELD.remove(player);
            cable.consume(1, player);
            click(level, clicked, 1.2F);
            say(player, device.connectedMessage(socket));
        }
    }

    /** A free socket, the wanted one if possible, or -1. */
    private static int antennaSocket(AntennaUser device, int wanted) {
        if (device instanceof RadioDeviceBlockEntity radio) {
            return radio.freeSocket();
        }
        NetworkPorts network = ((PcCaseBlockEntity) device).network();
        return !network.hasAntennaSocket(wanted) ? network.freeAntennaSocket() : network.antenna(wanted) == null ? wanted : -1;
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
        if (!CaseBack.isCard(port)) {
            return false;
        }
        if (port >= 0 && computer.serial().cable(port) == null && computer.serial().hasAdapter(port)) {
            DeferredItem<Item> adapter = computer.serial().adapter(port).item();
            computer.serial().setAdapter(port, null);
            click(player.level(), computer.getBlockPos(), 0.8F);
            player.getInventory().placeItemBackInInventory(adapter.toStack());
            return true;
        }
        if (computer.serial().number(port) > 0) {
            return unscrewSerial(player, computer, port);
        }
        if (port == computer.videoCard() && computer.kvm() != null) {
            unscrew(player, computer.kvm(), computer.kvm().indexOf(computer.getBlockPos()));
            return true;
        }
        BlockPos monitor = port == computer.videoCard() ? computer.device(PeripheralBlockEntity.Port.VIDEO) : null;
        if (monitor != null) {
            unscrew(player, (MonitorBlockEntity) player.level().getBlockEntity(monitor));
            return true;
        }
        if (port == computer.videoCard() && computer.television() != null) {
            return AvCables.pull(player, (TvBlockEntity) player.level().getBlockEntity(computer.television()), TvInput.RCA);
        }
        if (computer.card(port) == CaseBack.Card.SOUND && computer.soundOutput() != null) {
            return AudioCables.pull(player, (SoundOutput) player.level().getBlockEntity(computer.soundOutput()));
        }
        if (computer.parallel().cable(port) != null) {
            computer.parallel().disconnect(port);
            click(player.level(), computer.getBlockPos(), 0.8F);
            player.getInventory().placeItemBackInInventory(Registry.PARALLEL_CABLE.toStack());
            return true;
        }
        if (computer.network().antenna(port) != null) {
            computer.connectAntenna(port, null);
            click(player.level(), computer.getBlockPos(), 0.8F);
            player.getInventory().placeItemBackInInventory(Registry.COAX_CABLE.toStack());
            return true;
        }
        return NetworkCabling.unscrew(player, computer.network(), port);
    }

    /** Takes a cable out of a COM port. Returns false when there is none. */
    public static boolean unscrewSerial(Player player, ComputerHost computer, int port) {
        if (computer.serial().cable(port) == null) {
            return false;
        }
        DeferredItem<Item> cable = computer.serial().cableItem(port);
        computer.serial().disconnect(port);
        click(player.level(), computer.getBlockPos(), 0.8F);
        if (cable == Registry.MOUSE_SERIAL_ITEM) {
            return true;
        }
        player.getInventory().placeItemBackInInventory(cable.toStack());
        return true;
    }

    // ---- Keyboards and mice: their cords cannot be taken off ----

    /** Plugs a new keyboard or mouse into the nearest computer where it fits. */
    static void plugIntoNearest(BlockEntity device, Player player) {
        BlockEntity nearest = null;
        BlockPos at = device.getBlockPos();
        int range = SerialMouseBlockEntity.CABLE_LENGTH;
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-range, -range, -range), at.offset(range, range, range))) {
            if (at.closerThan(pos, range + 0.5) && (nearest == null || at.distSqr(pos) < at.distSqr(nearest.getBlockPos()))
                    && device.getLevel().getBlockState(pos).hasBlockEntity()
                    && device.getLevel().getBlockEntity(pos) instanceof PeripheralHost host && hasRoom(host, device)) {
                nearest = (BlockEntity) host;
            }
        }
        if (nearest == null || !plug(player, device, nearest, -1)) {
            takePlug(player, device);
        }
    }

    private static boolean hasRoom(PeripheralHost computer, BlockEntity device) {
        if (computer instanceof ServerRackBlockEntity rack && rack.kvm().isEmpty()) {
            return false;
        }
        return device instanceof PeripheralBlockEntity peripheral
                ? peripheral.suits(computer) && computer.device(peripheral.port()) == null : computer instanceof PcCaseBlockEntity pcCase && freeSmall(pcCase) >= 0;
    }

    /** The first free COM port with nine pins, or -1. */
    private static int freeSmall(PcCaseBlockEntity computer) {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            if (computer.serial().number(i) > 0 && computer.serial().cable(i) == null && computer.serial().isSmall(i)) {
                return i;
            }
        }
        return -1;
    }

    static void takePlug(Player player, BlockEntity device) {
        if (device instanceof SerialMouseBlockEntity mouse) {
            mouse.unplug();
            mouse.set(0, null);
        } else if (device instanceof PeripheralBlockEntity peripheral) {
            peripheral.connect(null);
        }
        hold(player, device.getBlockPos());
        click(player.level(), device.getBlockPos(), 0.8F);
        say(player, device instanceof KeyboardBlockEntity ? "keyboard_plug" : "mouse_plug");
    }

    /** Puts the plug of a keyboard or mouse that the player holds into a computer. Returns false when they hold none. */
    static boolean plugIn(Player player, BlockEntity computer, int port) {
        BlockEntity device = held(player);
        boolean loose = device instanceof SerialMouseBlockEntity mouse ? mouse.computerPos() == null
                : device instanceof PeripheralBlockEntity peripheral && peripheral.socket() >= 0 && peripheral.hostPos() == null;
        if (loose && plug(player, device, computer, port)) {
            HELD.remove(player);
        }
        return loose;
    }

    /** Returns false, and says why, when it does not work. */
    private static boolean plug(Player player, BlockEntity device, BlockEntity host, int port) {
        if (device instanceof PeripheralBlockEntity peripheral) {
            String problem = connect(peripheral, (PeripheralHost) host);
            say(player, problem == null ? "connected" : problem);
            return problem == null;
        }
        if (!(host instanceof PcCaseBlockEntity computer)) {
            say(player, "no_mouse_port");
            return false;
        }
        SerialMouseBlockEntity mouse = (SerialMouseBlockEntity) device;
        int nine = freeSmall(computer);
        boolean pointed = CaseBack.isCard(port) && computer.serial().number(port) > 0;
        int at = pointed ? computer.serial().cable(port) == null ? port : -1 : nine >= 0 ? nine : computer.serial().free();
        if (!computer.serial().hasPorts()) {
            say(player, "no_serial_port");
        } else if (at < 0) {
            say(player, "port_taken");
        } else if (!mouse.getBlockPos().closerThan(computer.getBlockPos(), SerialMouseBlockEntity.CABLE_LENGTH + 0.5)) {
            say(player, "cable_short");
        } else if (adapt(player, computer.serial(), at, true)) {
            SerialPeer.connect(computer.serial(), at, mouse, 0);
            click(player.level(), computer.getBlockPos(), 1.2F);
            player.displayClientMessage(Component.translatable("message.tactcraft.device_connected", computer.serial().number(at)), true);
            return true;
        }
        return false;
    }
}
