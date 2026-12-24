package tactcraft.mod.client;

import java.nio.ByteBuffer;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.sounds.AudioStream;
import org.lwjgl.BufferUtils;
import tactcraft.telephone.HandsetTones;

/** Telephone tones for the sound engine. */
record ToneStream(HandsetTones tones) implements AudioStream {
    private static final AudioFormat FORMAT = new AudioFormat(ComputerMixer.RATE, 16, 1, true, false);
    private static final int PIECE = ComputerMixer.RATE * 6 / 100;

    @Override
    public AudioFormat getFormat() { return FORMAT; }

    @Override
    public ByteBuffer read(int size) {
        ByteBuffer out = BufferUtils.createByteBuffer(PIECE * 2);
        for (int i = 0; i < PIECE; i++) {
            out.putShort((short) (tones.next() * Short.MAX_VALUE));
        }
        return out.flip();
    }

    @Override
    public void close() { }
}
