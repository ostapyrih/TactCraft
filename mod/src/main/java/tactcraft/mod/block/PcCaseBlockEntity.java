package tactcraft.mod.block;

import java.io.IOException;
import java.util.Arrays;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.emulator.Activity;
import tactcraft.emulator.FloppyType;
import tactcraft.emulator.HeadMove;
import tactcraft.emulator.Machine;
import tactcraft.emulator.RunningComputer;
import tactcraft.mod.Config;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.computer.Battery;
import tactcraft.mod.computer.CaseHeat;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.computer.CaseMenu;
import tactcraft.mod.computer.ComputerManager;
import tactcraft.mod.computer.CaseType;
import tactcraft.mod.computer.Connector.Kind;
import tactcraft.mod.computer.DiskStore;
import tactcraft.mod.computer.MediumSlot;
import tactcraft.mod.computer.HardwareCheck;
import tactcraft.mod.ethernet.Coax;
import tactcraft.mod.ethernet.NetworkPorts;
import tactcraft.mod.network.SoundPayload;
import tactcraft.mod.sound.AudioSource;
import tactcraft.mod.sound.CardSoundSender;
import tactcraft.mod.sound.SoundOutput;
import tactcraft.mod.tv.AvSource;
import tactcraft.mod.tv.TvBlockEntity;
import tactcraft.mod.tv.TvInput;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.radio.AntennaUser;

/** A computer in the world: its parts, whether it is on, and who is watching its screen. */
public class PcCaseBlockEntity extends BlockEntity implements PeripheralHost, AntennaUser, ComputerHost, AvSource, AudioSource, MenuProvider, MainsPower.Appliance {
    private static final int CMOS_SIZE = 128;
    /** Comes before the codes of the keys that an XT did not have. */
    private static final int PREFIX = 0xE0;
    private static final int SCREEN_INTERVAL = 2;
    /** An XT supply loses almost a third of its power as heat. */
    private static final double PSU_EFFICIENCY = 0.7;
    /** After a chunk loads, its power network needs a moment. A computer that slept waits this long for it. */
    private static final int WAKE_PATIENCE = 100;
    /** A hard disk takes five seconds to reach its speed. */
    private static final int SPIN_UP_TICKS = 100;
    private static final int SECOND = 20;
    /** The UPS warns every ten seconds, and every second when it is nearly empty. */
    private static final int UPS_BEEP_INTERVAL = 200, UPS_LAST_BEEP_INTERVAL = 20, UPS_LOW_PERCENT = 20;
    private static final double HEARING_DISTANCE = 24;

