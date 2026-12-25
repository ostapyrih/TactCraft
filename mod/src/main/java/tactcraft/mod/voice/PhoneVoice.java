package tactcraft.mod.voice;

import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import tactcraft.mod.TactCraft;
import net.minecraft.core.BlockPos;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.network.StationPayload;
import tactcraft.mod.radio.BaseStationBlockEntity;
import tactcraft.mod.telephone.Conversations;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.Walkies;
import tactcraft.radio.SpeakerSound;
import tactcraft.telephone.LineFilter;

/**
 * Carries voices over telephone lines and radio. Simple Voice Chat finds this class itself, and without that mod it is never
 * loaded. The server only passes the sound on; the client of the listener makes it sound like a telephone or a radio.
 */
@ForgeVoicechatPlugin
public final class PhoneVoice implements VoicechatPlugin {
    /** Marks our sound channels: the upper half of their id. The lower half comes from the speaker. */
    private static final long CHANNEL = 0x7AC7C4AF7E1E4000L;
    private static final int RATE = 48_000;

    /** The same for radio; the band is added to it. */
    private static final long RADIO_CHANNEL = 0x7AC7C4AF7AD10000L;
    /** The same for base stations; the other half is the position. */
    private static final long STATION_CHANNEL = 0x7AC7C4AF57A70000L;

    private final Map<UUID, SpeakerSound.Voice> radios = new ConcurrentHashMap<>();
    private final Map<UUID, LineFilter> lines = new ConcurrentHashMap<>();

    @Override
    public String getPluginId() { return TactCraft.ID; }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, PhoneVoice::speak);
        registration.registerEvent(ClientReceiveSoundEvent.StaticSound.class, this::hear);
        registration.registerEvent(ClientReceiveSoundEvent.LocationalSound.class, this::hearStation);
    }

    private static void speak(MicrophonePacketEvent event) {
        VoicechatConnection speaker = event.getSenderConnection();
        if (speaker == null) {
            return;
        }
        for (Walkies.Listener radio : Walkies.listeners(speaker.getPlayer().getUuid())) {
            VoicechatConnection owner = event.getVoicechat().getConnectionOf(radio.player());
            if (owner != null && radio.station() != null) {
                BlockPos at = radio.station();
                event.getVoicechat().sendLocationalSoundPacketTo(owner, event.getPacket().locationalSoundPacketBuilder()
                        .channelId(new UUID(STATION_CHANNEL, at.asLong())).distance(BaseStationBlockEntity.LOUD)
                        .position(event.getVoicechat().createPosition(at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5)).build());
            } else if (owner != null) {
                event.getVoicechat().sendStaticSoundPacketTo(owner, event.getPacket().staticSoundPacketBuilder().channelId(
                        new UUID(RADIO_CHANNEL + radio.band().ordinal(), speaker.getPlayer().getUuid().getLeastSignificantBits())).build());
            }
        }
        UUID id = speaker.getPlayer().getUuid(), listener = Conversations.listener(id);
        VoicechatConnection other = listener == null ? null : event.getVoicechat().getConnectionOf(listener);
        // A bad radio link swallows pieces of the speech.
        if (other != null && ThreadLocalRandom.current().nextDouble() < Conversations.quality(id, listener)) {
            event.getVoicechat().sendStaticSoundPacketTo(other, event.getPacket().staticSoundPacketBuilder()
                    .channelId(new UUID(CHANNEL, id.getLeastSignificantBits())).build());
        }
    }

    private void hear(ClientReceiveSoundEvent.StaticSound event) {
        if (event.getId().getMostSignificantBits() == CHANNEL && event.getRawAudio() != null) {
            short[] samples = event.getRawAudio();
            lines.computeIfAbsent(event.getId(), id -> new LineFilter(RATE)).filter(samples);
            event.setRawAudio(samples);
        }
        long band = event.getId().getMostSignificantBits() - RADIO_CHANNEL;
        if (band >= 0 && band < Band.values().length && event.getRawAudio() != null) {
            play(event, RadioPayload.latest(Band.values()[(int) band]));
        }
    }

    private void hearStation(ClientReceiveSoundEvent.LocationalSound event) {
        if (event.getId().getMostSignificantBits() == STATION_CHANNEL && event.getRawAudio() != null) {
            RadioPayload radio = StationPayload.latest(BlockPos.of(event.getId().getLeastSignificantBits()));
            play(event, radio == null ? RadioPayload.off(Band.VHF) : radio);
        }
    }

    private void play(ClientReceiveSoundEvent event, RadioPayload radio) {
        short[] samples = event.getRawAudio();
        radios.computeIfAbsent(event.getId(), id -> new SpeakerSound.Voice(RATE)).filter(samples,
                radio.band().isFm(), radio.open() ? radio.quality() / 100.0 : 0, radio.open() ? radio.volume() / 10.0 : 0);
        event.setRawAudio(samples);
    }
}
