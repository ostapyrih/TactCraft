package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server to client: a part of what REPO wants to do in the name of the player, see {@link tactcraft.archive.Tasks}.
 *
 * @param parts how many there are, 0 when the server does not want it any more
 */
public record RepoTaskPayload(int id, int part, int parts, byte[] data) implements CustomPacketPayload {
    public static final int LONGEST = 200_000;
    public static final Type<RepoTaskPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("repo_task"));
    public static final StreamCodec<ByteBuf, RepoTaskPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RepoTaskPayload::id, ByteBufCodecs.VAR_INT, RepoTaskPayload::part, ByteBufCodecs.VAR_INT, RepoTaskPayload::parts,
            ByteBufCodecs.byteArray(LONGEST), RepoTaskPayload::data, RepoTaskPayload::new);

    @Override
    public Type<RepoTaskPayload> type() { return TYPE; }
}
