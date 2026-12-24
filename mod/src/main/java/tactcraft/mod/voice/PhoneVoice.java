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
import tactcraft.mod.TactCraft;
import tactcraft.mod.telephone.Conversations;
import tactcraft.telephone.LineFilter;

/**
 * Carries voices over telephone lines. Simple Voice Chat finds this class itself, and without that mod it is never
 * loaded. The server only passes the sound on; the client of the listener makes it sound like a telephone.
 */
@ForgeVoicechatPlugin
public final class PhoneVoice implements VoicechatPlugin {
    /** Marks our sound channels: the upper half of their id. The lower half comes from the speaker. */
    private static final long CHANNEL = 0x7AC7C4AF7E1E4000L;
    private static final int RATE = 48_000;

    private final Map<UUID, LineFilter> lines = new ConcurrentHashMap<>();

    @Override
    public String getPluginId() { return TactCraft.ID; }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, PhoneVoice::speak);
        registration.registerEvent(ClientReceiveSoundEvent.StaticSound.class, this::hear);
    }

    private static void speak(MicrophonePacketEvent event) {
        VoicechatConnection speaker = event.getSenderConnection();
        if (speaker == null) {
            return;
        }
        UUID id = speaker.getPlayer().getUuid(), listener = Conversations.listener(id);
        VoicechatConnection other = listener == null ? null : event.getVoicechat().getConnectionOf(listener);
        if (other != null) {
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
    }
}
