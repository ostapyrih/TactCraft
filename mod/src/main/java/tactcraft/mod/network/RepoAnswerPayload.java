package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client to server: how a {@link RepoTaskPayload} went. The key of the player is never in it.
 *
 * @param text what the task promises as its answer, or why it was not done
 */
public record RepoAnswerPayload(int id, boolean good, String text) implements CustomPacketPayload {
    public static final int LONGEST = 200;
    public static final Type<RepoAnswerPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("repo_answer"));
    public static final StreamCodec<ByteBuf, RepoAnswerPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RepoAnswerPayload::id, ByteBufCodecs.BOOL, RepoAnswerPayload::good, ByteBufCodecs.stringUtf8(LONGEST), RepoAnswerPayload::text,
            RepoAnswerPayload::new);

    @Override
    public Type<RepoAnswerPayload> type() { return TYPE; }
}
