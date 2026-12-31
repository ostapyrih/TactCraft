package tactcraft.mod.block;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.emulator.SerialEvent;
import tactcraft.emulator.Terminal;
import tactcraft.mod.Registry;
import tactcraft.mod.power.MainsPower;

/** Connects a {@link Terminal} to its serial line and the mains. */
public final class TerminalBlockEntity extends SerialDeviceBlockEntity implements Desk {
    private static final double WATTS = 30;
    /** After a chunk loads, its power network needs a moment. */
    private static final int WAKE_PATIENCE = 100;
    /** 115200 through it is the speed. 9600 is usual. */
    private static final int[] DIVISORS = {12, 48, 96};
    /** Of ten bits each, in a twentieth of a second. */
    private static final int BITS_PER_CHARACTER_AND_SECOND = 200;
    private static final int LONGEST_QUEUE = 40_000;

    private final Terminal terminal = new Terminal();
    private final ScreenSender screen = new ScreenSender();
    private byte[] waiting = new byte[0];
    /** From the clipboard. It goes out like fast typing, since DOS misses what comes while it answers. */
    private byte[] pasted = new byte[0];
    private boolean switchedOff, on;
    private int speed;
    private int ticksSinceLoad;

    public TerminalBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.TERMINAL_ENTITY.get(), pos, state, new MainsPower.Inlet(4, 7, 15.2));
    }

    @Override
    public Vec3 serialSocket() { return new Vec3(8, 7, 15.26); }

    /** It connects to a modem as well as to a computer. */
    @Override
    public DeferredItem<Item> cableItem() { return null; }

    @Override
    protected double demand() { return switchedOff ? 0 : WATTS; }

    @Override
    protected boolean isWorking() { return on; }

    public boolean isOn() { return on; }

    public int baud() { return 115200 / DIVISORS[speed]; }

    public Terminal terminal() { return terminal; }

    void serverTick() {
        if (isCheckTime(this)) {
            checkSerial();
        }
        if (ticksSinceLoad < WAKE_PATIENCE) {
            ticksSinceLoad++;
        }
        boolean now = !switchedOff && (mains().isPresent() || on && ticksSinceLoad < WAKE_PATIENCE);
        if (now != on) {
            on = now;
            if (on) {
                terminal.reset();
                level.playSound(null, worldPosition, Registry.SOUND_MONITOR_ON.get(), SoundSource.BLOCKS, 0.3F, 1);
            } else {
                waiting = pasted = new byte[0];
            }
            changed();
        }
        if (on) {
            speak();
            if (terminal.takeBell()) {
                level.playSound(null, worldPosition, Registry.SOUND_BEEP.get(), SoundSource.BLOCKS, 0.5F, 1);
            }
        }
        screen.send((ServerLevel) level, worldPosition, on ? terminal.frame() : null);
    }

    /** As much as its line carries in a tick. */
    private void speak() {
        if (waiting.length == 0 && pasted.length > 0) {
            say(Arrays.copyOf(pasted, 1));
            pasted = Arrays.copyOfRange(pasted, 1, pasted.length);
        }
        int count = Math.min(waiting.length, baud() / BITS_PER_CHARACTER_AND_SECOND);
        if (count > 0) {
            List<SerialEvent> events = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                events.add(SerialEvent.data(0, waiting[i] & 0xFF, DIVISORS[speed], SerialEvent.FORMAT_8N1));
            }
            waiting = Arrays.copyOfRange(waiting, count, waiting.length);
            send(events);
        }
    }

    private void say(byte[] characters) {
        if (on && waiting.length + characters.length <= LONGEST_QUEUE) {
            byte[] all = Arrays.copyOf(waiting, waiting.length + characters.length);
            System.arraycopy(characters, 0, all, waiting.length, characters.length);
            waiting = all;
        }
    }

    @Override
    public void receive(int port, List<SerialEvent> events) {
        if (on) {
            receive(characters(events, DIVISORS[speed]));
        }
    }

    @Override
    protected void receive(byte[] characters) {
        if (characters.length > 0) {
            terminal.receive(characters);
            setChanged();
        }
    }

    // ---- What players do ----

    @Override
    public void key(int scanCode) {
        byte[] characters = terminal.key(scanCode);
        if (on && characters.length > 0) {
            level.playSound(null, worldPosition, Registry.SOUND_KEY.get(), SoundSource.BLOCKS, 0.3F, 1);
            pasted = new byte[0];  // any key stops it
        }
        say(characters);
    }

    @Override
    public void paste(String text) {
        if (on) {
            pasted = Terminal.typed(text);
        }
    }

    @Override
    public void togglePower(Player player) {
        switchedOff = !switchedOff;
        mains().reset();
        level.playSound(null, worldPosition, Registry.SOUND_POWER_SWITCH.get(), SoundSource.BLOCKS, 0.4F, 1.3F);
        changed();
    }

    public void nextSpeed() {
        speed = (speed + 1) % DIVISORS.length;
        changed();
    }

    // ---- Saving ----

    @Override
    protected void saveCables(CompoundTag tag) {
        super.saveCables(tag);
        tag.putByte("speed", (byte) speed);
        tag.putBoolean("on", on);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("switched_off", switchedOff);
        tag.putByteArray("screen", terminal.save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        speed = Math.floorMod(tag.getByte("speed"), DIVISORS.length);
        on = tag.getBoolean("on");
        if (tag.contains("screen")) {
            switchedOff = tag.getBoolean("switched_off");
            terminal.load(tag.getByteArray("screen"));
        }
    }
}
