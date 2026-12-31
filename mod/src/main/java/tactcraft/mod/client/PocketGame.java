package tactcraft.mod.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import tactcraft.console.PocketKhlop;
import tactcraft.console.PocketRom;
import tactcraft.mod.TactCraft;
import tactcraft.mod.console.Cartridges;
import tactcraft.mod.network.PocketPayloads;
import tactcraft.mod.network.PocketPayloads.Mode;
import tactcraft.mod.network.PocketPayloads.Reason;

/**
 * The game in the pocket console that this player holds, on a thread of its own. Alone it runs at once, without the server.
 * With a cable it computes both consoles, with the buttons that the server tells.
 */
final class PocketGame {
    private static final ResourceLocation TEXTURE = TactCraft.id("pocket_console");
    private static final int FRAMES_PER_TICK = 3, KEEP_FRAMES = 600, KEPT_ROMS = 8, PATIENCE_SECONDS = 20;
    private static final long FRAME_NANOS = 16_742_706;
    private static final float LOUDNESS = 0.6F;
    private static final Map<Long, CompletableFuture<PocketRom>> ROMS = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, CompletableFuture<PocketRom>> eldest) { return size() > KEPT_ROMS; }
    };
    private static PocketGame current;

    private final PocketPayloads.Open open;
    private final CompletableFuture<PocketRom> rom;
    private final ArrayDeque<CustomPacketPayload> orders = new ArrayDeque<>();
    private final int[] picture = new int[PocketKhlop.WIDTH * PocketKhlop.HEIGHT];
    private final GameSound sound = new GameSound();
    private final StreamedSound playing = new StreamedSound(null, PocketKhlop.SOUND_RATE, GameSound.PIECE_MILLIS, sound::take);
    private volatile int buttons;
    private volatile boolean waiting, linked, hasPicture;
    private boolean ending, fresh;
    private Runnable afterwards;
    private DynamicTexture texture;

    private PocketGame(PocketPayloads.Open open) {
        this.open = open;
        rom = rom(open.cartridge(), open.romId());
        sound.setLoudness(LOUDNESS);
        Thread thread = new Thread(this::run, "TactCraft pocket console");
        thread.setDaemon(true);
        thread.start();
    }

    static void receive(CustomPacketPayload payload) {
        switch (payload) {
            case PocketPayloads.Open open -> {
                clear();
                current = new PocketGame(open);
                Minecraft.getInstance().setScreen(new PocketScreen(current));
            }
            case PocketPayloads.RomFile file -> read(file.file(), file.romId());
            case PocketPayloads.Cable cable -> LinkCables.show(cable);
            case PocketPayloads.Change change when change.mode() == Mode.CLOSE -> {
                if (Minecraft.getInstance().screen instanceof PocketScreen screen) {
                    screen.onClose();
                }
            }
            default -> {
                if (current != null) {
                    current.order(payload);
                }
            }
        }
    }

    static void clear() {
        if (current != null) {
            current.end(null);
        }
    }

    /** Called for both consoles of a cable; the files of the mod are at hand, others have to come first. */
    private static CompletableFuture<PocketRom> rom(String cartridge, long id) {
        CompletableFuture<PocketRom> known = ROMS.get(id);
        if (known != null && !known.isCompletedExceptionally()) {
            return known;
        }
        CompletableFuture<PocketRom> rom = new CompletableFuture<>();
        ROMS.put(id, rom);
        if (cartridge.startsWith(Cartridges.FILE) || cartridge.startsWith(Cartridges.WRITTEN)) {
            PacketDistributor.sendToServer(new PocketPayloads.RomFile(id, new byte[0]));
        } else {
            try {
                read(Cartridges.ofTheMod(cartridge), id);
            } catch (IOException e) {
                rom.completeExceptionally(e);
            }
        }
        return rom;
    }

    private static void read(byte[] file, long id) {
        CompletableFuture<PocketRom> expected = ROMS.get(id);
        if (expected == null) {
            return;
        }
        try {
            PocketRom rom = PocketRom.of(file);
            if (rom.id() != id) {
                throw new IllegalArgumentException("another one");
            }
            expected.complete(rom);
        } catch (IllegalArgumentException e) {
            expected.completeExceptionally(e);
        }
    }

    // ---- For the screen ----

    boolean isColoured() { return open.coloured(); }

    java.util.UUID device() { return open.device(); }

    /** Whether it stands still until the other player is there, too. */
    boolean isWaiting() { return waiting; }

    boolean isLinked() { return linked; }

    void press(int now) {
        if (now != buttons) {
            buttons = now;
            PacketDistributor.sendToServer(new PocketPayloads.Buttons((byte) now));
        }
    }

    void tick() { playing.keepPlaying(); }

    /** Sends the last state. @param then what to do after that, or null */
    void end(Runnable then) {
        if (current == this) {
            current = null;
        }
        synchronized (this) {
            if (ending) {
                return;
            }
            ending = true;
            afterwards = then;
            notifyAll();
        }
        playing.stop();
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(TEXTURE);
            texture = null;
        }
    }

    private synchronized void order(CustomPacketPayload payload) {
        orders.add(payload);
        notifyAll();
    }

    ResourceLocation texture() {
        if (!hasPicture) {
            return null;
        }
        if (texture == null) {
            texture = new DynamicTexture(PocketKhlop.WIDTH, PocketKhlop.HEIGHT, false);
            Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
        }
        synchronized (picture) {
            if (!fresh) {
                return TEXTURE;
            }
            fresh = false;
            NativeImage image = texture.getPixels();
            for (int y = 0, i = 0; y < PocketKhlop.HEIGHT; y++) {
                for (int x = 0; x < PocketKhlop.WIDTH; x++) {
                    image.setPixelRGBA(x, y, picture[i++]);
                }
            }
        }
        texture.upload();
        return TEXTURE;
    }

    // ---- On its own thread ----

    private void run() {
        try {
            PocketRom rom = this.rom.get(PATIENCE_SECONDS, TimeUnit.SECONDS);
            byte[] state = Cartridges.unpack(open.state());
            PocketKhlop console = state == null || state.length == 0 ? null : PocketKhlop.load(rom, state);
            if (console == null || console.isColoured() != open.coloured()) {  // it may have got its colours since then
                console = new PocketKhlop(rom, ThreadLocalRandom.current().nextInt(1 << 14), open.coloured());
                byte[] battery = Cartridges.unpack(open.battery());
                if (battery != null) {
                    console.insertBattery(battery);
                }
            }
            play(rom, console);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException | ExecutionException | TimeoutException e) {
            TactCraft.LOG.error("The game in the pocket console has stopped", e);
            Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(new PocketPayloads.Save(Reason.CLOSED, true, new byte[0])));
        }
    }

    private void play(PocketRom rom, PocketKhlop mine) throws InterruptedException, ExecutionException, TimeoutException {
        PocketKhlop other = null;
        boolean second = false;
        int frames = 0;
        long due = System.nanoTime();
        while (true) {
            CustomPacketPayload order;
            int behind;
            synchronized (this) {
                while ((waiting || other != null) && orders.isEmpty() && !ending) {
                    wait();
                }
                if (ending) {
                    break;
                }
                order = orders.poll();
                behind = orders.size();
            }
            switch (order) {
                case PocketPayloads.Change change -> {
                    other = null;
                    linked = waiting = change.mode() == Mode.HOLD;
                    if (waiting) {
                        send(Reason.HELD, mine, null);
                    }
                }
                case PocketPayloads.Pair pair -> {
                    // Files are asked for on the thread of Minecraft
                    PocketRom otherRom = CompletableFuture.supplyAsync(() -> rom(pair.otherCartridge(), pair.otherRomId()), Minecraft.getInstance())
                            .thenCompose(coming -> coming).get(PATIENCE_SECONDS, TimeUnit.SECONDS);
                    second = pair.second();
                    mine = PocketKhlop.load(rom, Cartridges.unpack(second ? pair.secondState() : pair.firstState()));
                    other = PocketKhlop.load(otherRom, Cartridges.unpack(second ? pair.firstState() : pair.secondState()));
                    waiting = false;
                    PacketDistributor.sendToServer(new PocketPayloads.Buttons((byte) buttons));
                }
                case PocketPayloads.Tick tick -> {
                    for (int i = 0; i < FRAMES_PER_TICK && other != null; i++) {
                        if (second) {
                            PocketKhlop.frame(other, tick.first(), mine, tick.second());
                        } else {
                            PocketKhlop.frame(mine, tick.first(), other, tick.second());
                        }
                        other.takeSound();
                        due = show(mine, due, behind);
                    }
                }
                case null -> {
                    mine.frame(buttons);
                    due = show(mine, due, 0);
                }
                default -> { }
            }
            if (order == null && ++frames % KEEP_FRAMES == 0) {
                send(Reason.KEEP, mine, null);
            }
        }
        send(Reason.CLOSED, mine, afterwards);
    }

    /** @param behind how many ticks have come already: then it hurries */
    private long show(PocketKhlop console, long due, int behind) {
        synchronized (picture) {
            console.render(picture);
            fresh = true;
        }
        hasPicture = true;
        float[] samples = console.takeSound();
        if (behind >= 8) {
            return System.nanoTime();
        }
        sound.add(samples);
        long now = System.nanoTime();
        due = Math.max(due + (behind >= 3 ? FRAME_NANOS / 2 : behind == 2 ? FRAME_NANOS * 9 / 10 : FRAME_NANOS), now - FRAME_NANOS);
        if (due > now) {
            LockSupport.parkNanos(due - now);
        }
        return due;
    }

    private static void send(Reason reason, PocketKhlop console, Runnable then) {
        byte[] state = Cartridges.pack(console.save());
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.getConnection() == null) {
                return;
            }
            for (int from = 0; from < state.length; from += PocketPayloads.PART) {
                int to = Math.min(from + PocketPayloads.PART, state.length);
                PacketDistributor.sendToServer(new PocketPayloads.Save(reason, to == state.length, Arrays.copyOfRange(state, from, to)));
            }
            if (then != null) {
                then.run();
            }
        });
    }
}
