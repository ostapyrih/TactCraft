package tactcraft.mod.sound;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import tactcraft.emulator.CardSound;
import tactcraft.mod.network.CardSoundPayload;

/** Tells those who can hear it what the sound card of one computer plays. Nobody near, nothing sent. */
public final class CardSoundSender {
    private static final double HEARING_DISTANCE = 20;
    /** Music needs about a dozen a tick. Of a program that does more only the result is sent, which is smaller. */
    private static final int MOST_WRITES = 200;

    private Set<UUID> listeners = new HashSet<>();
    private BlockPos lastOutput;

    /**
     * @param output speakers or a television that would sound, or null
     * @param sounds of the ticks since the last call
     * @param registers of the synthesizer after them, or null when nothing plays
     */
    public void send(ServerLevel level, SoundOutput output, List<CardSound> sounds, byte[] registers) {
        BlockPos at = output == null || registers == null ? null : output.getBlockPos();
        if (lastOutput != null && !lastOutput.equals(at)) {
            CardSoundPayload silence = CardSoundPayload.of(lastOutput, (int) level.getGameTime(), CardSoundPayload.SILENCE, List.of());
            for (ServerPlayer player : level.players()) {
                if (listeners.contains(player.getUUID())) {
                    player.connection.send(silence);
                }
            }
            listeners.clear();
        }
        lastOutput = at;
        if (at == null) {
            return;
        }
        Set<UUID> next = new HashSet<>();
        CardSoundPayload news = null;
        for (ServerPlayer player : level.players()) {
            if (!player.blockPosition().closerThan(at, HEARING_DISTANCE) || !player.connection.hasChannel(CardSoundPayload.TYPE)) {
                continue;
            }
            next.add(player.getUUID());
            if (!listeners.contains(player.getUUID())) {
                player.connection.send(CardSoundPayload.of(at, (int) level.getGameTime(), registers, List.of()));
            } else if (!sounds.isEmpty()) {
                news = news != null ? news : news(at, (int) level.getGameTime(), sounds, registers);
                player.connection.send(news);
            }
        }
        listeners = next;
    }

    public static CardSoundPayload news(BlockPos output, int tick, List<CardSound> sounds, byte[] registers) {
        return sounds.stream().mapToInt(sound -> sound.writes().length).sum() <= MOST_WRITES ? CardSoundPayload.of(output, tick, CardSoundPayload.GO_ON, sounds)
                : CardSoundPayload.of(output, tick, registers, sounds.stream().map(sound -> new CardSound(new int[0], sound.pieces())).toList());
    }
}
