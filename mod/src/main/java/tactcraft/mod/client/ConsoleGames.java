package tactcraft.mod.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import tactcraft.console.Rom;
import tactcraft.console.Simeiko;
import tactcraft.mod.TactCraft;
import tactcraft.mod.console.Cartridges;
import tactcraft.mod.console.ConsoleBlockEntity;
import tactcraft.mod.network.ConsolePayloads;
import tactcraft.mod.tv.TvBlockEntity;
import tactcraft.mod.tv.TvInput;

/** The games on the consoles that this player sees. They are computed here, from the buttons that the server tells. */
final class ConsoleGames {
    static final int WIDTH = 256, HEIGHT = 240;
    private static final int FRAMES_PER_TICK = 3, KEPT_ROMS = 8;
    private static final long FRAME_NANOS = 1_000_000_000L / 60;
    private static final double RANGE = 16;
    private static final Map<BlockPos, Game> GAMES = new HashMap<>();
    private static final Map<Long, Rom> ROMS = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Rom> eldest) { return size() > KEPT_ROMS; }
    };
    private static int textures;

    private ConsoleGames() { }

    static void receive(CustomPacketPayload payload) {
        switch (payload) {
            case ConsolePayloads.Start start -> start(start);
            case ConsolePayloads.Tick tick -> {
                Game game = GAMES.get(tick.pos());
                if (game != null) {
                    game.add(new Step(tick.first(), tick.second(), tick.reset(), tick.ask()));
                }
            }
            case ConsolePayloads.Stop stop -> {
                Game game = GAMES.remove(stop.pos());
                if (game != null) {
                    game.end(stop.ask());
                }
            }
            case ConsolePayloads.RomFile file -> {
                Rom rom = read(file.file(), file.romId());
                Game game = GAMES.get(file.pos());
                if (rom != null && game != null && game.start.romId() == file.romId()) {
                    game.begin(rom);
                }
            }
            default -> { }
        }
    }

    private static void start(ConsolePayloads.Start start) {
        Game before = GAMES.remove(start.pos());
        if (before != null) {
            before.end(false);
        }
        Game game = new Game(start);
        GAMES.put(start.pos(), game);
        Rom rom = ROMS.get(start.romId());
        if (rom == null && !start.cartridge().startsWith(Cartridges.FILE) && !start.cartridge().startsWith(Cartridges.WRITTEN)) {
            try {
                rom = read(Cartridges.ofTheMod(start.cartridge()), start.romId());
            } catch (java.io.IOException e) {
                TactCraft.LOG.warn("This version has no game {}", start.cartridge());
            }
        }
        if (rom != null) {
            game.begin(rom);
        } else {
            PacketDistributor.sendToServer(new ConsolePayloads.RomFile(start.pos(), start.romId(), new byte[0]));
        }
    }

    private static Rom read(byte[] file, long id) {
        try {
            Rom rom = Rom.of(file);
            if (rom.id() == id) {
                ROMS.put(id, rom);
                return rom;
            }
        } catch (IllegalArgumentException e) {
            TactCraft.LOG.warn("A cartridge cannot be read: {}", e.getMessage());
        }
        return null;
    }

    static void clear() {
        Minecraft.getInstance().execute(() -> {
            GAMES.values().forEach(game -> game.end(false));
            GAMES.clear();
        });
    }

    /** The picture of the console there, or null when there is none. */
    static ResourceLocation picture(BlockPos console) {
        Game game = GAMES.get(console);
        return game == null ? null : game.texture();
    }

    /** Every tick: which televisions one hears. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (GAMES.isEmpty() || mc.level == null) {
            return;
        }
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        for (Game game : GAMES.values()) {
            TvBlockEntity nearest = null;
            if (mc.level.getBlockEntity(game.start.pos()) instanceof ConsoleBlockEntity console) {
                nearest = List.of(TvInput.values()).stream().map(console::television).filter(pos -> pos != null)
                        .map(pos -> mc.level.getBlockEntity(pos) instanceof TvBlockEntity tv ? tv : null)
                        .filter(tv -> tv != null && tv.isLit() && game.start.pos().equals(tv.shownSource()) && ear.closerThan(tv.getBlockPos().getCenter(), RANGE))
                        .min(Comparator.comparingDouble(tv -> ear.distanceToSqr(tv.getBlockPos().getCenter()))).orElse(null);
            }
            game.playAt(nearest == null || mc.isPaused() ? null : nearest.getBlockPos(), nearest == null ? 0 : nearest.ownLoudness());
        }
    }

    /** What happens in a tick of the server. */
    private record Step(byte first, byte second, boolean reset, boolean ask) { }

    private static final class Game {
        final ConsolePayloads.Start start;
        private final ArrayDeque<Step> steps = new ArrayDeque<>();
        private final int[] picture = new int[WIDTH * HEIGHT];
        private final GameSound sound = new GameSound();
        private StreamedSound playing;
        private BlockPos playingAt;
        private boolean begun, ending, sendLast, fresh;
        private DynamicTexture texture;
        private ResourceLocation name;
        private volatile boolean hasPicture;

        Game(ConsolePayloads.Start start) {
            this.start = start;
            byte[] ticks = start.ticks();
            for (int i = 0; i + ConsolePayloads.TICK_BYTES <= ticks.length; i += ConsolePayloads.TICK_BYTES) {
                steps.add(new Step(ticks[i], ticks[i + 1], ticks[i + 2] != 0, false));
            }
        }

        void begin(Rom rom) {
            if (!begun) {
                begun = true;
                Thread thread = new Thread(() -> run(rom), "TactCraft console");
                thread.setDaemon(true);
                thread.start();
            }
        }

        synchronized void add(Step step) {
            steps.add(step);
            notifyAll();
        }

        void end(boolean send) {
            synchronized (this) {
                ending = true;
                sendLast = send;
                notifyAll();
            }
            playAt(null, 0);
            if (texture != null) {
                Minecraft.getInstance().getTextureManager().release(name);
            }
        }

        // On its own thread

        private void run(Rom rom) {
            try {
                Simeiko console = null;
                if (start.state().length > 0) {
                    byte[] state = Cartridges.unpack(start.state());
                    console = state == null ? null : Simeiko.load(rom, state);
                }
                if (console == null) {
                    console = new Simeiko(rom);
                    byte[] battery = Cartridges.unpack(start.battery());
                    if (battery != null && battery.length > 0) {
                        console.insertBattery(battery);
                    }
                }
                play(console);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException e) {
                TactCraft.LOG.error("The game at {} has stopped", start.pos(), e);
            }
        }

        private void play(Simeiko console) throws InterruptedException {
            int tick = start.tick();
            long due = System.nanoTime();
            while (true) {
                Step step;
                int waiting;
                synchronized (this) {
                    while (steps.isEmpty() && !ending) {
                        wait();
                    }
                    if (ending && (steps.isEmpty() || !sendLast)) {
                        break;
                    }
                    step = steps.remove();
                    waiting = steps.size();
                }
                if (step.reset) {
                    console.reset();
                }
                for (int i = 0; i < FRAMES_PER_TICK; i++) {
                    console.frame(step.first & 0xFF, step.second & 0xFF);
                    // When it is behind, it hurries; far behind, it does not even show
                    if (waiting < 8 || i == 0 && waiting % 8 == 0) {
                        synchronized (picture) {
                            console.render(picture);
                            fresh = true;
                        }
                        hasPicture = true;
                    }
                    float[] samples = console.takeSound();
                    if (waiting < 8) {
                        sound.add(samples);
                        long now = System.nanoTime();
                        due = Math.max(due + (waiting >= 3 ? FRAME_NANOS / 2 : waiting == 2 ? FRAME_NANOS * 9 / 10 : FRAME_NANOS), now - FRAME_NANOS);
                        if (due > now) {
                            LockSupport.parkNanos(due - now);
                        }
                    }
                }
                tick++;
                if (step.ask) {
                    send(console, tick);
                }
            }
            if (sendLast) {
                send(console, tick);
            }
        }

        private void send(Simeiko console, int tick) {
            byte[] state = Cartridges.pack(console.save());
            if (ConsolePayloads.State.fits(state)) {
                Minecraft mc = Minecraft.getInstance();
                mc.execute(() -> {
                    if (mc.getConnection() != null) {
                        PacketDistributor.sendToServer(new ConsolePayloads.State(start.pos(), start.session(), tick, state));
                    }
                });
            }
        }

        // On the render thread

        ResourceLocation texture() {
            if (!hasPicture) {
                return null;
            }
            if (texture == null) {
                texture = new DynamicTexture(WIDTH, HEIGHT, false);
                name = TactCraft.id("console/" + textures++);
                Minecraft.getInstance().getTextureManager().register(name, texture);
            }
            synchronized (picture) {
                if (!fresh) {
                    return name;
                }
                fresh = false;
                NativeImage image = texture.getPixels();
                for (int y = 0, i = 0; y < HEIGHT; y++) {
                    for (int x = 0; x < WIDTH; x++) {
                        image.setPixelRGBA(x, y, picture[i++]);
                    }
                }
            }
            texture.upload();
            texture.setFilter(true, false);  // an upload switches it off
            return name;
        }

        void playAt(BlockPos television, float loudness) {
            if (playing != null && !java.util.Objects.equals(television, playingAt)) {
                playing.stop();
                playing = null;
            }
            playingAt = television;
            sound.setLoudness(loudness);
            if (television != null) {
                if (playing == null) {
                    playing = new StreamedSound(television, Simeiko.SOUND_RATE, GameSound.PIECE_MILLIS, sound::take);
                }
                playing.keepPlaying();
            }
        }
    }
}