    private final CaseInventory parts = new CaseInventory(type()) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            if (level != null && !level.isClientSide) {
                if (isFloppy(slot)) {
                    floppyChanged(slot);
                } else if (slot == MEMORY_CARD) {
                    memoryCardChanged();
                } else if (slot == TAPE) {
                    tapeChanged();
                }
                updateState();
            }
        }
    };
    private UUID id = UUID.randomUUID();
    private byte[] cmos = new byte[CMOS_SIZE];
    private boolean on;
    private final CaseHeat heat = new CaseHeat();
    private final MediumSlot[] floppySlots = {new MediumSlot((machine, disk) -> machine.insertFloppy(0, disk)),
            new MediumSlot((machine, disk) -> machine.insertFloppy(1, disk))};
    private final MediumSlot cardSlot = new MediumSlot(Machine::insertCard), tapeSlot = new MediumSlot(Machine::insertTape);
    private final MainsPower mains = createMains();
    private int ticksOnBattery;
    private int ticksWithoutPower;
    /** Since the switch was pressed. A computer that wakes up has been on for long. */
    private int ticksOn = SPIN_UP_TICKS;
    /** What is connected to the ports. The devices report themselves. */
    private final Map<PeripheralBlockEntity.Port, BlockPos> devices = new EnumMap<>(PeripheralBlockEntity.Port.class);
    private BlockPos kvm;
    /** At the round socket of a CGA. */
    private BlockPos television;
    /** What is at the socket of the sound card. */
    private BlockPos soundOutput;
    private final CardSoundSender cardSound = new CardSoundSender();
    private boolean lookedAround;
    private final CaseFront.Drive[] drives = {CaseFront.Drive.MISSING, CaseFront.Drive.MISSING};

    /** What kind of drive is in each bay, or null. */
    private final FloppyType[] driveTypes = new FloppyType[CaseInventory.DRIVES];
    private boolean cardInReader, streamer, cassette;
    private final CaseBack.Card[] cards = new CaseBack.Card[CaseBack.CARDS];

    private final SerialPorts serial = new SerialPorts(this);
    private final ParallelPorts parallel = new ParallelPorts(this);
    private final NetworkPorts network = new NetworkPorts(this);
    private RunningComputer computer;
    /** Whether the machine knows of a mouse at its round socket. */
    private boolean mouseTold;
    /** Drives the running machine was built with, by slot: its number in the machine, or -1. */
    private final int[] driveNumbers = new int[CaseInventory.DRIVES];
    private int driveCount;
    private final BitSet keysDown = new BitSet(128);
    /** What each player in earshot knows about the sound. */
    private Map<UUID, SoundPayload.State> listeners = new HashMap<>();
    private final ScreenSender screen = new ScreenSender();

    public PcCaseBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.PC_CASE_ENTITY.get(), pos, state);
        Arrays.fill(cards, CaseBack.Card.NONE);
    }

    /** The cord. Called while this object is still being made. */
    MainsPower createMains() {
        return MainsPower.of(this, this::mainsWatts,
                switch (type()) {
                    case XT -> new MainsPower.Inlet(13.1, 2.1, 15.4);
                    case AT -> new MainsPower.Inlet(13.3, 2.6, 15.7);
                    case TOWER, SERVER -> new MainsPower.Inlet(5.4, 12.8, 15.35);
                }, heat::celsius);
    }

    /** The computer behind a port: that of a case, or one of those in a rack. Null for anything else. */
    public static PcCaseBlockEntity at(BlockEntity entity, int port) {
        return entity instanceof PcCaseBlockEntity computer ? computer
                : entity instanceof ServerRackBlockEntity rack && port >= 0 ? rack.server(CaseBack.shelfOf(port)) : null;
    }

    @Override
    public UUID computerId() { return id; }

    public CaseInventory parts() { return parts; }

    public CaseType type() { return ((PcCaseBlock) getBlockState().getBlock()).type(); }

    public boolean isOn() { return on; }

    @Override
    public MainsPower mains() { return mains; }

    /** What the computer takes now, without its monitors, W. */
    public double watts() {
        if (!on) {
            return 0;
        }
        return parts.load(activity(), driveNumbers, ticksOn < SPIN_UP_TICKS) / PSU_EFFICIENCY;
    }

    /** What it takes from the mains, also for its battery, W. */
    double mainsWatts() { return watts() + (isCharging() ? Battery.CHARGING_WATTS : 0); }

    /** For a client, which learns from the block whether a computer is on, unless that is in a rack. */
    void showOn(boolean value) { on = value; }

    /** What the UPS gives: a monitor that was on goes on, from an outlet of the UPS. */
    private double batteryWatts() {
        double watts = watts();
        if (monitor() != null) {
            watts += monitor().batteryWatts();
        }
        return watts;
    }

    boolean isOnBattery() { return on && !mains.isPresent() && hasPower(); }

    // ---- What players do ----

    @Override
    public void togglePower(Player player) {
        play(Registry.SOUND_POWER_SWITCH, worldPosition, 0.6F);
        if (on) {
            switchOff();
            return;
        }
        var fault = HardwareCheck.check(parts, hasPower());
        if (fault.isEmpty() && Config.OVERHEATING.get() && heat.celsius() > CaseHeat.RESTART) {
            fault = java.util.Optional.of(HardwareCheck.Fault.OVERHEATED);
        }
        mains.reset();
        if (fault.isPresent()) {
            if (fault.get().beeps()) {
                play(Registry.SOUND_BEEP, worldPosition, 0.6F);
            }
            player.displayClientMessage(Component.translatable(fault.get().translationKey()), true);
        } else if (ComputerManager.get().isFull()) {
            player.displayClientMessage(Component.translatable("message.tactcraft.too_many"), true);
        } else {
            ticksOn = 0;
            setOn(true);
            if (monitor() != null) {
                monitor().mains().reset();
            }
        }
    }

    /** The reset button. Memory is lost, the power stays on. */
    @Override
    public void reset() {
        play(Registry.SOUND_POWER_SWITCH, worldPosition, 0.4F);
        if (computer != null) {
            computer.submit(Machine::reset);
        }
    }

    /** What an empty hand does to the part of the front it points at. */
    void press(Player player, CaseFront part) {
        if (part == CaseFront.POWER) {
            togglePower(player);
        } else if (part == CaseFront.RESET) {
            reset();
        } else if (part == CaseFront.TAPE) {
            ItemStack tape = parts.getStackInSlot(CaseInventory.TAPE);
            if (!tape.isEmpty()) {
                parts.setStackInSlot(CaseInventory.TAPE, ItemStack.EMPTY);
                player.getInventory().placeItemBackInInventory(tape);
            }
        } else if (part == null) {
            player.displayClientMessage(Component.translatable("message.tactcraft.aim"), true);
        } else if (drives[part.drive] == CaseFront.Drive.EJECTED) {
            int slot = CaseInventory.FIRST_FLOPPY + part.drive;
            ItemStack floppy = parts.getStackInSlot(slot);
            parts.setStackInSlot(slot, ItemStack.EMPTY);
            player.getInventory().placeItemBackInInventory(floppy);
        } else if (drives[part.drive] == CaseFront.Drive.LOADED) {
            if (part.isLever()) {
                parts.eject(part.drive);
            } else {
                player.displayClientMessage(Component.translatable("message.tactcraft.use_lever"), true);
            }
        }
    }

    /** @param drive the one to use if it is free, or -1 for the first that is */
    public void insertFloppy(Player player, ItemStack stack, int drive) {
        for (int i = drive < 0 ? 0 : drive; i < (drive < 0 ? CaseInventory.DRIVES : drive + 1); i++) {
            int slot = CaseInventory.FIRST_FLOPPY + i;
            if (parts.getStackInSlot(slot).isEmpty() && parts.isItemValid(slot, stack)) {
                parts.setStackInSlot(slot, stack.split(1));
                return;
            }
        }
        player.displayClientMessage(Component.translatable("message.tactcraft.no_free_drive"), true);
    }

    /** Puts a memory card into the reader. */
    void insertMemoryCard(Player player, ItemStack stack) {
        boolean free = parts.getStackInSlot(CaseInventory.MEMORY_CARD).isEmpty();
        if (free && parts.isItemValid(CaseInventory.MEMORY_CARD, stack)) {
            parts.setStackInSlot(CaseInventory.MEMORY_CARD, stack.split(1));
        } else {
            player.displayClientMessage(Component.translatable(free ? "message.tactcraft.no_card_reader" : "message.tactcraft.card_slot_taken"), true);
        }
    }

    void insertTape(Player player, ItemStack stack) {
        if (parts.getStackInSlot(CaseInventory.TAPE).isEmpty() && parts.isItemValid(CaseInventory.TAPE, stack)) {
            parts.setStackInSlot(CaseInventory.TAPE, stack.split(1));
        } else {
            player.displayClientMessage(Component.translatable(hasStreamer() ? "message.tactcraft.tape_slot_taken" : "message.tactcraft.no_streamer"), true);
        }
    }

    public boolean hasStreamer() {
        return level != null && level.isClientSide ? streamer : !parts.getStackInSlot(CaseInventory.TAPE_DRIVE).isEmpty();
    }

    public boolean hasCassette() {
        return level != null && level.isClientSide ? cassette : !parts.getStackInSlot(CaseInventory.TAPE).isEmpty();
    }

    private void tapeChanged() {
        ItemStack stack = parts.getStackInSlot(CaseInventory.TAPE);
        DiskStore.identify(stack);
        play(stack.isEmpty() ? Registry.SOUND_FLOPPY_EJECT : Registry.SOUND_FLOPPY_INSERT, worldPosition, 0.5F);
        if (computer != null) {
            tapeSlot.put(computer, stack);
        }
    }

    void takeMemoryCard(Player player) {
        ItemStack card = parts.getStackInSlot(CaseInventory.MEMORY_CARD);
        if (!card.isEmpty()) {
            parts.setStackInSlot(CaseInventory.MEMORY_CARD, ItemStack.EMPTY);
            player.getInventory().placeItemBackInInventory(card);
        }
    }

    /** Whether a memory card sticks in the reader. */
    public boolean hasMemoryCard() {
        return level != null && level.isClientSide ? cardInReader : !parts.getStackInSlot(CaseInventory.MEMORY_CARD).isEmpty();
    }

    /** A key event from a player. Ignored without a keyboard, as is everything typed at a switched-off computer. */
    @Override
    public void key(int scanCode) {
        if (computer != null && hasKeyboard()) {
            computer.submit(machine -> machine.key(scanCode));
            if (scanCode == PREFIX) {
                return;
            }
            boolean pressed = scanCode < 0x80;
            if (pressed && !keysDown.get(scanCode)) {  // a key that repeats clicks once
                play(Registry.SOUND_KEY, worldPosition, 0.3F);
            }
            keysDown.set(scanCode & 0x7F, pressed);
        }
    }

    @Override
    public void paste(String text) {
        if (computer != null && hasKeyboard()) {
            computer.submit(machine -> machine.paste(text));
            play(Registry.SOUND_KEY, worldPosition, 0.3F);
        }
    }

    /** Behind a switch box only the computer that is selected hears the keys. */
    private boolean hasKeyboard() {
        ScreenSwitch box = screenSwitch();
        return box == null ? device(PeripheralBlockEntity.Port.KEYBOARD) != null
                : box.device(PeripheralBlockEntity.Port.KEYBOARD) != null && box.selectedComputer() == this;
    }

    private boolean hasPs2Mouse() { return (screenSwitch() == null ? this : screenSwitch()).device(PeripheralBlockEntity.Port.MOUSE) != null; }

    private SerialMouseBlockEntity serialMouse() {
        for (int i = 0; i < SerialPorts.MAX; i++) {
            if (serial.cable(i) != null && SerialPeer.at(level, serial.cable(i)) instanceof SerialMouseBlockEntity mouse) {
                return mouse;
            }
        }
        return null;
    }

    @Override
    public boolean hasMouse() {
        return serialMouse() != null || (level.isClientSide ? type().hasPs2()
                && Connections.search(level, worldPosition, PeripheralBlockEntity.Port.MOUSE) != null : hasPs2Mouse());
    }

    @Override
    public void mouse(int x, int y, int buttons) {
        if (computer != null && hasPs2Mouse()) {
            computer.submit(machine -> machine.moveMouse(x, y, buttons));
        } else if (computer != null && serialMouse() != null) {
            serialMouse().move(x, y, buttons);
        }
    }

    // ---- Life of the machine ----

    void serverTick() {
        if (!lookedAround) {
            lookedAround = true;
            updateState();
            for (Direction side : Direction.values()) {
                // Keyboards from before 0.3 have no block entity until somebody asks for it.
                if (level.getBlockState(worldPosition.relative(side)).getBlock() instanceof KeyboardBlock) {
                    level.getBlockEntity(worldPosition.relative(side));
                }
            }
        }
        serial.check();
        parallel.check();
        network.check();
        useBattery();
        if (level.getGameTime() % SECOND == 0) {
            warmUp();
        }
        if (on && !hasPower()) {
            powerFailed();
        } else {
            ticksWithoutPower = 0;
        }
        if (on && computer == null && hasPower()) {
            start();
        }
        if (computer != null) {
            ticksOn = Math.min(ticksOn + 1, SPIN_UP_TICKS);
            if (hasPs2Mouse() != mouseTold) {
                mouseTold = !mouseTold;
                boolean there = mouseTold;
                computer.submit(machine -> machine.setMouse(there));
            }
            computer.tick();
            if (computer.hasFailed()) {
                TactCraft.LOG.error("The computer at {} crashed and was switched off", worldPosition);
                switchOff();
            } else {
                observe(computer.output());
                serial.exchange(computer);
                parallel.exchange(computer);
                network.exchange(computer);
            }
        }
        if (level.getGameTime() % SCREEN_INTERVAL == 0) {
            sendScreen();
        }
        sendSound();
    }

    void sendScreen() { screen.send((ServerLevel) level, worldPosition, frame()); }

    // ---- Cables ----

    /** The switch box at the ports for the monitor, the keyboard and the mouse, or null. */
    public KvmBlockEntity kvm() {
        return kvm != null && level.isLoaded(kvm) && level.getBlockEntity(kvm) instanceof KvmBlockEntity box
                && box.indexOf(worldPosition) >= 0 ? box : null;
    }

    /** What stands between this computer and its monitor, keyboard and mouse, or null. */
    ScreenSwitch screenSwitch() { return kvm(); }

    /** Returns false when something else is at one of the ports. */
    boolean attach(KvmBlockEntity box) {
        if (kvm() != null) {
            return kvm() == box;
        }
        for (PeripheralBlockEntity.Port port : PeripheralBlockEntity.Port.values()) {
            if (device(port) != null) {
                return false;
            }
        }
        kvm = box.getBlockPos().immutable();
        cablesChanged();
        return true;
    }

    /** The position of the switch box when there is one. */
    @Override
    public BlockPos device(PeripheralBlockEntity.Port port) {
        ScreenSwitch box = screenSwitch();
        return box != null ? box.getBlockPos() : PeripheralHost.check(level, worldPosition, devices, port);
    }

    @Override
    public boolean attach(PeripheralBlockEntity device) {
        BlockPos other = device(device.port());
        if (other != null && !other.equals(device.getBlockPos())) {
            return false;
        }
        devices.put(device.port(), device.getBlockPos());
        return true;
    }

    @Override
    public SerialPorts serial() { return serial; }

    public ParallelPorts parallel() { return parallel; }

    public NetworkPorts network() { return network; }

    // ---- The antenna of a wireless card. Its number is that of the slot. ----

    @Override
    public boolean usesAntenna(BlockPos antenna) { return network.usesAntenna(antenna); }

    @Override
    public boolean takes(AntennaBlock.Kind kind) { return true; }

    @Override
    public void connectAntenna(int socket, BlockPos pos) { network.connectAntenna(socket, pos); }

    @Override
    public String connectedMessage(int socket) { return "connected"; }

    /** Which computer of its block this is. */
    int shelf() { return 0; }

    /** What another block calls the first port of this computer. */
    @Override
    public int firstPort() { return shelf() * CaseBack.SHELF; }

    /** Name of a network card for the cables. */
    public Coax.Node networkNode(int card) { return new Coax.Node(worldPosition, card); }

    /** Whether others look after its network cables. */
    public boolean isMounted() { return false; }

    /** Where a cable leaves the computer, in blocks from the corner of its block. @param up see {@link CaseBack#socket} */
    public Vec3 socket(int place, double up) { return CaseBack.socket(getBlockState(), place, up); }

    public final Vec3 socket(int place) { return socket(place, 0); }

    /** Whether the brackets of its cards lie. */
    public boolean isLying() { return CaseBack.isLying(type()); }

    /** The machine, or null when it is not running. */
    @Override
    public RunningComputer running() { return computer; }

    @Override
    public void cablesChanged() {
        setChanged();
        tellClients();
    }

    void tellClients() { level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS); }

    /** Shows a new state of the block. */
    void show(BlockState next) { level.setBlock(worldPosition, next, Block.UPDATE_CLIENTS); }

    private MonitorBlockEntity monitor() {
        ScreenSwitch box = screenSwitch();
        if (box != null && box.selectedComputer() != this) {
            return null;
        }
        BlockPos pos = (box == null ? this : box).device(PeripheralBlockEntity.Port.VIDEO);
        return pos == null ? null : (MonitorBlockEntity) level.getBlockEntity(pos);
    }

    // ---- Battery and heat ----

    private ItemStack ups() { return parts.getStackInSlot(CaseInventory.UPS); }

    private boolean isCharging() { return !ups().isEmpty() && Battery.charge(ups()) < Battery.CAPACITY; }

    private boolean hasPower() { return mains.isPresent() || !ups().isEmpty() && Battery.charge(ups()) > 0; }

    /** Charge of the UPS in percent, or -1 without one. */
    public int batteryPercent() { return ups().isEmpty() ? -1 : Battery.percent(ups()); }

    public CaseHeat heat() { return heat; }

    private void useBattery() {
        ItemStack ups = ups();
        boolean fullSecond = level.getGameTime() % SECOND == 0;
        if (mains.isPresent() || !on || ups.isEmpty()) {
            ticksOnBattery = 0;
            if (mains.isPresent() && isCharging() && fullSecond) {
                Battery.charge(ups, 1);
                setChanged();
            }
            return;
        }
        if (Battery.charge(ups) > 0) {
            if (fullSecond) {
                Battery.drain(ups, batteryWatts(), 1);
                setChanged();
            }
            int interval = Battery.percent(ups) <= UPS_LOW_PERCENT ? UPS_LAST_BEEP_INTERVAL : UPS_BEEP_INTERVAL;
            // The first second is silent: after loading a chunk the mains take a moment to return.
            if (++ticksOnBattery >= SECOND && (ticksOnBattery - SECOND) % interval == 0) {
                play(Registry.SOUND_UPS_BEEP, worldPosition, 0.5F);
            }
        }
    }

    /** One second of heating or cooling, and what heat does to a running machine. */
    private void warmUp() {
        double ambient = CaseHeat.ambient(level.getBiome(worldPosition).value().getBaseTemperature(),
                level.dimensionType().ultraWarm(), ComputerManager.get().countActiveNear(this));
        double inside = on ? parts.load(activity(), driveNumbers, ticksOn < SPIN_UP_TICKS) / PSU_EFFICIENCY : 0;
        heat.step(1, inside, ambient, on, parts.has(Kind.FAN), openSides());
        if (computer == null || !Config.OVERHEATING.get() || heat.celsius() < CaseHeat.UNSTABLE) {
            return;
        }
        ((ServerLevel) level).sendParticles(ParticleTypes.SMOKE, worldPosition.getX() + 0.5, worldPosition.getY() + 0.4,
                worldPosition.getZ() + 0.5, 3, 0.25, 0.05, 0.25, 0.01);
        if (heat.celsius() >= CaseHeat.LIMIT) {
            play(Registry.SOUND_POWER_FAIL, worldPosition, 0.5F);
            switchOff();
        } else if (level.random.nextDouble() < heat.faultChance()) {
            computer.submit(machine -> machine.corruptMemory(java.util.concurrent.ThreadLocalRandom.current()));
        }
    }

    /** Sides where air can pass. Wires, keyboards and monitors leave room; walls do not. */
    int openSides() {
        int open = 0;
        for (Direction side : Direction.values()) {
            BlockPos pos = worldPosition.relative(side);
            if (side != Direction.DOWN && !(level.getBlockState(pos).isSolidRender(level, pos))) {
                open++;
            }
        }
        return open;
    }

    private Activity activity() { return computer == null ? Activity.IDLE : computer.output().activity(); }

    /** Memory is lost, disks are not. */
    private void powerFailed() {
        if (computer != null) {
            play(Registry.SOUND_POWER_FAIL, worldPosition, 0.5F);
            switchOff();
        } else if (++ticksWithoutPower > WAKE_PATIENCE && ComputerManager.get().isReady(id)) {
            ComputerManager.get().forget(id);
            setOn(false);
        }
    }

    private void start() {
        ComputerManager manager = ComputerManager.get();
        if (manager == null || !manager.isReady(id)) {
            return;  // still writing files from last time
        }
        if (HardwareCheck.check(parts, true).isPresent()) {
            setOn(false);
            return;
        }
        for (int slot = 0; slot < CaseInventory.SIZE; slot++) {
            DiskStore.identify(parts.getStackInSlot(slot));
        }
        driveCount = 0;
        for (int i = 0; i < CaseInventory.DRIVES; i++) {
            boolean connected = HardwareCheck.hasFloppyController(parts)
                    && !parts.getStackInSlot(CaseInventory.FIRST_DRIVE + i).isEmpty();
            driveNumbers[i] = connected ? driveCount++ : -1;
        }
        boolean awake;
        try {
            mouseTold = false;
            awake = manager.isAsleep(id);
            computer = manager.start(this, parts, cmos.clone());
            serial.started(computer);
            parallel.started();
            network.started(computer);
            setChanged();
        } catch (IOException | RuntimeException e) {
            TactCraft.LOG.error("The computer at {} cannot start", worldPosition, e);
            setOn(false);
            return;
        }
        reportStart(awake);
    }

    private void observe(RunningComputer.Output output) {
        if (!java.util.Arrays.equals(output.cmos(), cmos)) {
            cmos = output.cmos();
            setChanged();
        }
    }

    private void floppyChanged(int slot) {
        int bay = slot - CaseInventory.FIRST_FLOPPY;
        ItemStack stack = parts.getStackInSlot(slot);
        DiskStore.identify(stack);
        CaseFront.Drive before = drives[bay], now = lookAt(bay);
        if (now == CaseFront.Drive.LOADED) {
            play(Registry.SOUND_FLOPPY_INSERT, worldPosition, 0.5F);
        } else if (before == CaseFront.Drive.LOADED) {
            play(Registry.SOUND_FLOPPY_EJECT, worldPosition, 0.5F);
        }
        if (computer != null && driveNumbers[bay] >= 0) {
            int drive = driveNumbers[bay];
            floppySlots[drive].put(computer, parts.readableFloppy(bay));
        }
    }

    private void memoryCardChanged() {
        ItemStack stack = parts.getStackInSlot(CaseInventory.MEMORY_CARD);
        DiskStore.identify(stack);
        play(stack.isEmpty() ? Registry.SOUND_FLOPPY_EJECT : Registry.SOUND_FLOPPY_INSERT, worldPosition, 0.3F);
        if (computer != null) {
            cardSlot.put(computer, stack);
        }
    }

    // ---- The front, as players see it ----

    public CaseFront.Drive drive(int number) { return drives[number]; }

    /** What kind of drive is there, or null. */
    public FloppyType driveType(int number) { return driveTypes[number]; }

    private CaseFront.Drive lookAt(int drive) {
        return parts.getStackInSlot(CaseInventory.FIRST_DRIVE + drive).isEmpty() ? CaseFront.Drive.MISSING
                : parts.getStackInSlot(CaseInventory.FIRST_FLOPPY + drive).isEmpty() ? CaseFront.Drive.EMPTY
                : parts.isEjected(drive) ? CaseFront.Drive.EJECTED : CaseFront.Drive.LOADED;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("front", new int[] {drives[0].ordinal(), drives[1].ordinal(),
                driveTypes[0] == null ? -1 : driveTypes[0].ordinal(), driveTypes[1] == null ? -1 : driveTypes[1].ordinal()});
        tag.putBoolean("memory_card", hasMemoryCard());
        if (kvm() != null) {
            tag.put("kvm", NbtUtils.writeBlockPos(kvm));
        }
        if (television() != null) {
            tag.put("television", NbtUtils.writeBlockPos(television));
        }
        if (soundOutput() != null) {
            tag.put("sound", NbtUtils.writeBlockPos(soundOutput));
        }
        tag.putBoolean("streamer", hasStreamer());
        tag.putBoolean("cassette", hasCassette());
        tag.putIntArray("back", Arrays.stream(cards).mapToInt(Enum::ordinal).toArray());
        serial.save(tag);
        parallel.save(tag);
        network.save(tag);
        network.saveAntennas(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    /** A CGA has a second socket for a television, and serves both. */
    @Override
    public boolean hasSocket(TvInput kind) { return kind == TvInput.RCA && !isMounted() && videoCard() >= 0 && card(videoCard()) == CaseBack.Card.CGA; }

    @Override
    public BlockPos television(TvInput kind) {
        return kind == TvInput.RCA && television != null && level.isLoaded(television) && level.getBlockEntity(television) instanceof TvBlockEntity tv
                && worldPosition.equals(tv.source(TvInput.RCA)) ? television : null;
    }

    @Override
    public boolean attachTelevision(TvInput kind, BlockPos pos) {
        BlockPos other = television();
        if (other != null && !other.equals(pos)) {
            return false;
        }
        if (!pos.equals(television)) {
            television = pos.immutable();
            tellClients();
        }
        return true;
    }

    @Override
    public boolean hasAudioSocket() { return !isMounted() && soundCard() >= 0; }

    /** The place of the sound card, or -1. */
    public int soundCard() {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            if (card(i) == CaseBack.Card.SOUND) {
                return i;
            }
        }
        return -1;
    }

    private SoundOutput soundOutputEntity() {
        return soundOutput != null && level.isLoaded(soundOutput) && level.getBlockEntity(soundOutput) instanceof SoundOutput output
                && worldPosition.equals(output.soundSource()) ? output : null;
    }

    @Override
    public BlockPos soundOutput() { return soundOutputEntity() == null ? null : soundOutput; }

    @Override
    public boolean attachSound(BlockPos pos) {
        BlockPos other = soundOutput();
        if (other != null && !other.equals(pos)) {
            return false;
        }
        if (!pos.equals(soundOutput)) {
            soundOutput = pos.immutable();
            tellClients();
        }
        return true;
    }

    /** The card behind a bracket, NONE for a socket of the motherboard. The client knows nothing else about the parts. */
    @Override
    public CaseBack.Card card(int place) {
        if (!CaseBack.isCard(place)) {
            return CaseBack.Card.NONE;
        }
        int position = CaseBack.cardOf(place);
        return level != null && level.isClientSide ? cards[position]
                : CaseBack.Card.of(parts.getStackInSlot(CaseInventory.cardSlot(position)));
    }

    /** Position of the first video card, or -1. */
    public int videoCard() {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            if (card(i).isVideo()) {
                return i;
            }
        }
        return -1;
    }

    private void switchOff() {
        stop(false);
        setOn(false);
    }

    /** Freezes the machine until the chunk or the server comes back. */
    @Override
    public void sleep() { stop(true); }

    private void stop(boolean asleep) {
        if (computer != null) {
            ComputerManager.get().stop(this, computer, driveCount, asleep);
            boolean kept = asleep && !computer.hasFailed();
            computer = null;
            serial.stopped();
            network.stopped();
            keysDown.clear();
            reportStop(kept);
        }
    }

    private void setOn(boolean value) {
        on = value;
        setChanged();
        updateState();
    }

    void updateState() {
        if (isRemoved()) {
            return;
        }
        boolean changed = false;
        for (int i = 0; i < CaseInventory.DRIVES; i++) {
            CaseFront.Drive now = lookAt(i);
            FloppyType type = HardwareCheck.driveType(parts.getStackInSlot(CaseInventory.FIRST_DRIVE + i));
            changed |= now != drives[i] || type != driveTypes[i];
            drives[i] = now;
            driveTypes[i] = type;
        }
        for (int i = 0; i < CaseBack.CARDS; i++) {
            CaseBack.Card now = card(i);
            changed |= now != cards[i];
            cards[i] = now;
        }
        changed |= cardInReader != hasMemoryCard() || streamer != hasStreamer() || cassette != hasCassette();
        cardInReader = hasMemoryCard();
        streamer = hasStreamer();
        cassette = hasCassette();
        BlockState state = getBlockState();
        // The model has only the first drive. The client draws the second one and floppies that stick out.
        BlockState next = state.setValue(PcCaseBlock.ON, on).setValue(PcCaseBlock.DISK, drives[0] == CaseFront.Drive.LOADED);
        if (next != state) {
            show(next);
        }
        if (changed) {
            tellClients();
        }
    }

    /** The block is gone: lose the memory, drop the parts. */
    void dismantle() {
        stop(false);
        on = false;
        sendSound();
        network.disconnectAll();
        dropCables();
        for (int slot = 0; slot < CaseInventory.SIZE; slot++) {
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
                    parts.getStackInSlot(slot));
        }
    }

    void dropCables() {
        for (int count = parallel.disconnectAll(); count > 0; count--) {
            Cables.drop(level, worldPosition, Registry.PARALLEL_CABLE);
        }
        serial.dropAll();
    }

    /** Takes the computer with all its parts, and leaves an empty one here. Its cables fall off. */
    ItemStack pack() {
        stop(false);
        on = false;
        sendSound();
        if (!isMounted()) {
            network.disconnectAll();
        }
        dropCables();
        CompoundTag tag = saveWithoutMetadata(level.registryAccess());
        List.of("serial", "serial_adapters", "serial_rj45", "parallel").forEach(tag::remove);
        tag.remove("computer");  // a copy from creative mode must be another one
        mainsTag().getAllKeys().forEach(tag::remove);
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        BlockItem.setBlockEntityData(stack, getType(), tag);
        for (int slot = 0; slot < CaseInventory.SIZE; slot++) {
            parts.setStackInSlot(slot, ItemStack.EMPTY);
        }
        return stack;
    }

    /** In creative mode the item stays in the hand, but its disks are in the world now. */
    static void forget(Player player, ItemStack stack) {
        if (player.hasInfiniteMaterials()) {
            stack.remove(DataComponents.BLOCK_ENTITY_DATA);
        }
    }

    /** What VoltCraft keeps belongs to the place, not to the computer. */
    private CompoundTag mainsTag() {
        CompoundTag tag = new CompoundTag();
        mains.save(tag);
        return tag;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        mains.attach();
        if (!level.isClientSide) {
            LOADED.add(this);
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        sleep();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        LOADED.remove(this);
        stop(false);  // does nothing after onChunkUnloaded
        mains.detach();
    }

    // ---- Sound ----

    private void play(Supplier<SoundEvent> sound, BlockPos pos, float volume) {
        level.playSound(null, pos, sound.get(), SoundSource.BLOCKS, volume, 1);
    }

    /** What the synthesizer on the sound card plays now, or null. */
    public byte[] synthRegisters() { return computer == null ? null : computer.synthRegisters(); }

    /** Tells the players in earshot what the machine does. Their games make the sound of it. */
    private void sendSound() {
        SoundOutput speakers = soundOutputEntity();
        cardSound.send((ServerLevel) level, speakers != null && speakers.loudness() > 0 ? speakers : null,
                computer == null ? List.of() : computer.takeSounds(), synthRegisters());
        List<HeadMove> moves = computer == null ? List.of() : computer.takeHeadMoves();
        if (computer == null && listeners.isEmpty()) {
            return;
        }
        SoundPayload.State state = SoundPayload.State.OFF;
        if (computer != null) {
            RunningComputer.Output output = computer.output();
            state = new SoundPayload.State(true, parts.has(Kind.HARD_DISK), output.activity().floppyMotors(),
                    (float) output.speakerHz());
        }
        Map<UUID, SoundPayload.State> next = new HashMap<>();
        for (ServerPlayer player : ((ServerLevel) level).players()) {
            if (!player.blockPosition().closerThan(worldPosition, HEARING_DISTANCE) || !player.connection.hasChannel(SoundPayload.TYPE)) {
                continue;
            }
            SoundPayload.State known = listeners.get(player.getUUID());
            if (computer != null) {
                next.put(player.getUUID(), state);
            }
            if (computer == null ? known != null : !state.equals(known) || !moves.isEmpty()) {
                player.connection.send(new SoundPayload(worldPosition, shelf(), (int) level.getGameTime(), ticksOn, state, moves));
            }
        }
        listeners = next;
    }

    // ---- Menu and saving ----

    @Override
    public Component getDisplayName() { return getBlockState().getBlock().getName(); }

    @Override
    public AbstractContainerMenu createMenu(int window, Inventory inventory, Player player) {
        return new CaseMenu(window, inventory, parts, this,
                ContainerLevelAccess.create(level, worldPosition));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("parts", parts.serializeNBT(registries));
        tag.putUUID("computer", id);
        tag.putByteArray("cmos", cmos);
        tag.putBoolean("on", on);
        mains.save(tag);
        serial.save(tag);
        parallel.save(tag);
        network.saveAntennas(tag);
        if (!Double.isNaN(heat.celsius())) {
            tag.putDouble("celsius", heat.celsius());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        serial.load(tag);
        parallel.load(tag);
        network.loadAntennas(tag);
        if (tag.contains("front")) {  // sent to a client, which knows nothing else
            int[] front = tag.getIntArray("front");
            for (int i = 0; i < CaseInventory.DRIVES; i++) {
                drives[i] = CaseFront.Drive.values()[front[i]];
                int type = front[CaseInventory.DRIVES + i];
                driveTypes[i] = type < 0 ? null : FloppyType.values()[type];
            }
            network.load(tag);
            cardInReader = tag.getBoolean("memory_card");
            kvm = NbtUtils.readBlockPos(tag, "kvm").orElse(null);
            television = NbtUtils.readBlockPos(tag, "television").orElse(null);
            soundOutput = NbtUtils.readBlockPos(tag, "sound").orElse(null);
            streamer = tag.getBoolean("streamer");
            cassette = tag.getBoolean("cassette");
            int[] back = tag.getIntArray("back");
            for (int i = 0; i < CaseBack.CARDS; i++) {
                cards[i] = CaseBack.Card.values()[back[i]];
            }
            return;
        }
        parts.deserializeNBT(registries, tag.getCompound("parts"));
        if (tag.hasUUID("computer")) {
            id = tag.getUUID("computer");
        }
        cmos = Arrays.copyOf(tag.getByteArray("cmos"), CMOS_SIZE);
        on = tag.getBoolean("on");
        mains.load(tag);
        if (tag.contains("celsius")) {
            heat.set(tag.getDouble("celsius"));
        }
    }
}
